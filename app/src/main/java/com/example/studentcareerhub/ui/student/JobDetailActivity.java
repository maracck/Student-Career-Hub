package com.example.studentcareerhub.ui.student;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.local.AppDatabase;
import com.example.studentcareerhub.data.local.JobDao;
import com.example.studentcareerhub.data.local.JobEntity;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityJobDetailBinding;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.ToolbarHelper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Frozen Stage 0 host activity for job details.
 * Delegates display rendering to {@link JobDetailDisplaySection} (Track D) and
 * applying to {@link JobDetailApplySection} (Track B).
 */
public class JobDetailActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";

    private ActivityJobDetailBinding binding;
    private JobDetailDisplaySection displaySection;
    private JobDetailApplySection applySection;
    private JobDao jobDao;
    private ExecutorService dbExecutor;

    private String jobId;
    private Job currentJob;
    private boolean isSaved = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityJobDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        if (jobId == null || jobId.trim().isEmpty()) {
            Toast.makeText(this, "Invalid job.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        jobDao = AppDatabase.getInstance(this).jobDao();
        dbExecutor = Executors.newSingleThreadExecutor();

        displaySection = new JobDetailDisplaySection(this, binding.sectionDisplay);
        applySection = new JobDetailApplySection(this, binding.sectionApply, binding.getRoot());

        setupToolbar();
        observeSaveState();
        loadStudentProfile();
        loadJobDetails();
        applySection.setupApplyButton();
    }

    private void setupToolbar() {
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.toolbar);
        binding.btnSave.setOnClickListener(v -> toggleSaveJob());
    }

    private void observeSaveState() {
        jobDao.isJobSaved(jobId).observe(this, saved -> {
            isSaved = Boolean.TRUE.equals(saved);
            binding.btnSave.setImageResource(isSaved
                    ? android.R.drawable.btn_star_big_on
                    : android.R.drawable.btn_star_big_off);
        });
    }

    private void toggleSaveJob() {
        if (currentJob == null) return;
        boolean targetSaved = !isSaved;
        JobEntity entity = jobToEntity(currentJob);
        dbExecutor.execute(() -> {
            if (targetSaved) {
                jobDao.saveJob(entity);
            } else {
                jobDao.deleteByJobId(jobId);
            }
        });
    }

    private void loadStudentProfile() {
        String uid = AuthHelper.getCurrentUid();
        if (uid == null) return;
        FirestoreHelper.getInstance().studentDoc(uid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        Student loadedStudent = doc.toObject(Student.class);
                        applySection.setCurrentStudent(loadedStudent);
                    }
                });
    }

    private void loadJobDetails() {
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.scrollContent.setVisibility(View.INVISIBLE);

        FirestoreHelper.getInstance().jobDoc(jobId).get()
                .addOnSuccessListener(doc -> {
                    binding.progressBar.setVisibility(View.GONE);
                    if (!doc.exists()) {
                        Toast.makeText(this, "Job not found.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    currentJob = doc.toObject(Job.class);
                    if (currentJob != null) {
                        currentJob.jobId = doc.getId();
                        applySection.setCurrentJob(currentJob);
                        displaySection.bindJobData(currentJob);
                        binding.scrollContent.setVisibility(View.VISIBLE);
                    }
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Failed to load job: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    private JobEntity jobToEntity(Job job) {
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
    protected void onResume() {
        super.onResume();
        if (displaySection != null) {
            displaySection.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (displaySection != null) {
            displaySection.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (displaySection != null) {
            displaySection.onDestroy();
        }
        if (dbExecutor != null) {
            dbExecutor.shutdown();
        }
    }
}
