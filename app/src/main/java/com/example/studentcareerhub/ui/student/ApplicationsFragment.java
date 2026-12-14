package com.example.studentcareerhub.ui.student;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentApplicationsBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.adapter.ApplicationAdapter;
import com.example.studentcareerhub.ui.student.actions.WithdrawActionHandler;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Student applications list (Track A). Supports all 18 lifecycle statuses and delegates
 * withdrawals through {@link WithdrawActionHandler} -> {@link ApplicationService} instead of
 * deleting application documents.
 */
public class ApplicationsFragment extends Fragment implements ApplicationAdapter.OnApplicationListener {

    private static final String FILTER_ALL = "ALL";
    private static final String FILTER_IN_REVIEW = "IN_REVIEW";
    private static final String FILTER_INTERVIEW_OFFER = "INTERVIEW_OFFER";
    private static final String FILTER_HIRED = "HIRED";
    private static final String FILTER_CLOSED = "CLOSED";

    private FragmentApplicationsBinding binding;
    private ApplicationAdapter adapter;
    private final List<Application> allApplications = new ArrayList<>();
    private final WithdrawActionHandler withdrawActionHandler = new WithdrawActionHandler();
    private String currentFilter = FILTER_ALL;
    private boolean hasLoadedOnce = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentApplicationsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new ApplicationAdapter(this);
        binding.rvApplications.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvApplications.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(this::loadApplications);

        setupFilterChips();
    }

    @Override
    public void onResume() {
        super.onResume();
        loadApplications();
    }

    private void setupFilterChips() {
        binding.chipAll.setOnClickListener(v -> { currentFilter = FILTER_ALL; applyFilter(); });
        binding.chipPending.setOnClickListener(v -> { currentFilter = FILTER_IN_REVIEW; applyFilter(); });
        binding.chipInterview.setOnClickListener(v -> { currentFilter = FILTER_INTERVIEW_OFFER; applyFilter(); });
        binding.chipHired.setOnClickListener(v -> { currentFilter = FILTER_HIRED; applyFilter(); });
        binding.chipRejected.setOnClickListener(v -> { currentFilter = FILTER_CLOSED; applyFilter(); });
    }

    private void loadApplications() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null || binding == null) return;

        if (!hasLoadedOnce) {
            com.example.studentcareerhub.util.SkeletonHelper.show(binding.rvApplications, 4);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        binding.tvEmpty.setVisibility(View.GONE);

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvApplications);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    allApplications.clear();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application application = FirestoreHelper.safeToObject(doc, Application.class);
                        if (application != null) {
                            application.applicationId = doc.getId();
                            ApplicationService.getInstance().expireOfferIfPast(application);
                            allApplications.add(application);
                        }
                    }
                    allApplications.sort((a, b) -> {
                        if (a.appliedAt == null && b.appliedAt == null) return 0;
                        if (a.appliedAt == null) return 1;
                        if (b.appliedAt == null) return -1;
                        return b.appliedAt.compareTo(a.appliedAt);
                    });
                    updateChipCounts();
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvApplications);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    Snackbar.make(binding.getRoot(), R.string.error_generic, Snackbar.LENGTH_LONG)
                            .setAction("Retry", v -> loadApplications())
                            .show();
                });
    }

    private String resolveBucket(@Nullable String status) {
        if (status == null) return FILTER_IN_REVIEW;
        if (AppConstants.STATUS_PENDING.equals(status)
                || AppConstants.STATUS_UNDER_REVIEW.equals(status)
                || AppConstants.STATUS_VIEWED.equals(status)
                || AppConstants.STATUS_SHORTLISTED.equals(status)
                || AppConstants.STATUS_ON_HOLD.equals(status)) {
            return FILTER_IN_REVIEW;
        }
        if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                || AppConstants.STATUS_INTERVIEW_DONE.equals(status)
                || AppConstants.STATUS_OFFERED.equals(status)
                || AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                || AppConstants.STATUS_ACCEPTED.equals(status)) {
            return FILTER_INTERVIEW_OFFER;
        }
        if (AppConstants.STATUS_HIRED.equals(status)
                || AppConstants.STATUS_ACTIVE.equals(status)) {
            return FILTER_HIRED;
        }
        if (ApplicationStatusRules.isFinalStatus(status)) {
            return FILTER_CLOSED;
        }
        return FILTER_IN_REVIEW;
    }

    private void updateChipCounts() {
        if (binding == null) return;
        int total = allApplications.size();
        int inReview = 0;
        int interviewOffer = 0;
        int hired = 0;
        int closed = 0;
        for (Application application : allApplications) {
            String bucket = resolveBucket(application.status);
            if (FILTER_IN_REVIEW.equals(bucket)) inReview++;
            else if (FILTER_INTERVIEW_OFFER.equals(bucket)) interviewOffer++;
            else if (FILTER_HIRED.equals(bucket)) hired++;
            else if (FILTER_CLOSED.equals(bucket)) closed++;
        }
        binding.chipAll.setText("All (" + total + ")");
        binding.chipPending.setText("In Review (" + inReview + ")");
        binding.chipInterview.setText("Interview & Offer (" + interviewOffer + ")");
        binding.chipHired.setText("Hired (" + hired + ")");
        binding.chipRejected.setText("Closed (" + closed + ")");
    }

    private void applyFilter() {
        if (binding == null) return;
        List<Application> filtered = new ArrayList<>();
        for (Application application : allApplications) {
            if (FILTER_ALL.equals(currentFilter)
                    || currentFilter.equals(resolveBucket(application.status))) {
                filtered.add(application);
            }
        }
        adapter.setApplications(filtered);
        boolean isEmpty = filtered.isEmpty();
        binding.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        binding.rvApplications.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onWithdrawClick(Application application) {
        if (application == null || application.applicationId == null || !isAdded()) return;
        if (!withdrawActionHandler.isAvailable(application, AppConstants.ROLE_STUDENT)) {
            Toast.makeText(requireContext(),
                    "This application can no longer be withdrawn.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        withdrawActionHandler.perform(requireContext(), application, this::loadApplications);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
