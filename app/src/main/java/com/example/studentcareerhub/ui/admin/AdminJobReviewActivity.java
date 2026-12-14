package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminJobReviewBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin review screen for:
 * 1) New job approvals against the compliance checklist,
 * 2) Live-job edit requests (side-by-side old vs. new, post-edit applicant re-check and snapshot refresh), and
 * 3) Content moderation removal of active/paused jobs via {@link ApplicationService#handleJobRemovedByAdmin}.
 */
public class AdminJobReviewActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";
    public static final String EXTRA_LINKED_REPORT_ID = "extra_linked_report_id";

    private ActivityAdminJobReviewBinding binding;
    private FirestoreHelper firestoreHelper;
    private String jobId;
    @Nullable private String linkedReportId;
    @Nullable private Job currentJob;
    @Nullable private AdminJobComplianceHelper.ComplianceReport activeCompliance;
    private boolean isEditReviewMode = false;

    public static void start(
            @NonNull Context context,
            @NonNull String jobId,
            @Nullable String linkedReportId) {
        Intent intent = new Intent(context, AdminJobReviewActivity.class);
        intent.putExtra(EXTRA_JOB_ID, jobId);
        if (!TextUtils.isEmpty(linkedReportId)) {
            intent.putExtra(EXTRA_LINKED_REPORT_ID, linkedReportId);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminJobReviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Job Review");

        firestoreHelper = FirestoreHelper.getInstance();
        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        linkedReportId = getIntent().getStringExtra(EXTRA_LINKED_REPORT_ID);
        if (TextUtils.isEmpty(jobId)) {
            finish();
            return;
        }

        binding.cbCheckFieldsComp.setOnCheckedChangeListener((b, c) -> updateApproveState());
        binding.cbCheckNoFeeMisleading.setOnCheckedChangeListener((b, c) -> updateApproveState());
        binding.cbCheckScheduleLimits.setOnCheckedChangeListener((b, c) -> updateApproveState());

        binding.btnApprove.setOnClickListener(v -> confirmApprove());
        binding.btnReject.setOnClickListener(v -> showRejectDialog());
        binding.btnRemoveJobModeration.setOnClickListener(v -> showRemoveJobDialog());

        loadJob();
    }

    private void loadJob() {
        binding.progressBar.setVisibility(View.VISIBLE);
        firestoreHelper.jobDoc(jobId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    if (!doc.exists()) {
                        SnackbarHelper.showLong(binding.getRoot(), "Job posting not found.");
                        return;
                    }
                    currentJob = doc.toObject(Job.class);
                    if (currentJob == null) return;
                    currentJob.jobId = doc.getId();
                    bindJob(currentJob);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load job: " + e.getMessage());
                });
    }

    private void bindJob(@NonNull Job job) {
        binding.tvJobTitle.setText(!TextUtils.isEmpty(job.title) ? job.title : "Untitled Job");
        binding.tvEmployerInfo.setText("Employer: "
                + (!TextUtils.isEmpty(job.employerName) ? job.employerName : job.employerId)
                + " • ID: " + job.jobId);

        isEditReviewMode = job.pendingEdit != null && !job.pendingEdit.isEmpty();
        binding.chipJobState.setText(isEditReviewMode ? "EDIT_PENDING" : safe(job.jobState));

        if (AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(job.jobState)
                && !TextUtils.isEmpty(job.removedReason)) {
            binding.tvStateReason.setVisibility(View.VISIBLE);
            binding.tvStateReason.setText("Removed reason: " + job.removedReason);
        } else if (AppConstants.JOB_STATE_REJECTED.equals(job.jobState)
                && !TextUtils.isEmpty(job.rejectionReason)) {
            binding.tvStateReason.setVisibility(View.VISIBLE);
            binding.tvStateReason.setText("Rejection reason: " + job.rejectionReason);
        } else if (!TextUtils.isEmpty(job.editRejectedReason)) {
            binding.tvStateReason.setVisibility(View.VISIBLE);
            binding.tvStateReason.setText("Last edit rejected: " + job.editRejectedReason);
        } else {
            binding.tvStateReason.setVisibility(View.GONE);
        }

        Job jobToCheck = isEditReviewMode
                ? AdminJobComplianceHelper.applyPendingEditToCopy(job, job.pendingEdit)
                : job;

        if (isEditReviewMode) {
            binding.cardPendingEdit.setVisibility(View.VISIBLE);
            binding.tvEditSubmittedAt.setText(job.pendingEditSubmittedAt != null
                    ? "Submitted " + DateUtil.formatDate(job.pendingEditSubmittedAt)
                    : "Pending admin approval");
            renderEditDiffs(AdminJobComplianceHelper.computeEditDiffs(job, job.pendingEdit));
        } else {
            binding.cardPendingEdit.setVisibility(View.GONE);
        }

        activeCompliance = AdminJobComplianceHelper.evaluateJobCompliance(jobToCheck);
        renderCompliance(activeCompliance, jobToCheck);
        renderJobFullDetails(jobToCheck);

        boolean canApproveNew = AppConstants.JOB_STATE_PENDING_REVIEW.equals(job.jobState);
        boolean showDecisionBar = isEditReviewMode || canApproveNew;
        binding.layoutDecisionBar.setVisibility(showDecisionBar ? View.VISIBLE : View.GONE);
        binding.layoutManualChecklist.setVisibility(showDecisionBar ? View.VISIBLE : View.GONE);
        binding.btnApprove.setText(isEditReviewMode ? "Approve Edit" : "Approve Job");
        binding.btnReject.setText(isEditReviewMode ? "Reject Edit" : "Reject Job");

        boolean canModerateRemove = AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)
                || AppConstants.JOB_STATE_PAUSED.equals(job.jobState)
                || AppConstants.JOB_STATE_FILLED.equals(job.jobState);
        binding.btnRemoveJobModeration.setVisibility(canModerateRemove ? View.VISIBLE : View.GONE);

        updateApproveState();
    }

    private void renderEditDiffs(@NonNull List<AdminJobComplianceHelper.FieldDiff> diffs) {
        binding.layoutEditDiffsContainer.removeAllViews();
        if (diffs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No changed field values detected in pendingEdit.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            binding.layoutEditDiffsContainer.addView(empty);
            return;
        }
        for (AdminJobComplianceHelper.FieldDiff diff : diffs) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(ContextCompat.getColor(this, R.color.background));
            card.setPadding(20, 14, 20, 14);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = 10;
            card.setLayoutParams(params);

            TextView tvField = new TextView(this);
            tvField.setText(diff.displayLabel);
            tvField.setTextColor(ContextCompat.getColor(this, R.color.primary));
            tvField.setTypeface(null, Typeface.BOLD);
            tvField.setTextSize(12f);

            TextView tvOld = new TextView(this);
            tvOld.setText("Old: " + diff.oldValueDisplay);
            tvOld.setTextColor(ContextCompat.getColor(this, R.color.error));
            tvOld.setTextSize(13f);

            TextView tvNew = new TextView(this);
            tvNew.setText("New: " + diff.newValueDisplay);
            tvNew.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
            tvNew.setTypeface(null, Typeface.BOLD);
            tvNew.setTextSize(13f);

            card.addView(tvField);
            card.addView(tvOld);
            card.addView(tvNew);
            binding.layoutEditDiffsContainer.addView(card);
        }
    }

    private void renderCompliance(
            @NonNull AdminJobComplianceHelper.ComplianceReport report,
            @NonNull Job job) {
        if (report.belowMinimumWageWarning) {
            binding.cardWageWarning.setVisibility(View.VISIBLE);
            binding.tvWageWarningBody.setText(String.format(Locale.US,
                    "Estimated daily pay (₱%.2f/day) is below the %s reference minimum wage (₱%.2f/day). "
                            + "Soft warning only — confirm rates with DOLE / NWPC regional wage orders.",
                    report.estimatedDailyWage,
                    !TextUtils.isEmpty(job.region) ? job.region : AppConstants.DEFAULT_REGION,
                    report.regionalMinimumWage));
        } else {
            binding.cardWageWarning.setVisibility(View.GONE);
        }

        StringBuilder sb = new StringBuilder();
        sb.append(report.missingRequiredFields.isEmpty()
                ? "[PASS] All required fields present\n"
                : "[BLOCK] Missing required fields: " + String.join(", ", report.missingRequiredFields) + "\n");
        sb.append(report.hasCompensationOrOjtAllowance
                ? "[PASS] Compensation / OJT allowance stated\n"
                : "[BLOCK] Compensation missing\n");
        sb.append(report.belowMinimumWageWarning
                ? "[WARN] Pay below regional daily minimum wage (₱" + String.format(Locale.US, "%.0f", report.regionalMinimumWage) + "/day)\n"
                : "[PASS] Pay meets regional minimum wage (or OJT exempt)\n");
        sb.append(report.feeOrDepositFlags.isEmpty()
                ? "[PASS] No fee/deposit keywords detected\n"
                : "[WARN] Fee/deposit keyword(s): " + String.join(", ", report.feeOrDepositFlags) + "\n");
        sb.append(report.misleadingWordingFlags.isEmpty()
                ? "[PASS] No misleading wording detected\n"
                : "[WARN] Misleading keyword(s): " + String.join(", ", report.misleadingWordingFlags) + "\n");
        sb.append(report.scheduleRealistic
                ? "[PASS] Schedule hours & dates realistic\n"
                : "[BLOCK] " + report.scheduleIssue + "\n");
        sb.append(!report.minorSafeguardViolation
                ? "[PASS] Hazardous / minor (RA 9231) limits satisfied\n"
                : "[BLOCK] Minor/hazardous violation: " + String.join(" ", report.minorIssues) + "\n");
        if (AppConstants.JOB_TYPE_SPES.equals(job.jobType)) {
            sb.append(!report.spesDurationViolation
                    ? "[PASS] SPES duration valid (" + report.spesWorkingDays + " working days)\n"
                    : "[BLOCK] " + report.spesIssue + "\n");
        }
        binding.tvAutomatedComplianceSummary.setText(sb.toString().trim());
    }

    private void renderJobFullDetails(@NonNull Job job) {
        double effectivePay = job.payAmount > 0 ? job.payAmount : job.salary;
        StringBuilder sb = new StringBuilder();
        sb.append("Category: ").append(safe(job.category)).append("\n");
        sb.append("Job Type: ").append(safe(job.jobType)).append("\n");
        sb.append("Pay: ₱").append(String.format(Locale.US, "%.2f", effectivePay))
                .append(" (").append(safe(job.payType)).append(")\n");
        sb.append("Region / Location: ").append(safe(job.region)).append(" • ").append(safe(job.location)).append("\n");
        sb.append("Work Days: ").append(job.workDays != null ? String.join(", ", job.workDays) : "—").append("\n");
        sb.append("Shift: ").append(safe(job.startTime)).append(" – ").append(safe(job.endTime))
                .append(" (").append(String.format(Locale.US, "%.1f", job.hoursPerWeek)).append(" hrs/wk)\n");
        sb.append("Dates: ")
                .append(job.startDate != null ? DateUtil.formatDate(job.startDate) : "—")
                .append(" to ")
                .append(job.endDate != null ? DateUtil.formatDate(job.endDate) : "—").append("\n");
        sb.append("Deadline: ")
                .append(job.applicationDeadline != null ? DateUtil.formatDate(job.applicationDeadline) : "—").append("\n");
        sb.append("Age Limits: Min ").append(job.minimumAge)
                .append(job.maximumAge != null ? (", Max " + job.maximumAge) : "")
                .append(" • Hazardous: ").append(job.isHazardous ? "Yes (18+)" : "No").append("\n");
        sb.append("Slots: ").append(job.slotsFilled).append(" / ").append(job.slotsNeeded).append(" filled\n\n");
        sb.append("Description:\n").append(safe(job.description)).append("\n\n");
        sb.append("Qualifications:\n").append(safe(job.qualifications)).append("\n\n");
        sb.append("Responsibilities:\n").append(safe(job.responsibilities));
        binding.tvJobFullDetails.setText(sb.toString());
    }

    private void updateApproveState() {
        boolean checklistChecked = binding.cbCheckFieldsComp.isChecked()
                && binding.cbCheckNoFeeMisleading.isChecked()
                && binding.cbCheckScheduleLimits.isChecked();
        boolean noBlockers = activeCompliance == null || !activeCompliance.hasBlockingViolations();
        binding.btnApprove.setEnabled(checklistChecked && noBlockers);
    }

    private void confirmApprove() {
        if (currentJob == null || activeCompliance == null) return;
        if (activeCompliance.hasBlockingViolations()) {
            SnackbarHelper.showLong(binding.getRoot(),
                    "Resolve blocking compliance violations before approving.");
            return;
        }
        String title = isEditReviewMode ? "Approve Live Job Edit?" : "Approve Job Posting?";
        String msg = isEditReviewMode
                ? "This will apply the proposed changes, refresh open application schedule snapshots, and close applications for students who are no longer eligible."
                : "This will make the job posting Active and visible to students.";
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Approve", (d, w) -> {
                    if (isEditReviewMode) {
                        approveLiveEdit();
                    } else {
                        approveNewJob();
                    }
                })
                .show();
    }

    private void approveNewJob() {
        if (currentJob == null || activeCompliance == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        setActionsEnabled(false);
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("jobState", AppConstants.JOB_STATE_ACTIVE);
        updates.put("status", AppConstants.JOB_ACTIVE);
        updates.put("belowMinimumWageWarning", activeCompliance.belowMinimumWageWarning);
        updates.put("rejectionReason", "");
        batch.update(firestoreHelper.jobDoc(jobId), updates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", jobId);
        notifData.put("jobState", AppConstants.JOB_STATE_ACTIVE);
        NotificationHelper.addToBatch(
                batch,
                currentJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Posting Approved",
                "Your job posting \"" + safe(currentJob.title) + "\" is now live.",
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_APPROVED,
                "JOB",
                jobId,
                "Approved new job: " + safe(currentJob.title)
                        + (activeCompliance.belowMinimumWageWarning ? " [below_min_wage_warning]" : ""));

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.show(binding.getRoot(), "Job approved and now Active.");
                    loadJob();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Approval failed: " + e.getMessage());
                });
    }

    private void approveLiveEdit() {
        if (currentJob == null || currentJob.pendingEdit == null || activeCompliance == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        setActionsEnabled(false);
        final Job updatedJob = AdminJobComplianceHelper.applyPendingEditToCopy(currentJob, currentJob.pendingEdit);
        final List<AdminJobComplianceHelper.FieldDiff> diffs =
                AdminJobComplianceHelper.computeEditDiffs(currentJob, currentJob.pendingEdit);
        final String diffSummary = buildDiffSummary(diffs);

        WriteBatch batch = firestoreHelper.getDb().batch();
        Map<String, Object> jobUpdates = new HashMap<>(currentJob.pendingEdit);
        if (jobUpdates.containsKey("payAmount") && !jobUpdates.containsKey("salary")) {
            jobUpdates.put("salary", updatedJob.payAmount);
        }
        jobUpdates.put("belowMinimumWageWarning", activeCompliance.belowMinimumWageWarning);
        jobUpdates.put("pendingEdit", null);
        jobUpdates.put("pendingEditSubmittedAt", null);
        jobUpdates.put("editRejectedReason", "");
        batch.update(firestoreHelper.jobDoc(jobId), jobUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", jobId);
        NotificationHelper.addToBatch(
                batch,
                currentJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Edit Approved",
                "Your edit request for \"" + safe(updatedJob.title) + "\" was approved and is now live.",
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_EDIT_APPROVED,
                "JOB",
                jobId,
                "Approved live edit (" + diffSummary + ")");

        batch.commit()
                .addOnSuccessListener(unused -> processApplicationsAfterEdit(updatedJob, diffSummary, adminUid))
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to approve edit: " + e.getMessage());
                });
    }

    private void processApplicationsAfterEdit(
            @NonNull Job updatedJob,
            @NonNull String diffSummary,
            @NonNull String adminUid) {
        firestoreHelper.applicationsCol()
                .whereEqualTo("jobId", jobId)
                .get()
                .addOnSuccessListener(appSnapshots -> {
                    Date now = new Date();
                    List<Application> openApps = new ArrayList<>();
                    Map<String, Task<DocumentSnapshot>> studentFetches = new HashMap<>();

                    for (DocumentSnapshot doc : appSnapshots.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app == null || app.status == null) continue;
                        app.applicationId = doc.getId();

                        if (ApplicationStatusRules.isFinalStatus(app.status)
                                || AppConstants.STATUS_OFFER_ACCEPTED.equals(app.status)
                                || AppConstants.STATUS_HIRED.equals(app.status)
                                || AppConstants.STATUS_ACTIVE.equals(app.status)) {
                            // Accepted offers, HIRED, and ACTIVE hires keep their confirmed terms untouched
                            continue;
                        }
                        if (AppConstants.STATUS_OFFERED.equals(app.status) && app.isOfferExpired(now)) {
                            continue;
                        }

                        openApps.add(app);
                        if (!TextUtils.isEmpty(app.studentId) && !studentFetches.containsKey(app.studentId)) {
                            studentFetches.put(app.studentId,
                                    firestoreHelper.studentDoc(app.studentId).get());
                        }
                    }

                    if (openApps.isEmpty()) {
                        finishEditApprovalUi("Live edit approved (no open applications affected).");
                        return;
                    }

                    Tasks.whenAllComplete(new ArrayList<>(studentFetches.values()))
                            .addOnCompleteListener(done -> {
                                Map<String, Student> studentsByUid = new HashMap<>();
                                for (Map.Entry<String, Task<DocumentSnapshot>> entry : studentFetches.entrySet()) {
                                    if (entry.getValue().isSuccessful() && entry.getValue().getResult() != null
                                            && entry.getValue().getResult().exists()) {
                                        Student s = entry.getValue().getResult().toObject(Student.class);
                                        if (s != null) {
                                            s.uid = entry.getKey();
                                            studentsByUid.put(entry.getKey(), s);
                                        }
                                    }
                                }

                                List<Task<?>> followUpTasks = new ArrayList<>();
                                WriteBatch snapshotBatch = firestoreHelper.getDb().batch();
                                int snapshotOps = 0;

                                for (Application application : openApps) {
                                    Student student = studentsByUid.get(application.studentId);
                                    AdminJobComplianceHelper.EligibilityResult eligibility =
                                            AdminJobComplianceHelper.evaluateApplicantEligibility(student, updatedJob, now);

                                    if (!eligibility.eligible) {
                                        String targetStatus = AppConstants.STATUS_OFFERED.equals(application.status)
                                                ? AppConstants.STATUS_OFFER_RESCINDED
                                                : AppConstants.STATUS_JOB_CLOSED;
                                        followUpTasks.add(ApplicationService.getInstance().changeStatus(
                                                application.applicationId,
                                                targetStatus,
                                                adminUid,
                                                AppConstants.ACTOR_SYSTEM,
                                                "job terms changed"));
                                    } else {
                                        Map<String, Object> appUpdates = new HashMap<>();
                                        appUpdates.put("workDays", updatedJob.workDays != null
                                                ? new ArrayList<>(updatedJob.workDays) : new ArrayList<>());
                                        appUpdates.put("startTime", updatedJob.startTime);
                                        appUpdates.put("endTime", updatedJob.endTime);
                                        appUpdates.put("startDate", updatedJob.startDate);
                                        appUpdates.put("endDate", updatedJob.endDate);
                                        appUpdates.put("hoursPerWeek", updatedJob.hoursPerWeek);
                                        if (!TextUtils.isEmpty(updatedJob.title)) {
                                            appUpdates.put("jobTitle", updatedJob.title);
                                        }
                                        snapshotBatch.update(
                                                firestoreHelper.applicationDoc(application.applicationId),
                                                appUpdates);
                                        snapshotOps++;

                                        Map<String, Object> data = new HashMap<>();
                                        data.put("applicationId", application.applicationId);
                                        data.put("jobId", jobId);
                                        NotificationHelper.addToBatch(
                                                snapshotBatch,
                                                application.studentId,
                                                NotificationHelper.TYPE_JOB_NOTICE,
                                                "Job Terms Updated",
                                                "The job \"" + safe(updatedJob.title)
                                                        + "\" was updated (" + diffSummary + ").",
                                                data);
                                        snapshotOps++;

                                        if (snapshotOps >= 400) {
                                            followUpTasks.add(snapshotBatch.commit());
                                            snapshotBatch = firestoreHelper.getDb().batch();
                                            snapshotOps = 0;
                                        }
                                    }
                                }
                                if (snapshotOps > 0) {
                                    followUpTasks.add(snapshotBatch.commit());
                                }

                                if (followUpTasks.isEmpty()) {
                                    finishEditApprovalUi("Live edit approved.");
                                } else {
                                    Tasks.whenAllComplete(followUpTasks).addOnCompleteListener(all ->
                                            finishEditApprovalUi("Live edit approved; open applications updated."));
                                }
                            });
                })
                .addOnFailureListener(e -> finishEditApprovalUi("Live edit approved (applicant refresh failed)."));
    }

    private void finishEditApprovalUi(@NonNull String message) {
        if (isFinishing() || isDestroyed()) return;
        setActionsEnabled(true);
        SnackbarHelper.show(binding.getRoot(), message);
        loadJob();
    }

    private void showRejectDialog() {
        String title = isEditReviewMode ? "Reject Job Edit Request" : "Reject Job Posting";
        TextInputLayout inputLayout = new TextInputLayout(
                this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Written rejection reason (shown to employer)");
        TextInputEditText etReason = new TextInputEditText(inputLayout.getContext());
        etReason.setMinLines(2);
        inputLayout.addView(etReason);

        FrameLayout container = wrapDialogInput(inputLayout);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reject", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = etReason.getText() != null ? etReason.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                inputLayout.setError("A rejection reason is required.");
                return;
            }
            inputLayout.setError(null);
            dialog.dismiss();
            if (isEditReviewMode) {
                rejectLiveEdit(reason);
            } else {
                rejectNewJob(reason);
            }
        }));
        dialog.show();
    }

    private void rejectNewJob(@NonNull String reason) {
        if (currentJob == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        setActionsEnabled(false);
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("jobState", AppConstants.JOB_STATE_REJECTED);
        updates.put("status", AppConstants.JOB_CLOSED);
        updates.put("rejectionReason", reason);
        batch.update(firestoreHelper.jobDoc(jobId), updates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", jobId);
        NotificationHelper.addToBatch(
                batch,
                currentJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Posting Rejected",
                "Your job posting \"" + safe(currentJob.title) + "\" was rejected: " + reason,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                "JOB_REJECTED",
                "JOB",
                jobId,
                "Rejected job (" + reason + ")");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.show(binding.getRoot(), "Job rejected and employer notified.");
                    loadJob();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to reject job: " + e.getMessage());
                });
    }

    private void rejectLiveEdit(@NonNull String reason) {
        if (currentJob == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        setActionsEnabled(false);
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("pendingEdit", null);
        updates.put("pendingEditSubmittedAt", null);
        updates.put("editRejectedReason", reason);
        batch.update(firestoreHelper.jobDoc(jobId), updates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", jobId);
        NotificationHelper.addToBatch(
                batch,
                currentJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Edit Rejected",
                "Your edit request for \"" + safe(currentJob.title) + "\" was rejected: " + reason,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_EDIT_REJECTED,
                "JOB",
                jobId,
                "Rejected live edit (" + reason + ")");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.show(binding.getRoot(), "Live edit rejected and employer notified.");
                    loadJob();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to reject edit: " + e.getMessage());
                });
    }

    private void showRemoveJobDialog() {
        if (currentJob == null) return;
        TextInputLayout inputLayout = new TextInputLayout(
                this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Written removal reason (e.g., fake ad, fee request, misleading)");
        TextInputEditText etReason = new TextInputEditText(inputLayout.getContext());
        etReason.setMinLines(2);
        inputLayout.addView(etReason);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Remove Job (Content Moderation)")
                .setMessage("Moves job to Removed by Admin, rescinds open offers, closes open pre-offer applications, and leaves HIRED/ACTIVE students untouched.")
                .setView(wrapDialogInput(inputLayout))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove Job", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = etReason.getText() != null ? etReason.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                inputLayout.setError("A written removal reason is required.");
                return;
            }
            inputLayout.setError(null);
            dialog.dismiss();
            removeJobByModeration(reason);
        }));
        dialog.show();
    }

    private void removeJobByModeration(@NonNull String reason) {
        if (currentJob == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        setActionsEnabled(false);
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> updates = new HashMap<>();
        updates.put("jobState", AppConstants.JOB_STATE_REMOVED_BY_ADMIN);
        updates.put("status", AppConstants.JOB_CLOSED);
        updates.put("removedReason", reason);
        updates.put("pendingEdit", null);
        updates.put("pendingEditSubmittedAt", null);
        batch.update(firestoreHelper.jobDoc(jobId), updates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", jobId);
        notifData.put("jobState", AppConstants.JOB_STATE_REMOVED_BY_ADMIN);
        NotificationHelper.addToBatch(
                batch,
                currentJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Removed by Admin",
                "Your job posting \"" + safe(currentJob.title) + "\" was removed: " + reason,
                notifData);

        String auditDetails = "Removed job (" + reason + ")"
                + (!TextUtils.isEmpty(linkedReportId) ? " [report=" + linkedReportId + "]" : "");
        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_REMOVED,
                "JOB",
                jobId,
                auditDetails);

        batch.commit()
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Failed to remove job.");
                    }
                    return ApplicationService.getInstance().handleJobRemovedByAdmin(jobId, reason);
                })
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.show(binding.getRoot(),
                            "Job removed by admin; open applications closed.");
                    loadJob();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setActionsEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Moderation removal failed: " + e.getMessage());
                });
    }

    private void setActionsEnabled(boolean enabled) {
        binding.progressBar.setVisibility(enabled ? View.GONE : View.VISIBLE);
        binding.btnApprove.setEnabled(enabled);
        binding.btnReject.setEnabled(enabled);
        binding.btnRemoveJobModeration.setEnabled(enabled);
        if (enabled) updateApproveState();
    }

    private FrameLayout wrapDialogInput(@NonNull TextInputLayout inputLayout) {
        FrameLayout container = new FrameLayout(this);
        int padPx = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(padPx, padPx / 2, padPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return container;
    }

    @NonNull
    private static String buildDiffSummary(@NonNull List<AdminJobComplianceHelper.FieldDiff> diffs) {
        if (diffs.isEmpty()) return "job terms updated";
        List<String> labels = new ArrayList<>();
        for (AdminJobComplianceHelper.FieldDiff diff : diffs) {
            labels.add(diff.displayLabel);
        }
        return String.join(", ", labels);
    }

    @NonNull
    private static String safe(@Nullable String value) {
        return value != null && !value.trim().isEmpty() ? value.trim() : "—";
    }
}
