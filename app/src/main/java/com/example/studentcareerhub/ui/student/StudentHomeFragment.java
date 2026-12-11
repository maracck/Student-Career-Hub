package com.example.studentcareerhub.ui.student;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.local.AppDatabase;
import com.example.studentcareerhub.data.local.JobDao;
import com.example.studentcareerhub.data.local.JobEntity;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentStudentHomeBinding;
import com.example.studentcareerhub.ui.adapter.JobAdapter;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StudentHomeFragment extends Fragment implements JobAdapter.OnJobClickListener {

    private FragmentStudentHomeBinding binding;
    private JobAdapter jobAdapter;
    private JobDao jobDao;
    private ExecutorService dbExecutor;
    private final List<Job> recentJobs = new ArrayList<>();
    private final Set<String> savedJobIds = new HashSet<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentStudentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        jobDao = AppDatabase.getInstance(requireContext()).jobDao();
        dbExecutor = Executors.newSingleThreadExecutor();

        setupRecyclerView();
        binding.swipeRefresh.setOnRefreshListener(() -> {
            loadApplicationStats();
            loadRecentJobs();
        });
        observeSavedJobs();
        loadUserGreeting();
        loadApplicationStats();
        loadRecentJobs();
    }

    private void setupRecyclerView() {
        jobAdapter = new JobAdapter(this);
        binding.rvRecentJobs.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvRecentJobs.setAdapter(jobAdapter);
    }

    private void observeSavedJobs() {
        jobDao.getSavedJobCount().observe(getViewLifecycleOwner(), count -> {
            if (binding != null) {
                binding.tvStatSaved.setText(String.valueOf(count != null ? count : 0));
            }
        });

        jobDao.getAllSavedJobs().observe(getViewLifecycleOwner(), savedEntities -> {
            savedJobIds.clear();
            if (savedEntities != null) {
                for (JobEntity entity : savedEntities) {
                    savedJobIds.add(entity.jobId);
                }
            }
            for (Job job : recentJobs) {
                job.isSaved = savedJobIds.contains(job.jobId);
            }
            if (jobAdapter != null) {
                jobAdapter.setJobs(recentJobs);
            }
        });
    }

    private void loadUserGreeting() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        FirestoreHelper.getInstance().userDoc(uid).get()
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || binding == null) return;
                    User user = doc.toObject(User.class);
                    if (user != null && user.name != null && !user.name.trim().isEmpty()) {
                        binding.tvGreeting.setText("Hello, " + user.name.trim() + "!");
                    }
                });
    }

    private void loadApplicationStats() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (!isAdded() || binding == null) return;
                    int pendingCount = 0;
                    int interviewCount = 0;
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app == null || app.status == null) continue;
                        if (AppConstants.STATUS_PENDING.equals(app.status)) {
                            pendingCount++;
                        } else if (AppConstants.STATUS_ACCEPTED.equals(app.status)) {
                            interviewCount++;
                        }
                    }
                    binding.tvStatPending.setText(String.valueOf(pendingCount));
                    binding.tvStatInterviews.setText(String.valueOf(interviewCount));
                });
    }

    private boolean hasLoadedOnce = false;

    private void loadRecentJobs() {
        if (!hasLoadedOnce) {
            com.example.studentcareerhub.util.SkeletonHelper.show(binding.rvRecentJobs, 3);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        binding.tvEmptyRecentJobs.setVisibility(View.GONE);

        FirestoreHelper.getInstance().jobsCol()
                .whereEqualTo("status", AppConstants.JOB_ACTIVE)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(10)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (!isAdded() || binding == null) return;
                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvRecentJobs);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    recentJobs.clear();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Job job = doc.toObject(Job.class);
                        if (job != null) {
                            job.isSaved = savedJobIds.contains(job.jobId);
                            recentJobs.add(job);
                        }
                    }
                    jobAdapter.setJobs(recentJobs);
                    boolean isEmpty = recentJobs.isEmpty();
                    binding.tvEmptyRecentJobs.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvRecentJobs.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    hasLoadedOnce = true;
                    com.example.studentcareerhub.util.SkeletonHelper.hide(binding.rvRecentJobs);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    if (recentJobs.isEmpty()) {
                        binding.tvEmptyRecentJobs.setVisibility(View.VISIBLE);
                        binding.rvRecentJobs.setVisibility(View.GONE);
                    }
                    com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), R.string.error_generic,
                                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                            .setAction("Retry", v -> loadRecentJobs())
                            .show();
                });
    }

    @Override
    public void onJobClick(Job job) {
        if (!isAdded() || job == null || job.jobId == null) return;
        Intent intent = new Intent(requireContext(), JobDetailActivity.class);
        intent.putExtra("extra_job_id", job.jobId);
        startActivity(intent);
    }

    @Override
    public void onSaveClick(Job job, int position) {
        if (job == null || job.jobId == null || dbExecutor == null) return;
        boolean willSave = !job.isSaved;
        job.isSaved = willSave;
        jobAdapter.updateJob(position, job);

        dbExecutor.execute(() -> {
            if (willSave) {
                jobDao.saveJob(toJobEntity(job));
            } else {
                jobDao.deleteByJobId(job.jobId);
            }
        });
    }

    private JobEntity toJobEntity(Job job) {
        JobEntity entity = new JobEntity();
        entity.jobId = job.jobId;
        entity.title = job.title;
        entity.description = job.description;
        entity.salary = job.salary;
        entity.scheduleText = job.scheduleText;
        entity.location = job.location;
        entity.category = job.category;
        entity.employerId = job.employerId;
        entity.employerName = job.employerName;
        entity.isVerified = job.isVerified;
        entity.status = job.status;
        entity.createdAtMillis = job.createdAt != null ? job.createdAt.getTime() : System.currentTimeMillis();
        entity.latitude = job.latitude;
        entity.longitude = job.longitude;
        return entity;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (dbExecutor != null) {
            dbExecutor.shutdown();
            dbExecutor = null;
        }
        binding = null;
    }
}
