package com.example.studentcareerhub.ui.student;

import android.content.Intent;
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
import com.example.studentcareerhub.ui.adapter.ApplicationAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public class ApplicationsFragment extends Fragment implements ApplicationAdapter.OnApplicationListener {

    private FragmentApplicationsBinding binding;
    private ApplicationAdapter adapter;
    private final List<Application> allApplications = new ArrayList<>();
    private String currentFilter = "ALL";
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
        binding.chipAll.setOnClickListener(v -> { currentFilter = "ALL"; applyFilter(); });
        binding.chipPending.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_PENDING; applyFilter(); });
        binding.chipInterview.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_ACCEPTED; applyFilter(); });
        binding.chipHired.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_HIRED; applyFilter(); });
        binding.chipRejected.setOnClickListener(v -> { currentFilter = AppConstants.STATUS_REJECTED; applyFilter(); });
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
                        Application app = doc.toObject(Application.class);
                        if (app != null) {
                            allApplications.add(app);
                        }
                    }
                    // Sort newest first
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

    private void updateChipCounts() {
        if (binding == null) return;
        int total = allApplications.size();
        int pending = 0, interview = 0, hired = 0, rejected = 0;
        for (Application app : allApplications) {
            if (AppConstants.STATUS_PENDING.equals(app.status) || AppConstants.STATUS_VIEWED.equals(app.status)) {
                pending++;
            } else if (AppConstants.STATUS_ACCEPTED.equals(app.status)) {
                interview++;
            } else if (AppConstants.STATUS_HIRED.equals(app.status)) {
                hired++;
            } else if (AppConstants.STATUS_REJECTED.equals(app.status)) {
                rejected++;
            }
        }
        binding.chipAll.setText("All (" + total + ")");
        binding.chipPending.setText("Pending (" + pending + ")");
        binding.chipInterview.setText("Interview (" + interview + ")");
        binding.chipHired.setText("Hired (" + hired + ")");
        binding.chipRejected.setText("Rejected (" + rejected + ")");
    }

    private void applyFilter() {
        if (binding == null) return;
        List<Application> filtered = new ArrayList<>();
        for (Application app : allApplications) {
            boolean matches = "ALL".equals(currentFilter)
                    || currentFilter.equals(app.status)
                    || (AppConstants.STATUS_PENDING.equals(currentFilter) && AppConstants.STATUS_VIEWED.equals(app.status));
            if (matches) {
                filtered.add(app);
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
        if (!AppConstants.STATUS_PENDING.equals(application.status)) {
            Toast.makeText(requireContext(), "Only pending applications can be withdrawn.", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.withdraw)
                .setMessage(R.string.withdraw_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (dialog, which) -> withdrawApplication(application))
                .show();
    }

    private void withdrawApplication(Application application) {
        FirestoreHelper.getInstance().applicationsCol()
                .document(application.applicationId)
                .delete()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    Snackbar.make(binding.getRoot(), R.string.application_withdrawn, Snackbar.LENGTH_SHORT).show();
                    allApplications.remove(application);
                    updateChipCounts();
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    Snackbar.make(binding.getRoot(), R.string.error_generic, Snackbar.LENGTH_SHORT).show();
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
