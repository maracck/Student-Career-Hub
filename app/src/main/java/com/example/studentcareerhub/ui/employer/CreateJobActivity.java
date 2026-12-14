package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityCreateJobBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.WriteBatch;

import java.util.Date;

/**
 * Activity for employers to draft or submit a new job posting for admin approval.
 */
public class CreateJobActivity extends AppCompatActivity {

    private static final String MAP_PICKER_CLASS =
            "com.example.studentcareerhub.ui.common.MapPickerActivity";
    private static final String EXTRA_LATITUDE = "extra_latitude";
    private static final String EXTRA_LONGITUDE = "extra_longitude";
    private static final String EXTRA_ADDRESS = "extra_address";

    private ActivityCreateJobBinding binding;
    private FirestoreHelper firestoreHelper;
    private JobFormController formController;

    private String employerId;
    private String employerName = "";
    private boolean isEmployerVerified = false;

    private final ActivityResultLauncher<Intent> mapPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    double latitude = data.getDoubleExtra(EXTRA_LATITUDE, AppConstants.DEFAULT_LAT);
                    double longitude = data.getDoubleExtra(EXTRA_LONGITUDE, AppConstants.DEFAULT_LNG);
                    String address = data.getStringExtra(EXTRA_ADDRESS);
                    formController.onMapLocationSelected(latitude, longitude, address);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCreateJobBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        firestoreHelper = FirestoreHelper.getInstance();
        employerId = firestoreHelper.getCurrentUid();
        if (TextUtils.isEmpty(employerId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), getString(R.string.post_job));

        formController = new JobFormController(this, binding);
        formController.initialize(this::launchMapPicker);

        binding.btnSaveDraft.setOnClickListener(view -> saveAsDraft());
        binding.btnSubmitJob.setOnClickListener(view -> submitForReview());

        loadEmployerProfile();
    }

    private void launchMapPicker() {
        Intent intent = new Intent();
        intent.setClassName(this, MAP_PICKER_CLASS);
        intent.putExtra(EXTRA_LATITUDE, formController.getSelectedLatitude());
        intent.putExtra(EXTRA_LONGITUDE, formController.getSelectedLongitude());
        mapPickerLauncher.launch(intent);
    }

    private void loadEmployerProfile() {
        firestoreHelper.employerDoc(employerId).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    Employer employer = FirestoreHelper.safeToObject(snapshot, Employer.class);
                    if (employer != null) {
                        employerName = employer.getEffectiveCompanyName();
                        isEmployerVerified = AppConstants.VERIFICATION_VERIFIED
                                .equals(employer.getEffectiveVerificationStatus());
                    }
                });
    }

    private void saveAsDraft() {
        if (!EmailVerificationHelper.requireVerifiedEmail(this, "post a job")) {
            return;
        }
        formController.clearAllErrors();
        JobPostingRules.JobFormInput formInput = formController.collectInput();
        if (TextUtils.isEmpty(formInput.title)) {
            binding.tilJobTitle.setError("Job title is required to save a draft");
            SnackbarHelper.show(binding.getRoot(), "Enter a job title before saving draft.");
            return;
        }

        JobPostingRules.WageCheckResult wageCheck = JobPostingRules.checkMinimumWage(
                formInput.jobType,
                formInput.payType,
                formInput.payAmount != null ? formInput.payAmount : 0.0,
                formInput.region,
                formInput.workDays,
                formInput.startTime,
                formInput.endTime,
                formInput.hoursPerWeek != null ? formInput.hoursPerWeek : 0.0);

        Job draftJob = buildNewJob(formInput, AppConstants.JOB_STATE_DRAFT, wageCheck.belowMinimum);

        setLoading(true);
        firestoreHelper.jobsCol().add(draftJob)
                .addOnSuccessListener(docRef -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Toast.makeText(this, "Draft saved", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void submitForReview() {
        if (!EmailVerificationHelper.requireVerifiedEmail(this, "post a job")) {
            return;
        }
        JobPostingRules.JobFormInput formInput = formController.collectInput();
        JobPostingRules.ValidationOutcome outcome = JobPostingRules.validateForReview(formInput, 1);
        if (!outcome.valid) {
            formController.applyValidationErrors(outcome);
            return;
        }
        formController.clearAllErrors();

        Job pendingJob = buildNewJob(
                formInput,
                AppConstants.JOB_STATE_PENDING_REVIEW,
                outcome.wageCheckResult.belowMinimum);

        setLoading(true);
        DocumentReference newJobRef = firestoreHelper.jobsCol().document();
        WriteBatch batch = firestoreHelper.getDb().batch();
        batch.set(newJobRef, pendingJob);
        AuditLogger.addToBatch(
                batch,
                employerId,
                AppConstants.ROLE_EMPLOYER,
                AppConstants.AUDIT_JOB_SUBMITTED,
                "JOB",
                newJobRef.getId(),
                "Submitted new job for admin review: " + pendingJob.title);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Toast.makeText(this, "Job submitted for admin review", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private Job buildNewJob(
            JobPostingRules.JobFormInput formInput,
            String targetState,
            boolean belowMinWageWarning) {
        Job job = new Job();
        formController.applyInputToJob(job, formInput, belowMinWageWarning);
        job.employerId = employerId;
        job.employerName = employerName;
        job.isVerified = isEmployerVerified;
        job.jobState = targetState;
        job.status = targetState;
        job.slotsFilled = 0;
        job.createdAt = new Date();
        return job;
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSaveDraft.setEnabled(!loading);
        binding.btnSubmitJob.setEnabled(!loading);
        binding.btnPickLocation.setEnabled(!loading);
    }
}
