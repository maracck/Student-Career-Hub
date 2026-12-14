package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityCreateJobBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Activity for employers to edit existing job postings.
 * Draft/rejected/pending jobs update directly; Active/Paused live jobs queue changes in
 * {@code pendingEdit} for admin review without altering live fields until approved.
 */
public class EditJobActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";

    private static final String MAP_PICKER_CLASS =
            "com.example.studentcareerhub.ui.common.MapPickerActivity";
    private static final String EXTRA_LATITUDE = "extra_latitude";
    private static final String EXTRA_LONGITUDE = "extra_longitude";
    private static final String EXTRA_ADDRESS = "extra_address";
    private static final String AUDIT_JOB_EDIT_CANCELLED = "JOB_EDIT_CANCELLED";

    private ActivityCreateJobBinding binding;
    private FirestoreHelper firestoreHelper;
    private JobFormController formController;

    private String jobId;
    private String employerId;
    private Job existingJob;
    private String currentJobState = AppConstants.JOB_STATE_ACTIVE;
    private int committedHireCount = 0;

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

        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        firestoreHelper = FirestoreHelper.getInstance();
        employerId = firestoreHelper.getCurrentUid();

        if (TextUtils.isEmpty(jobId) || TextUtils.isEmpty(employerId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), getString(R.string.edit_job));

        formController = new JobFormController(this, binding);
        formController.initialize(this::launchMapPicker);

        binding.btnSaveDraft.setOnClickListener(view -> saveDraftUpdate());
        binding.btnSubmitJob.setOnClickListener(view -> submitChanges());
        binding.btnCancelPendingEdit.setOnClickListener(view -> confirmCancelPendingEdit());

        loadJobDetails();
    }

    private void launchMapPicker() {
        Intent intent = new Intent();
        intent.setClassName(this, MAP_PICKER_CLASS);
        intent.putExtra(EXTRA_LATITUDE, formController.getSelectedLatitude());
        intent.putExtra(EXTRA_LONGITUDE, formController.getSelectedLongitude());
        mapPickerLauncher.launch(intent);
    }

    private void loadJobDetails() {
        setLoading(true);
        firestoreHelper.jobDoc(jobId).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    Job loadedJob = FirestoreHelper.safeToObject(snapshot, Job.class);
                    if (loadedJob == null) {
                        setLoading(false);
                        Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    loadedJob.jobId = snapshot.getId();
                    existingJob = loadedJob;
                    currentJobState = JobPostingRules.resolveJobState(loadedJob);
                    formController.populateFromJob(loadedJob);

                    if (isLiveEditableState(currentJobState)) {
                        loadCommittedHireCountAndConfigureUi();
                    } else {
                        setLoading(false);
                        configureUiForState();
                    }
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    private void loadCommittedHireCountAndConfigureUi() {
        firestoreHelper.applicationsCol()
                .whereEqualTo("jobId", jobId)
                .whereEqualTo("employerId", existingJob.employerId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    List<Application> applications = new ArrayList<>();
                    for (DocumentSnapshot document : querySnapshot.getDocuments()) {
                        Application application = FirestoreHelper.safeToObject(document, Application.class);
                        if (application != null) {
                            applications.add(application);
                        }
                    }
                    committedHireCount = JobPostingRules.countCommittedHires(applications);
                    configureUiForState();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    committedHireCount = Math.max(0, existingJob.slotsFilled);
                    configureUiForState();
                });
    }

    private void configureUiForState() {
        binding.cardStatusBanner.setVisibility(View.GONE);
        binding.cardPendingEditBanner.setVisibility(View.GONE);

        if (AppConstants.JOB_STATE_DRAFT.equals(currentJobState)) {
            binding.btnSaveDraft.setVisibility(View.VISIBLE);
            binding.btnSaveDraft.setText("Save Draft");
            binding.btnSubmitJob.setVisibility(View.VISIBLE);
            binding.btnSubmitJob.setText("Submit for Review");
            formController.setFormEditable(true);
        } else if (AppConstants.JOB_STATE_REJECTED.equals(currentJobState)) {
            binding.cardStatusBanner.setVisibility(View.VISIBLE);
            binding.tvStatusBannerTitle.setText("Rejected by Admin");
            binding.tvStatusBannerMessage.setText(
                    !TextUtils.isEmpty(existingJob.rejectionReason)
                            ? "Reason: " + existingJob.rejectionReason
                            : "Update the details below and resubmit for admin review.");
            binding.btnSaveDraft.setVisibility(View.VISIBLE);
            binding.btnSaveDraft.setText("Save Draft");
            binding.btnSubmitJob.setVisibility(View.VISIBLE);
            binding.btnSubmitJob.setText("Resubmit for Review");
            formController.setFormEditable(true);
        } else if (AppConstants.JOB_STATE_PENDING_REVIEW.equals(currentJobState)) {
            binding.cardStatusBanner.setVisibility(View.VISIBLE);
            binding.tvStatusBannerTitle.setText("Pending Admin Review");
            binding.tvStatusBannerMessage.setText(
                    "This job is waiting for admin approval. You can update it or return it to Draft.");
            binding.btnSaveDraft.setVisibility(View.VISIBLE);
            binding.btnSaveDraft.setText("Save as Draft");
            binding.btnSubmitJob.setVisibility(View.VISIBLE);
            binding.btnSubmitJob.setText("Update Submission");
            formController.setFormEditable(true);
        } else if (isLiveEditableState(currentJobState)) {
            binding.btnSaveDraft.setVisibility(View.GONE);
            binding.btnSubmitJob.setVisibility(View.VISIBLE);
            binding.btnSubmitJob.setText("Submit Edit for Review");

            int minimumSlots = Math.max(1, committedHireCount);
            if (committedHireCount > 0) {
                binding.tilSlotsNeeded.setHelperText(
                        "Minimum slots: " + minimumSlots + " (accepted, hired, or active applicants)");
            }

            boolean hasPendingEdit = existingJob.pendingEdit != null && !existingJob.pendingEdit.isEmpty();
            if (hasPendingEdit) {
                binding.cardPendingEditBanner.setVisibility(View.VISIBLE);
                String submittedText = existingJob.pendingEditSubmittedAt != null
                        ? "Submitted " + DateUtil.getRelativeTime(existingJob.pendingEditSubmittedAt) + ". "
                        : "";
                binding.tvPendingEditDetails.setText(
                        submittedText
                                + "Your live job remains unchanged until an admin approves this edit. "
                                + "Cancel it if you want to submit a different change.");
                binding.btnSubmitJob.setEnabled(false);
                formController.setFormEditable(false);
            } else {
                binding.btnSubmitJob.setEnabled(true);
                formController.setFormEditable(true);
                if (!TextUtils.isEmpty(existingJob.editRejectedReason)) {
                    binding.cardStatusBanner.setVisibility(View.VISIBLE);
                    binding.tvStatusBannerTitle.setText("Previous Edit Rejected");
                    binding.tvStatusBannerMessage.setText("Reason: " + existingJob.editRejectedReason);
                }
            }
        } else {
            binding.cardStatusBanner.setVisibility(View.VISIBLE);
            binding.tvStatusBannerTitle.setText(
                    "Job is " + JobPostingRules.jobStateToLabel(currentJobState));
            String message = AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(currentJobState)
                    && !TextUtils.isEmpty(existingJob.removedReason)
                    ? "Removed by admin: " + existingJob.removedReason
                    : "Closed, filled, or removed postings cannot be edited.";
            binding.tvStatusBannerMessage.setText(message);
            binding.btnSaveDraft.setVisibility(View.GONE);
            binding.btnSubmitJob.setVisibility(View.GONE);
            formController.setFormEditable(false);
        }
    }

    private void saveDraftUpdate() {
        if (existingJob == null) return;
        if (isLiveEditableState(currentJobState)) return;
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

        formController.applyInputToJob(existingJob, formInput, wageCheck.belowMinimum);
        existingJob.jobState = AppConstants.JOB_STATE_DRAFT;
        existingJob.status = AppConstants.JOB_STATE_DRAFT;

        setLoading(true);
        firestoreHelper.jobDoc(jobId).set(existingJob)
                .addOnSuccessListener(unused -> {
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

    private void submitChanges() {
        if (existingJob == null) return;
        if (isLiveEditableState(currentJobState)) {
            submitLiveEditWithFreshSlotFloor();
            return;
        }

        JobPostingRules.JobFormInput formInput = formController.collectInput();
        JobPostingRules.ValidationOutcome outcome = JobPostingRules.validateForReview(formInput, 1);
        if (!outcome.valid) {
            formController.applyValidationErrors(outcome);
            return;
        }
        formController.clearAllErrors();

        boolean wasPendingReview = AppConstants.JOB_STATE_PENDING_REVIEW.equals(currentJobState);
        formController.applyInputToJob(
                existingJob, formInput, outcome.wageCheckResult.belowMinimum);
        existingJob.jobState = AppConstants.JOB_STATE_PENDING_REVIEW;
        existingJob.status = AppConstants.JOB_STATE_PENDING_REVIEW;
        existingJob.rejectionReason = null;

        setLoading(true);
        WriteBatch batch = firestoreHelper.getDb().batch();
        batch.set(firestoreHelper.jobDoc(jobId), existingJob);
        AuditLogger.addToBatch(
                batch,
                employerId,
                AppConstants.ROLE_EMPLOYER,
                wasPendingReview ? AppConstants.AUDIT_JOB_EDIT_SUBMITTED : AppConstants.AUDIT_JOB_SUBMITTED,
                "JOB",
                jobId,
                (wasPendingReview ? "Updated pending submission: " : "Resubmitted job for review: ")
                        + existingJob.title);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Toast.makeText(this, "Submitted for admin review", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void submitLiveEditWithFreshSlotFloor() {
        if (existingJob.pendingEdit != null && !existingJob.pendingEdit.isEmpty()) {
            SnackbarHelper.showLong(
                    binding.getRoot(),
                    "Cancel the current pending edit before submitting another one.");
            return;
        }

        JobPostingRules.JobFormInput formInput = formController.collectInput();
        setLoading(true);
        firestoreHelper.applicationsCol()
                .whereEqualTo("jobId", jobId)
                .whereEqualTo("employerId", existingJob.employerId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    List<Application> applications = new ArrayList<>();
                    for (DocumentSnapshot document : querySnapshot.getDocuments()) {
                        Application application = FirestoreHelper.safeToObject(document, Application.class);
                        if (application != null) {
                            applications.add(application);
                        }
                    }
                    committedHireCount = JobPostingRules.countCommittedHires(applications);
                    int slotFloor = Math.max(1, committedHireCount);
                    if (committedHireCount > 0) {
                        binding.tilSlotsNeeded.setHelperText(
                                "Minimum slots: " + slotFloor + " (accepted, hired, or active applicants)");
                    }

                    JobPostingRules.ValidationOutcome outcome =
                            JobPostingRules.validateForReview(formInput, slotFloor);
                    if (!outcome.valid) {
                        setLoading(false);
                        formController.applyValidationErrors(outcome);
                        return;
                    }
                    formController.clearAllErrors();

                    Map<String, Object> pendingEditMap = JobPostingRules.buildPendingEditMap(
                            formInput, outcome.wageCheckResult.belowMinimum);
                    Map<String, Object> jobDocUpdates = buildLiveEditUpdates(pendingEditMap, new Date());

                    WriteBatch batch = firestoreHelper.getDb().batch();
                    DocumentReference jobRef = firestoreHelper.jobDoc(jobId);
                    batch.update(jobRef, jobDocUpdates);
                    AuditLogger.addToBatch(
                            batch,
                            employerId,
                            AppConstants.ROLE_EMPLOYER,
                            AppConstants.AUDIT_JOB_EDIT_SUBMITTED,
                            "JOB",
                            jobId,
                            "Submitted live job edit for admin approval: " + formInput.title);

                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                if (isFinishing() || isDestroyed()) return;
                                setLoading(false);
                                Toast.makeText(
                                        this,
                                        "Edit submitted for admin approval",
                                        Toast.LENGTH_SHORT).show();
                                setResult(RESULT_OK);
                                finish();
                            })
                            .addOnFailureListener(exception -> {
                                if (isFinishing() || isDestroyed()) return;
                                setLoading(false);
                                SnackbarHelper.show(
                                        binding.getRoot(), getString(R.string.error_generic));
                            });
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void confirmCancelPendingEdit() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Cancel Pending Edit")
                .setMessage("Discard your pending edit request and keep the current live posting as-is?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Cancel Edit", (dialog, which) -> cancelPendingEdit())
                .show();
    }

    private void cancelPendingEdit() {
        setLoading(true);
        Map<String, Object> updates = new HashMap<>();
        updates.put("pendingEdit", FieldValue.delete());
        updates.put("pendingEditSubmittedAt", FieldValue.delete());

        WriteBatch batch = firestoreHelper.getDb().batch();
        batch.update(firestoreHelper.jobDoc(jobId), updates);
        AuditLogger.addToBatch(
                batch,
                employerId,
                AppConstants.ROLE_EMPLOYER,
                AUDIT_JOB_EDIT_CANCELLED,
                "JOB",
                jobId,
                "Employer cancelled pending edit for job: "
                        + (existingJob != null ? existingJob.title : jobId));

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    SnackbarHelper.show(binding.getRoot(), "Pending edit cancelled.");
                    loadJobDetails();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    /**
     * Builds the targeted update payload allowed by {@code firestore.rules} while a job is
     * Active or Paused ({@code pendingEdit} and {@code pendingEditSubmittedAt} only).
     */
    @NonNull
    public static Map<String, Object> buildLiveEditUpdates(
            @NonNull Map<String, Object> pendingEditMap,
            @NonNull Date submittedAt) {
        Map<String, Object> liveEditUpdates = new HashMap<>();
        liveEditUpdates.put("pendingEdit", pendingEditMap);
        liveEditUpdates.put("pendingEditSubmittedAt", submittedAt);
        return liveEditUpdates;
    }

    private static boolean isLiveEditableState(@NonNull String jobState) {
        return AppConstants.JOB_STATE_ACTIVE.equals(jobState)
                || AppConstants.JOB_STATE_PAUSED.equals(jobState);
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSaveDraft.setEnabled(!loading);
        binding.btnSubmitJob.setEnabled(!loading
                && !(isLiveEditableState(currentJobState)
                && existingJob != null
                && existingJob.pendingEdit != null
                && !existingJob.pendingEdit.isEmpty()));
        binding.btnPickLocation.setEnabled(!loading);
        binding.btnCancelPendingEdit.setEnabled(!loading);
    }
}
