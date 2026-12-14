package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentEmployerHomeBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.adapter.EmployerJobAdapter;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.SkeletonHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EmployerHomeFragment extends Fragment implements EmployerJobAdapter.OnEmployerJobListener {

    private static final String AUDIT_JOB_PAUSED = "JOB_PAUSED";
    private static final String AUDIT_JOB_RESUMED = "JOB_RESUMED";

    private FragmentEmployerHomeBinding binding;
    private EmployerJobAdapter adapter;
    private int pendingQueries = 0;
    private boolean hasLoadedOnce = false;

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

    private void loadDashboardData() {
        String employerUid = FirestoreHelper.getInstance().getCurrentUid();
        if (employerUid == null || binding == null) return;

        if (!hasLoadedOnce) {
            SkeletonHelper.show(binding.rvEmployerJobs, 3);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        pendingQueries = 2;

        FirestoreHelper.getInstance().jobsCol()
                .whereEqualTo("employerId", employerUid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    List<Job> jobs = new ArrayList<>();
                    int activeCount = 0;
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Job job = FirestoreHelper.safeToObject(doc, Job.class);
                        if (job != null) {
                            job.jobId = doc.getId();
                            jobs.add(job);
                            if (AppConstants.JOB_STATE_ACTIVE.equals(JobPostingRules.resolveJobState(job))) {
                                activeCount++;
                            }
                        }
                    }
                    jobs.sort((firstJob, secondJob) -> {
                        if (firstJob.createdAt == null && secondJob.createdAt == null) return 0;
                        if (firstJob.createdAt == null) return 1;
                        if (secondJob.createdAt == null) return -1;
                        return secondJob.createdAt.compareTo(firstJob.createdAt);
                    });

                    hasLoadedOnce = true;
                    SkeletonHelper.hide(binding.rvEmployerJobs);
                    binding.tvStatActiveJobs.setText(String.valueOf(activeCount));
                    adapter.setJobs(jobs);

                    boolean isEmpty = jobs.isEmpty();
                    binding.tvEmptyJobs.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvEmployerJobs.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                    onQueryFinished();
                })
                .addOnFailureListener(exception -> {
                    if (binding == null || !isAdded()) return;
                    hasLoadedOnce = true;
                    SkeletonHelper.hide(binding.rvEmployerJobs);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                    onQueryFinished();
                });

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("employerId", employerUid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (binding == null || !isAdded()) return;
                    int totalApplicants = 0;
                    int pendingReviews = 0;
                    Map<String, Integer> countsByJob = new HashMap<>();

                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application application = FirestoreHelper.safeToObject(doc, Application.class);
                        if (application != null) {
                            totalApplicants++;
                            if (AppConstants.STATUS_PENDING.equals(application.status)) {
                                pendingReviews++;
                            }
                            if (application.jobId != null) {
                                Integer currentCount = countsByJob.get(application.jobId);
                                countsByJob.put(application.jobId, (currentCount != null ? currentCount : 0) + 1);
                            }
                        }
                    }

                    binding.tvStatTotalApplicants.setText(String.valueOf(totalApplicants));
                    binding.tvStatPendingReviews.setText(String.valueOf(pendingReviews));
                    adapter.setApplicantCounts(countsByJob);
                    onQueryFinished();
                })
                .addOnFailureListener(exception -> {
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
        if (job == null || job.jobId == null || !isAdded()) return;
        Intent intent = new Intent(requireContext(), ApplicantsActivity.class);
        intent.putExtra(ApplicantsActivity.EXTRA_JOB_ID, job.jobId);
        intent.putExtra(ApplicantsActivity.EXTRA_JOB_TITLE, job.title);
        startActivity(intent);
    }

    @Override
    public void onEditClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        Intent intent = new Intent(requireContext(), EditJobActivity.class);
        intent.putExtra(EditJobActivity.EXTRA_JOB_ID, job.jobId);
        startActivity(intent);
    }

    @Override
    public void onPauseClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Pause Job Posting")
                .setMessage("Pause \"" + safeTitle(job) + "\"? Students won't be able to see or apply to it until you resume.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Pause", (dialog, which) ->
                        transitionLiveJobState(job, AppConstants.JOB_STATE_PAUSED, AUDIT_JOB_PAUSED, "Job paused"))
                .show();
    }

    @Override
    public void onResumeClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Resume Job Posting")
                .setMessage("Resume \"" + safeTitle(job) + "\" so students can view and apply again?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Resume", (dialog, which) ->
                        transitionLiveJobState(job, AppConstants.JOB_STATE_ACTIVE, AUDIT_JOB_RESUMED, "Job resumed"))
                .show();
    }

    @Override
    public void onCloseHiringClick(Job job) {
        if (job == null || job.jobId == null || !isAdded()) return;
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Close Hiring")
                .setMessage("Closing hiring stops new applications, rescinds open offers, and closes open pre-offer applications. Confirmed hired/active students are not affected.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Close hiring", (dialogInterface, which) -> closeHiringForJob(job))
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(requireContext(), R.color.error));
    }

    private void transitionLiveJobState(
            @NonNull Job job,
            @NonNull String targetState,
            @NonNull String auditAction,
            @NonNull String successMessage) {
        if (job.jobId == null || binding == null) return;
        String employerUid = FirestoreHelper.getInstance().getCurrentUid();
        binding.progressBar.setVisibility(View.VISIBLE);

        Map<String, Object> updates = new HashMap<>();
        updates.put("jobState", targetState);
        updates.put("status", targetState);

        WriteBatch batch = FirestoreHelper.getInstance().getDb().batch();
        batch.update(FirestoreHelper.getInstance().jobDoc(job.jobId), updates);
        AuditLogger.addToBatch(
                batch,
                employerUid,
                AppConstants.ROLE_EMPLOYER,
                auditAction,
                "JOB",
                job.jobId,
                successMessage + ": " + safeTitle(job));

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), successMessage);
                    loadDashboardData();
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void closeHiringForJob(@NonNull Job job) {
        if (job.jobId == null || binding == null) return;
        binding.progressBar.setVisibility(View.VISIBLE);
        ApplicationService.getInstance().closeHiring(job.jobId, new ApplicationService.StatusChangeCallback() {
            @Override
            public void onSuccess() {
                if (!isAdded() || binding == null) return;
                binding.progressBar.setVisibility(View.GONE);
                SnackbarHelper.show(binding.getRoot(), "Hiring closed for " + safeTitle(job));
                loadDashboardData();
            }

            @Override
            public void onError(@NonNull Exception exception) {
                if (!isAdded() || binding == null) return;
                binding.progressBar.setVisibility(View.GONE);
                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
            }
        });
    }

    @NonNull
    private static String safeTitle(@NonNull Job job) {
        return job.title != null && !job.title.trim().isEmpty() ? job.title.trim() : "this job";
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
