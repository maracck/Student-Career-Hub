package com.example.studentcareerhub.ui.admin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Report;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminReportsBinding;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Admin Misconduct & Fraud Reports queue with status, target-type, and search filtering.
 */
public class AdminReportsFragment extends Fragment {

    private FragmentAdminReportsBinding binding;
    private AdminReportAdapter adapter;
    private final List<Report> allReports = new ArrayList<>();

    @Nullable private String selectedStatus = AppConstants.TICKET_STATUS_OPEN;
    @Nullable private String selectedTargetType = null;
    private String searchQuery = "";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminReportsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new AdminReportAdapter(report -> {
            if (!isAdded()) return;
            AdminReportDetailActivity.start(requireContext(), report.reportId);
        });
        binding.rvReports.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvReports.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadReports);

        binding.chipGroupStatus.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipOpen) selectedStatus = AppConstants.TICKET_STATUS_OPEN;
            else if (id == R.id.chipInReview) selectedStatus = AppConstants.TICKET_STATUS_IN_REVIEW;
            else if (id == R.id.chipResolved) selectedStatus = AppConstants.TICKET_STATUS_RESOLVED;
            else selectedStatus = null;
            applyFilters();
        });

        binding.chipGroupTargetType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipTargetJob) selectedTargetType = AppConstants.REPORT_TARGET_JOB;
            else if (id == R.id.chipTargetEmployer) selectedTargetType = AppConstants.REPORT_TARGET_EMPLOYER;
            else if (id == R.id.chipTargetStudent) selectedTargetType = AppConstants.REPORT_TARGET_STUDENT;
            else if (id == R.id.chipTargetConversation) selectedTargetType = AppConstants.REPORT_TARGET_CONVERSATION;
            else selectedTargetType = null;
            applyFilters();
        });

        binding.etSearchReports.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() instanceof AdminMainActivity) {
            String requestedStatus = ((AdminMainActivity) getActivity()).consumePendingReportFilter();
            if (requestedStatus != null) {
                applyStatusChip(requestedStatus);
            }
        }
        loadReports();
    }

    private void applyStatusChip(@NonNull String status) {
        selectedStatus = status;
        if (AppConstants.TICKET_STATUS_OPEN.equals(status)) binding.chipOpen.setChecked(true);
        else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) binding.chipInReview.setChecked(true);
        else if (AppConstants.TICKET_STATUS_RESOLVED.equals(status)) binding.chipResolved.setChecked(true);
        else binding.chipAll.setChecked(true);
    }

    private void loadReports() {
        if (!isAdded() || binding == null) return;
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper.getInstance().reportsCol()
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    allReports.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Report report = FirestoreHelper.safeToObject(doc, Report.class);
                        if (report == null) continue;
                        report.reportId = doc.getId();
                        allReports.add(report);
                    }
                    applyFilters();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load misconduct reports.");
                });
    }

    private void applyFilters() {
        if (binding == null) return;
        List<Report> filtered = new ArrayList<>();
        for (Report report : allReports) {
            String status = report.status != null ? report.status : AppConstants.TICKET_STATUS_OPEN;
            if (selectedStatus != null && !selectedStatus.equals(status)) continue;
            if (selectedTargetType != null && !selectedTargetType.equals(report.targetType)) continue;
            if (!searchQuery.isEmpty()) {
                String haystack = ((report.category != null ? report.category : "") + " "
                        + (report.targetId != null ? report.targetId : "") + " "
                        + (report.details != null ? report.details : ""))
                        .toLowerCase(Locale.ROOT);
                if (!haystack.contains(searchQuery)) continue;
            }
            filtered.add(report);
        }
        adapter.setItems(filtered);
        binding.tvEmptyState.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
