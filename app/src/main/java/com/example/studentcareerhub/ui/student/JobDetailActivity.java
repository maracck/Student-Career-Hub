package com.example.studentcareerhub.ui.student;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.local.AppDatabase;
import com.example.studentcareerhub.data.local.JobDao;
import com.example.studentcareerhub.data.local.JobEntity;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityJobDetailBinding;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.MapTileHelper;
import com.example.studentcareerhub.util.ProfileCompletionUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.CopyrightOverlay;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class JobDetailActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";

    private ActivityJobDetailBinding binding;
    private JobDao jobDao;
    private ExecutorService dbExecutor;

    private String jobId;
    private Job currentJob;
    private Student currentStudent;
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

        setupToolbar();
        observeSaveState();
        loadStudentProfile();
        loadJobDetails();
        setupApplyButton();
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
        if (currentJob == null)
            return;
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
        if (uid == null)
            return;
        FirestoreHelper.getInstance().studentDoc(uid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        currentStudent = doc.toObject(Student.class);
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
                        bindJobData(currentJob);
                        binding.scrollContent.setVisibility(View.VISIBLE);
                    }
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Failed to load job: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    private void bindJobData(Job job) {
        binding.tvJobTitle.setText(job.title != null ? job.title : "");
        binding.tvEmployerName.setText(job.employerName != null ? job.employerName : "");

        if (job.isVerified) {
            binding.ivVerifiedBadge.setVisibility(View.VISIBLE);
            binding.tvVerificationBadge.setText("Verified");
            binding.tvVerificationBadge.setTextColor(ContextCompat.getColor(this, R.color.verified));
            binding.tvVerificationBadge.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_light));
        } else {
            binding.ivVerifiedBadge.setVisibility(View.GONE);
            binding.tvVerificationBadge.setText("Unverified");
            binding.tvVerificationBadge.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            binding.tvVerificationBadge.setBackgroundColor(ContextCompat.getColor(this, R.color.border));
        }

        NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
        binding.tvSalary.setText("₱" + nf.format(job.salary) + "/day");

        binding.tvPostedDate.setText(job.createdAt != null
                ? "Posted " + DateUtil.getRelativeTime(job.createdAt)
                : "");

        binding.chipGroupTags.removeAllViews();
        if (job.category != null && !job.category.trim().isEmpty()) {
            Chip categoryChip = new Chip(this);
            categoryChip.setText(job.category);
            categoryChip.setClickable(false);
            categoryChip.setCheckable(false);
            binding.chipGroupTags.addView(categoryChip);
        }
        for (String tag : job.getScheduleList()) {
            String trimmed = tag.trim();
            if (!trimmed.isEmpty()) {
                Chip scheduleChip = new Chip(this);
                scheduleChip.setText(trimmed);
                scheduleChip.setClickable(false);
                scheduleChip.setCheckable(false);
                binding.chipGroupTags.addView(scheduleChip);
            }
        }

        binding.tvDescription.setText(job.description != null && !job.description.isEmpty()
                ? job.description
                : "No description provided.");

        binding.tvLocation.setText(job.location != null && !job.location.isEmpty()
                ? job.location
                : "Location not specified");

        setupMiniMap(job);
    }

    private void setupMiniMap(Job job) {
        double lat = (job.latitude == 0.0 && job.longitude == 0.0) ? AppConstants.DEFAULT_LAT : job.latitude;
        double lng = (job.latitude == 0.0 && job.longitude == 0.0) ? AppConstants.DEFAULT_LNG : job.longitude;

        GeoPoint jobGeoPoint = new GeoPoint(lat, lng);
        binding.miniMapView.setTileSource(MapTileHelper.getDefaultTileSource());
        binding.miniMapView.setMultiTouchControls(false);
        binding.miniMapView.setOnTouchListener((v, event) -> true);
        binding.miniMapView.getController().setZoom(AppConstants.DETAIL_MAP_ZOOM);
        binding.miniMapView.getController().setCenter(jobGeoPoint);

        binding.miniMapView.getOverlays().clear();
        binding.miniMapView.getOverlays().add(new CopyrightOverlay(this));
        Marker jobMarker = new Marker(binding.miniMapView);
        jobMarker.setPosition(jobGeoPoint);
        jobMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        jobMarker.setTitle(job.title != null ? job.title : "Job Location");
        binding.miniMapView.getOverlays().add(jobMarker);
        binding.miniMapView.invalidate();
    }

    private void setupApplyButton() {
        binding.btnApply.setOnClickListener(v -> {
            if (currentJob == null)
                return;

            if (!AuthHelper.isLoggedIn()) {
                SnackbarHelper.show(binding.getRoot(), "Please sign in to apply.");
                return;
            }

            if (!ProfileCompletionUtil.isComplete(currentStudent)) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Complete Your Profile")
                        .setMessage(ProfileCompletionUtil.getMissingFieldsMessage(currentStudent))
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            if (!currentJob.isVerified) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Unverified Employer")
                        .setMessage(
                                "This employer has not been verified yet. Please exercise caution and verify job details before sharing sensitive information.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Proceed Anyway", (dialog, which) -> submitApplication())
                        .show();
                return;
            }

            submitApplication();
        });
    }

    private void submitApplication() {
        String uid = AuthHelper.getCurrentUid();
        if (uid == null || currentJob == null || currentJob.jobId == null)
            return;

        binding.btnApply.setEnabled(false);

        // Check for duplicate application
        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("jobId", currentJob.jobId)
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(query -> {
                    if (!query.isEmpty()) {
                        Toast.makeText(this, "You have already applied for this job.", Toast.LENGTH_SHORT).show();
                        binding.btnApply.setText(R.string.already_applied);
                        return;
                    }

                    // Build application document
                    com.example.studentcareerhub.data.model.Application application = new com.example.studentcareerhub.data.model.Application();
                    application.jobId = currentJob.jobId;
                    application.jobTitle = currentJob.title;
                    application.employerName = currentJob.employerName;
                    application.studentId = uid;
                    application.employerId = currentJob.employerId;
                    application.status = com.example.studentcareerhub.data.AppConstants.STATUS_PENDING;

                    FirestoreHelper.getInstance().applicationsCol()
                            .add(application)
                            .addOnSuccessListener(ref -> {
                                Toast.makeText(this, R.string.application_submitted, Toast.LENGTH_SHORT).show();
                                binding.btnApply.setText(R.string.already_applied);
                                binding.btnApply.setEnabled(false);
                            })
                            .addOnFailureListener(e -> {
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                                binding.btnApply.setEnabled(true);
                            });
                })
                .addOnFailureListener(e -> {
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                    binding.btnApply.setEnabled(true);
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
        if (binding != null) {
            binding.miniMapView.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (binding != null) {
            binding.miniMapView.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (binding != null) {
            binding.miniMapView.onDetach();
        }
        if (dbExecutor != null) {
            dbExecutor.shutdown();
        }
    }
}
