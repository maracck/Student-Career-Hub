package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.databinding.FragmentAdminDashboardBinding;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Date;

/**
 * Admin overview showing verification counts and a quick shortcut to the oldest pending review.
 */
public class AdminDashboardFragment extends Fragment {

    private FragmentAdminDashboardBinding binding;
    private String oldestPendingEmployerId;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminDashboardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.swipeRefresh.setOnRefreshListener(this::loadStats);

        binding.cardPendingCount.setOnClickListener(v -> openList(AppConstants.VERIFICATION_PENDING));
        binding.cardVerifiedCount.setOnClickListener(v -> openList(AppConstants.VERIFICATION_VERIFIED));
        binding.cardRejectedCount.setOnClickListener(v -> openList(AppConstants.VERIFICATION_REJECTED));
        binding.cardTotalCount.setOnClickListener(v -> openList(null));

        binding.btnReviewOldest.setOnClickListener(v -> {
            if (oldestPendingEmployerId == null) return;
            Intent intent = new Intent(requireContext(), AdminVerificationDetailActivity.class);
            intent.putExtra(AdminVerificationDetailActivity.EXTRA_EMPLOYER_ID, oldestPendingEmployerId);
            startActivity(intent);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadStats();
    }

    private void openList(@Nullable String filter) {
        if (getActivity() instanceof AdminMainActivity) {
            ((AdminMainActivity) getActivity()).openVerificationsWithFilter(filter);
        }
    }

    private void loadStats() {
        binding.swipeRefresh.setRefreshing(true);
        FirebaseFirestore.getInstance()
                .collection(AppConstants.COL_EMPLOYERS)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);

                    int pending = 0;
                    int verified = 0;
                    int rejected = 0;
                    int total = snapshots.size();

                    Employer oldestPending = null;
                    Date oldestDate = null;

                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Employer employer = doc.toObject(Employer.class);
                        if (employer == null) continue;
                        employer.uid = doc.getId();

                        String status = employer.getEffectiveVerificationStatus();
                        if (AppConstants.VERIFICATION_PENDING.equals(status)) {
                            pending++;
                            Date submitted = employer.verificationSubmittedAt;
                            if (oldestPending == null
                                    || (submitted != null && (oldestDate == null || submitted.before(oldestDate)))) {
                                oldestPending = employer;
                                oldestDate = submitted;
                            }
                        } else if (AppConstants.VERIFICATION_VERIFIED.equals(status)) {
                            verified++;
                        } else if (AppConstants.VERIFICATION_REJECTED.equals(status)) {
                            rejected++;
                        }
                    }

                    binding.tvPendingCount.setText(String.valueOf(pending));
                    binding.tvVerifiedCount.setText(String.valueOf(verified));
                    binding.tvRejectedCount.setText(String.valueOf(rejected));
                    binding.tvTotalCount.setText(String.valueOf(total));

                    if (oldestPending != null) {
                        oldestPendingEmployerId = oldestPending.uid;
                        binding.cardOldestPending.setVisibility(View.VISIBLE);
                        binding.tvNoPendingShortcut.setVisibility(View.GONE);
                        String name = oldestPending.businessName != null && !oldestPending.businessName.isEmpty()
                                ? oldestPending.businessName
                                : "Unnamed Business";
                        binding.tvOldestBusinessName.setText(name);
                        String dateLabel = oldestPending.verificationSubmittedAt != null
                                ? "Submitted " + DateUtil.getRelativeTime(oldestPending.verificationSubmittedAt)
                                : "Awaiting review";
                        binding.tvOldestSubmittedAt.setText(dateLabel);
                    } else {
                        oldestPendingEmployerId = null;
                        binding.cardOldestPending.setVisibility(View.GONE);
                        binding.tvNoPendingShortcut.setVisibility(View.VISIBLE);
                    }
                })
                .addOnFailureListener(e -> {
                    if (binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load dashboard counts.");
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
