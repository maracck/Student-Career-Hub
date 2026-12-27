package com.example.studentcareerhub.ui.student;

import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionJobDetailApplyBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.auth.VerificationSubmissionActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.ProfileCompletionUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Apply section of {@link JobDetailActivity} (owned by Track B).
 * Enforces the verified-student gate, checks reapply eligibility and blocking age/minor rules,
 * displays the no-fee notice, and launches {@link ApplyJobActivity}.
 */
public class JobDetailApplySection {

    private final AppCompatActivity activity;
    private final SectionJobDetailApplyBinding binding;
    private final View rootView;

    @Nullable private Job currentJob;
    @Nullable private Student currentStudent;
    @Nullable private String currentUserRole;
    private boolean roleResolved = false;
    private boolean hasCompletedInitialResume = false;

    public JobDetailApplySection(
            @NonNull AppCompatActivity activity,
            @NonNull SectionJobDetailApplyBinding binding,
            @NonNull View rootView) {
        this.activity = activity;
        this.binding = binding;
        this.rootView = rootView;

        if (AuthHelper.isLoggedIn()) {
            loadCurrentUserRole();
        } else {
            roleResolved = true;
        }

        activity.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onResume(@NonNull LifecycleOwner owner) {
                if (!hasCompletedInitialResume) {
                    hasCompletedInitialResume = true;
                    return;
                }
                refreshStudentAndApplicationState();
            }
        });
    }

    public static boolean shouldShowApplySection(
            @Nullable String viewerRole,
            @Nullable String viewerUid,
            @Nullable Job job) {
        if (viewerUid != null && job != null && !viewerUid.trim().isEmpty()
                && viewerUid.equals(job.employerId)) {
            return false;
        }
        return !AppConstants.ROLE_EMPLOYER.equals(viewerRole)
                && !AppConstants.ROLE_ADMIN.equals(viewerRole);
    }

    public static boolean isHiddenJobStateForStudents(@Nullable String jobState) {
        return AppConstants.JOB_STATE_DRAFT.equals(jobState)
                || AppConstants.JOB_STATE_PENDING_REVIEW.equals(jobState)
                || AppConstants.JOB_STATE_PAUSED.equals(jobState)
                || AppConstants.JOB_STATE_REJECTED.equals(jobState)
                || AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(jobState);
    }

    private void loadCurrentUserRole() {
        String uid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(uid)) {
            roleResolved = true;
            return;
        }
        FirestoreHelper.getInstance().userDoc(uid).get()
                .addOnSuccessListener(doc -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    currentUserRole = doc.exists() ? doc.getString("role") : null;
                    roleResolved = true;
                    evaluateApplyGateAndExistingApplication();
                })
                .addOnFailureListener(e -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    roleResolved = true;
                    evaluateApplyGateAndExistingApplication();
                });
    }

    public void setCurrentJob(@Nullable Job job) {
        this.currentJob = job;
        evaluateApplyGateAndExistingApplication();
    }

    public void setCurrentStudent(@Nullable Student student) {
        this.currentStudent = student;
        evaluateApplyGateAndExistingApplication();
    }

    public void setupApplyButton() {
        binding.btnVerificationGateAction.setOnClickListener(v ->
                VerificationSubmissionActivity.start(activity));

        binding.btnApply.setOnClickListener(v -> {
            if (currentJob == null) return;
            if (!shouldShowApplySection(currentUserRole, AuthHelper.getCurrentUid(), currentJob)) {
                return;
            }

            if (!AuthHelper.isLoggedIn()) {
                SnackbarHelper.show(rootView, "Please sign in to apply.");
                return;
            }

            if (!EmailVerificationHelper.isEmailVerified()) {
                EmailVerificationHelper.requireVerifiedEmail(activity, "apply for jobs");
                return;
            }

            ApplyPreflightHelper.VerificationGateResult verificationResult =
                    ApplyPreflightHelper.evaluateStudentVerification(currentStudent);
            if (!verificationResult.canApply) {
                renderVerificationGate(verificationResult);
                return;
            }

            if (!ProfileCompletionUtil.isComplete(currentStudent)) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Complete Your Profile")
                        .setMessage(ProfileCompletionUtil.getMissingFieldsMessage(currentStudent))
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            ApplyPreflightHelper.AgeEligibilityResult ageResult =
                    ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                            currentStudent, currentJob, new Date());
            if (!ageResult.allowed) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Cannot Apply for This Job")
                        .setMessage(ageResult.blockReason != null
                                ? ageResult.blockReason
                                : "You do not meet the age or minor-safeguard requirements for this job.")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            if (!currentJob.isVerified) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Unverified Employer")
                        .setMessage(
                                "This employer has not been verified yet. Legitimate employers must never charge fees or deposits. Verify details carefully before sharing information.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Proceed to Form", (dialog, which) -> openApplyForm())
                        .show();
                return;
            }

            openApplyForm();
        });

        evaluateApplyGateAndExistingApplication();
    }

    private void refreshStudentAndApplicationState() {
        String uid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(uid) || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        FirestoreHelper.getInstance().studentDoc(uid).get()
                .addOnSuccessListener(doc -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (doc.exists()) {
                        Student refreshedStudent = doc.toObject(Student.class);
                        if (refreshedStudent != null) {
                            this.currentStudent = refreshedStudent;
                        }
                    }
                    evaluateApplyGateAndExistingApplication();
                });
    }

    private void evaluateApplyGateAndExistingApplication() {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        if (!shouldShowApplySection(currentUserRole, AuthHelper.getCurrentUid(), currentJob)) {
            binding.getRoot().setVisibility(View.GONE);
            return;
        }

        if (AppConstants.ROLE_STUDENT.equals(currentUserRole)
                && currentJob != null
                && isHiddenJobStateForStudents(currentJob.jobState)) {
            Toast.makeText(activity, "This job posting is not currently available.", Toast.LENGTH_SHORT).show();
            activity.finish();
            return;
        }

        if (!AuthHelper.isLoggedIn()) {
            binding.getRoot().setVisibility(View.VISIBLE);
            binding.cardVerificationGate.setVisibility(View.GONE);
            binding.tvApplyStateHint.setVisibility(View.GONE);
            binding.btnApply.setVisibility(View.VISIBLE);
            binding.btnApply.setEnabled(true);
            binding.btnApply.setText(R.string.apply);
            return;
        }

        if (!roleResolved && currentStudent == null) {
            binding.getRoot().setVisibility(View.GONE);
            return;
        }

        binding.getRoot().setVisibility(View.VISIBLE);

        if (currentStudent == null) {
            // Wait for frozen JobDetailActivity.loadStudentProfile() callback before gating
            binding.cardVerificationGate.setVisibility(View.GONE);
            binding.btnApply.setVisibility(View.VISIBLE);
            binding.btnApply.setEnabled(false);
            binding.btnApply.setText("Checking eligibility…");
            return;
        }

        ApplyPreflightHelper.VerificationGateResult verificationResult =
                ApplyPreflightHelper.evaluateStudentVerification(currentStudent);
        if (!verificationResult.canApply) {
            renderVerificationGate(verificationResult);
            return;
        }

        binding.cardVerificationGate.setVisibility(View.GONE);
        binding.btnApply.setVisibility(View.VISIBLE);
        checkExistingApplicationStatus();
    }

    private void renderVerificationGate(@NonNull ApplyPreflightHelper.VerificationGateResult result) {
        binding.cardVerificationGate.setVisibility(View.VISIBLE);
        binding.tvVerificationGateTitle.setText(result.title);
        binding.tvVerificationGateMessage.setText(result.message);
        binding.btnVerificationGateAction.setText(result.actionLabel);
        binding.tvApplyStateHint.setVisibility(View.GONE);
        binding.btnApply.setVisibility(View.GONE);
    }

    private void checkExistingApplicationStatus() {
        String uid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(uid) || currentJob == null || TextUtils.isEmpty(currentJob.jobId)) {
            binding.btnApply.setEnabled(false);
            binding.btnApply.setText(R.string.apply);
            binding.tvApplyStateHint.setVisibility(View.GONE);
            return;
        }

        final String targetJobId = currentJob.jobId;
        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("jobId", targetJobId)
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(query -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (currentJob == null || !targetJobId.equals(currentJob.jobId)) return;

                    List<Application> existingApplications = new ArrayList<>();
                    Date now = new Date();
                    if (query != null) {
                        for (DocumentSnapshot doc : query.getDocuments()) {
                            Application app = doc.toObject(Application.class);
                            if (app != null) {
                                app.applicationId = doc.getId();
                                existingApplications.add(app);
                                if (AppConstants.STATUS_OFFERED.equals(app.status) && app.isOfferExpired(now)) {
                                    ApplicationService.getInstance().expireOfferIfPast(app);
                                }
                            }
                        }
                    }

                    ApplicationService.ReapplyEligibility eligibility =
                            ApplicationService.evaluateReapplyEligibility(
                                    existingApplications, currentJob, now);

                    if (!eligibility.allowed) {
                        binding.btnApply.setEnabled(false);
                        binding.btnApply.setText(resolveBlockedButtonLabel(existingApplications, currentJob));
                        if (!TextUtils.isEmpty(eligibility.blockReason)) {
                            binding.tvApplyStateHint.setVisibility(View.VISIBLE);
                            binding.tvApplyStateHint.setText(eligibility.blockReason);
                        } else {
                            binding.tvApplyStateHint.setVisibility(View.GONE);
                        }
                    } else {
                        binding.btnApply.setEnabled(true);
                        boolean hasPriorExit = !existingApplications.isEmpty();
                        binding.btnApply.setText(hasPriorExit ? "Apply Again" : activity.getString(R.string.apply));
                        binding.tvApplyStateHint.setVisibility(hasPriorExit ? View.VISIBLE : View.GONE);
                        if (hasPriorExit) {
                            binding.tvApplyStateHint.setText("Your previous application ended; you may submit a new application.");
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    binding.btnApply.setEnabled(true);
                    binding.btnApply.setText(R.string.apply);
                });
    }

    @NonNull
    private String resolveBlockedButtonLabel(
            @NonNull List<Application> existingApplications,
            @NonNull Job job) {
        Date now = new Date();
        for (Application existing : existingApplications) {
            if (existing == null || existing.status == null) continue;
            if (AppConstants.STATUS_HIRE_CANCELLED.equals(existing.status)
                    || AppConstants.STATUS_ENDED.equals(existing.status)) {
                return "Cannot Reapply";
            }
            if (AppConstants.STATUS_OFFERED.equals(existing.status) && existing.isOfferExpired(now)) {
                continue;
            }
            if (!com.example.studentcareerhub.service.ApplicationStatusRules.isFinalStatus(existing.status)) {
                return "Applied · " + AppConstants.getStudentStatusLabel(existing.status);
            }
        }
        boolean isActiveJob = job.jobState != null
                ? AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)
                : !AppConstants.JOB_CLOSED.equals(job.status);
        if (!isActiveJob) {
            return "Job Closed";
        }
        if (job.applicationDeadline != null && !job.applicationDeadline.after(now)) {
            return "Deadline Passed";
        }
        return activity.getString(R.string.already_applied);
    }

    private void openApplyForm() {
        if (currentJob == null || TextUtils.isEmpty(currentJob.jobId)) return;
        ApplyJobActivity.start(activity, currentJob.jobId);
    }
}
