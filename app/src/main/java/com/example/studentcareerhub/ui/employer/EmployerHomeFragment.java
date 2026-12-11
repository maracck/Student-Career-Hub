package com.example.studentcareerhub.ui.employer;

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
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentEmployerHomeBinding;
import com.example.studentcareerhub.ui.adapter.EmployerJobAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EmployerHomeFragment extends Fragment implements EmployerJobAdapter.OnEmployerJobListener {

    private static final String EXTRA_JOB_ID = "extra_job_id";

    private FragmentEmployerHomeBinding binding;
    private EmployerJobAdapter adapter;
    private int pendingQueries = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEmployerHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new EmployerJobAdapter(this);
        binding.rvEmployerJobs.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvEmployerJobs.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(this::loadDashboardData);

        binding.fabCreateJob.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CreateJobActivity.class)));
    }

    @Override
    public void onResume() {
        super.onResume();
        loadDashboardData();
    }

    private boolean hasLoadedOnce = false;

    private void loadDashboardData() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null || binding == null) return;

        if (!hasLoadedOnce) {
            com.example.studentcareerhub.util.SkeletonHelper.show(binding.rvEmployerJobs, 3);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        pendingQueries = 2;

        FirestoreHelper.getInstance().jobsCol()
                .whereEqualTo("employerId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    List<Job> jobs = new ArrayList<>();
                    int activeCount = 0;
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Job job = doc.toObject(Job.class);
                        if (job != null) {
                            jobs.add(job);
                            if (!AppConstants.JOB_CLOSED.equals(job.status)) {
                                activeCount++;
                            }
                        }
                    }
                    jobs.sort((a, b) -> {
                        if (a.createdAt == null && b.createdAt == null) return 0;
                        if (a.createdAt == null) return 1;
                        if (b.createdAt == null) return -1;
                        return b.createdAt.compareTo(a.createdAt);
                    });

                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvEmployerJobs);
                    binding.tvStatActiveJobs.setText(String.valueOf(activeCount));
                    adapter.setJobs(jobs);

                    boolean isEmpty = jobs.isEmpty();
                    binding.tvEmptyJobs.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvEmployerJobs.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                    onQueryFinished();
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvEmployerJobs);
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(R.string.error_generic));
                    onQueryFinished();
                });

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("employerId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    int totalApplicants = 0;
                    int pendingReviews = 0;
                    Map<String, Integer> countsByJob = new HashMap<>();

                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app != null) {
                            totalApplicants++;
                            if (AppConstants.STATUS_PENDING.equals(app.status)) {
                                pendingReviews++;
                            }
                            if (app.jobId != null) {
                                Integer current = countsByJob.get(app.jobId);
                                countsByJob.put(app.jobId, (current != null ? current : 0) + 1);
                            }
                        }
                    }

                    binding.tvStatTotalApplicants.setText(String.valueOf(totalApplicants));
                    binding.tvStatPendingReviews.setText(String.valueOf(pendingReviews));
                    adapter.setApplicantCounts(countsByJob);
                    onQueryFinished();
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    onQueryFinished();
                });
    }

    private void onQueryFinished() {
        pendingQueries = Math.max(0, pendingQueries - 1);
        if (pendingQueries == 0 && binding != null) {
            binding.progressBar.setVisibility(View.GONE);
            binding.swipeRefresh.setRefreshing(false);
        }
    }

    @Override
    public void onJobClick(Job job) {
        // Tap → view applicants
        if (job == null || job.jobId == null || !isAdded()) return;
        Intent intent = new Intent(requireContext(), com.example.studentcareerhub.ui.employer.ApplicantsActivity.class);
        intent.putExtra(com.example.studentcareerhub.ui.employer.ApplicantsActivity.EXTRA_JOB_ID, job.jobId);
        intent.putExtra(com.example.studentcareerhub.ui.employer.ApplicantsActivity.EXTRA_JOB_TITLE, job.title);
        startActivity(intent);
    }

    @Override
    public void onEditClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        Intent intent = new Intent(requireContext(), EditJobActivity.class);
        intent.putExtra(EXTRA_JOB_ID, job.jobId);
        startActivity(intent);
    }

    @Override
    public void onCloseClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.close_job)
                .setMessage(R.string.close_job_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.close, (d, which) -> updateJobStatus(job, AppConstants.JOB_CLOSED, R.string.job_closed))
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.error));
    }

    @Override
    public void onReopenClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Reopen Job")
                .setMessage("Reopen \"" + (job.title != null ? job.title : "this job") + "\" so students can apply again?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Reopen", (d, which) -> updateJobStatus(job, AppConstants.JOB_ACTIVE, R.string.job_updated))
                .show();
    }

    private void updateJobStatus(Job job, String status, int messageResId) {
        if (job.jobId == null) return;
        FirestoreHelper.getInstance().jobDoc(job.jobId)
                .update("status", status)
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(messageResId));
                    loadDashboardData();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(R.string.error_generic));
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
