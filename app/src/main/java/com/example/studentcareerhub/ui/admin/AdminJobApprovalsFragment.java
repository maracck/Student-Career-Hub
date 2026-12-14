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
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminJobApprovalsBinding;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Admin queue for reviewing new job postings, live-job edit requests, and moderating active jobs.
 */
public class AdminJobApprovalsFragment extends Fragment {

    public static final String FILTER_PENDING_NEW = "PENDING_NEW";
    public static final String FILTER_PENDING_EDITS = "PENDING_EDITS";
    public static final String FILTER_ACTIVE = "ACTIVE";
    public static final String FILTER_ALL = "ALL";

    private FragmentAdminJobApprovalsBinding binding;
    private AdminJobAdapter adapter;
    private final List<Job> allJobs = new ArrayList<>();
    private String selectedFilter = FILTER_PENDING_NEW;
    private String searchQuery = "";

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminJobApprovalsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new AdminJobAdapter(job -> {
            if (!isAdded()) return;
            AdminJobReviewActivity.start(requireContext(), job.jobId, null);
        });
        binding.rvJobs.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvJobs.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadJobs);

        binding.chipGroupFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipPendingNew) {
                selectedFilter = FILTER_PENDING_NEW;
            } else if (id == R.id.chipPendingEdits) {
                selectedFilter = FILTER_PENDING_EDITS;
            } else if (id == R.id.chipActiveJobs) {
                selectedFilter = FILTER_ACTIVE;
            } else {
                selectedFilter = FILTER_ALL;
            }
            applyFilters();
        });

        binding.etSearchJobs.addTextChangedListener(new TextWatcher() {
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
            String requested = ((AdminMainActivity) getActivity()).consumePendingJobFilter();
            if (requested != null) {
                applyChipSelection(requested);
            }
        }
        loadJobs();
    }

    private void applyChipSelection(@NonNull String filter) {
        selectedFilter = filter;
        if (FILTER_PENDING_EDITS.equals(filter)) {
            binding.chipPendingEdits.setChecked(true);
        } else if (FILTER_ACTIVE.equals(filter)) {
            binding.chipActiveJobs.setChecked(true);
        } else if (FILTER_ALL.equals(filter)) {
            binding.chipAllJobs.setChecked(true);
        } else {
            binding.chipPendingNew.setChecked(true);
        }
    }

    private void loadJobs() {
        if (!isAdded() || binding == null) return;
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper.getInstance().jobsCol().get()
                .addOnSuccessListener(snapshots -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    allJobs.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Job job = FirestoreHelper.safeToObject(doc, Job.class);
                        if (job == null) continue;
                        job.jobId = doc.getId();
                        allJobs.add(job);
                    }
                    Collections.sort(allJobs, (a, b) -> {
                        Date da = a.pendingEditSubmittedAt != null ? a.pendingEditSubmittedAt : a.createdAt;
                        Date db = b.pendingEditSubmittedAt != null ? b.pendingEditSubmittedAt : b.createdAt;
                        if (da == null && db == null) return 0;
                        if (da == null) return 1;
                        if (db == null) return -1;
                        return db.compareTo(da);
                    });
                    applyFilters();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load jobs.");
                });
    }

    private void applyFilters() {
        if (binding == null) return;
        List<Job> filtered = new ArrayList<>();
        for (Job job : allJobs) {
            boolean hasPendingEdit = job.pendingEdit != null && !job.pendingEdit.isEmpty();
            if (FILTER_PENDING_NEW.equals(selectedFilter)) {
                if (!AppConstants.JOB_STATE_PENDING_REVIEW.equals(job.jobState)) continue;
            } else if (FILTER_PENDING_EDITS.equals(selectedFilter)) {
                if (!hasPendingEdit) continue;
            } else if (FILTER_ACTIVE.equals(selectedFilter)) {
                if (!AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)
                        && !AppConstants.JOB_STATE_PAUSED.equals(job.jobState)) continue;
            }

            if (!searchQuery.isEmpty()) {
                String title = job.title != null ? job.title.toLowerCase(Locale.ROOT) : "";
                String employer = job.employerName != null ? job.employerName.toLowerCase(Locale.ROOT) : "";
                if (!title.contains(searchQuery) && !employer.contains(searchQuery)) {
                    continue;
                }
            }
            filtered.add(job);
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
