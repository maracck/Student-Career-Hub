package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Report;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminReportDetailBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.WriteBatch;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Admin investigation screen for misconduct & fraud reports.
 * Supports viewing attached conversations (read-only), removing reported jobs, suspending
 * reported accounts with {@code suspendedReportId}, recording outcomes, and resolving reports.
 */
public class AdminReportDetailActivity extends AppCompatActivity {

    public static final String EXTRA_REPORT_ID = "extra_report_id";

    private ActivityAdminReportDetailBinding binding;
    private FirestoreHelper firestoreHelper;
    private String reportId;
    @Nullable private Report currentReport;
    @Nullable private Job targetJob;
    @Nullable private User targetAccountUser;
    @Nullable private String selectedOutcome;
    @Nullable private String attachedConversationId;

    public static void start(@NonNull Context context, @NonNull String reportId) {
        Intent intent = new Intent(context, AdminReportDetailActivity.class);
        intent.putExtra(EXTRA_REPORT_ID, reportId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminReportDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Report Investigation");

        firestoreHelper = FirestoreHelper.getInstance();
        reportId = getIntent().getStringExtra(EXTRA_REPORT_ID);
        if (TextUtils.isEmpty(reportId)) {
            finish();
            return;
        }

        setupOutcomeChips();

        binding.btnMarkInReview.setOnClickListener(v -> markInReview());
        binding.btnOpenConversation.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(attachedConversationId)) {
                AdminConversationReviewActivity.start(this, reportId, attachedConversationId);
            }
        });
        binding.btnViewEvidence.setOnClickListener(v -> {
            if (currentReport != null && !TextUtils.isEmpty(currentReport.attachmentId)) {
                DocumentViewerActivity.open(this, currentReport.attachmentId, "Report Evidence");
            }
        });
        binding.btnInspectJob.setOnClickListener(v -> {
            if (currentReport != null && AppConstants.REPORT_TARGET_JOB.equals(currentReport.targetType)) {
                AdminJobReviewActivity.start(this, currentReport.targetId, reportId);
            }
        });
        binding.btnRemoveReportedJob.setOnClickListener(v -> promptRemoveReportedJob());
        binding.btnSuspendReportedAccount.setOnClickListener(v -> {
            if (targetAccountUser != null) {
                AdminAccountActionHelper.showSuspendDialog(
                        this,
                        targetAccountUser,
                        reportId,
                        () -> {
                            selectOutcomeChip(AppConstants.REPORT_OUTCOME_ACCOUNT_SUSPENDED);
                            if (binding.etActionTaken.getText() == null
                                    || binding.etActionTaken.getText().toString().trim().isEmpty()) {
                                binding.etActionTaken.setText("Suspended reported account (" + targetAccountUser.uid + ").");
                            }
                            loadTargetDetails();
                        });
            }
        });
        binding.btnResolveReport.setOnClickListener(v -> resolveReport());

        loadReport();
    }

    private void setupOutcomeChips() {
        for (int i = 0; i < AppConstants.REPORT_OUTCOMES.size(); i++) {
            String outcome = AppConstants.REPORT_OUTCOMES.get(i);
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setTag(outcome);
            chip.setText(formatOutcomeLabel(outcome));
            chip.setCheckable(true);
            if (i == 0) {
                chip.setChecked(true);
                selectedOutcome = outcome;
            }
            binding.chipGroupOutcome.addView(chip);
        }

        binding.chipGroupOutcome.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            Chip chip = group.findViewById(checkedIds.get(0));
            if (chip != null && chip.getTag() instanceof String) {
                selectedOutcome = (String) chip.getTag();
            }
        });
    }

    private void selectOutcomeChip(@NonNull String outcome) {
        selectedOutcome = outcome;
        for (int i = 0; i < binding.chipGroupOutcome.getChildCount(); i++) {
            View child = binding.chipGroupOutcome.getChildAt(i);
            if (child instanceof Chip && outcome.equals(child.getTag())) {
                ((Chip) child).setChecked(true);
                break;
            }
        }
    }

    private void loadReport() {
        binding.progressBar.setVisibility(View.VISIBLE);
        firestoreHelper.reportDoc(reportId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    if (!doc.exists()) {
                        SnackbarHelper.showLong(binding.getRoot(), "Report not found.");
                        return;
                    }
                    currentReport = doc.toObject(Report.class);
                    if (currentReport == null) return;
                    currentReport.reportId = doc.getId();
                    bindReport(currentReport);
                    loadReporterInfo(currentReport.reporterId);
                    loadTargetDetails();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load report: " + e.getMessage());
                });
    }

    private void bindReport(@NonNull Report report) {
        binding.tvCategory.setText(!TextUtils.isEmpty(report.category) ? report.category : "Misconduct Report");
        String status = !TextUtils.isEmpty(report.status) ? report.status : AppConstants.TICKET_STATUS_OPEN;
        binding.chipStatus.setText(status);

        binding.tvTargetInfo.setText("Target: " + safe(report.targetType) + " (" + safe(report.targetId) + ")");
        binding.tvReportDetails.setText(!TextUtils.isEmpty(report.details) ? report.details : "No details.");
        binding.tvReporterInfo.setText("Reported by " + safe(report.reporterRole) + " (" + safe(report.reporterId) + ")"
                + (report.createdAt != null ? " • " + DateUtil.formatDate(report.createdAt) : ""));

        boolean isOpen = AppConstants.TICKET_STATUS_OPEN.equals(status);
        boolean isResolved = AppConstants.TICKET_STATUS_RESOLVED.equals(status);
        binding.btnMarkInReview.setVisibility(isOpen ? View.VISIBLE : View.GONE);

        if (!TextUtils.isEmpty(report.outcome)) {
            selectOutcomeChip(report.outcome);
        }
        if (!TextUtils.isEmpty(report.actionTaken)) {
            binding.etActionTaken.setText(report.actionTaken);
        }

        if (isResolved) {
            binding.tvResolvedMeta.setVisibility(View.VISIBLE);
            binding.tvResolvedMeta.setText("Resolved "
                    + (report.resolvedAt != null ? DateUtil.formatDate(report.resolvedAt) : "")
                    + (!TextUtils.isEmpty(report.resolvedBy) ? " by " + report.resolvedBy : ""));
            binding.btnResolveReport.setText("Update Resolution");
        } else {
            binding.tvResolvedMeta.setVisibility(View.GONE);
            binding.btnResolveReport.setText("Resolve Report");
        }

        // Attachment / conversation detection
        attachedConversationId = null;
        binding.btnOpenConversation.setVisibility(View.GONE);
        binding.btnViewEvidence.setVisibility(View.GONE);

        if (AppConstants.REPORT_TARGET_CONVERSATION.equals(report.targetType)) {
            attachedConversationId = !TextUtils.isEmpty(report.attachmentId) ? report.attachmentId : report.targetId;
            binding.btnOpenConversation.setVisibility(View.VISIBLE);
        } else if (!TextUtils.isEmpty(report.attachmentId)) {
            if (report.attachmentId.startsWith("firestore://") || report.attachmentId.startsWith("http")) {
                binding.btnViewEvidence.setVisibility(View.VISIBLE);
            } else {
                attachedConversationId = report.attachmentId;
                binding.btnOpenConversation.setVisibility(View.VISIBLE);
            }
        }
    }

    private void loadReporterInfo(@Nullable String reporterId) {
        if (TextUtils.isEmpty(reporterId) || currentReport == null) return;
        firestoreHelper.userDoc(reporterId).get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed() || !doc.exists() || currentReport == null) return;
            String name = doc.getString("name");
            String email = doc.getString("email");
            String label = !TextUtils.isEmpty(name) ? name : email;
            if (!TextUtils.isEmpty(label)) {
                binding.tvReporterInfo.setText("Reported by " + label + " (" + safe(currentReport.reporterRole) + ")"
                        + (currentReport.createdAt != null ? " • " + DateUtil.formatDate(currentReport.createdAt) : ""));
            }
        });
    }

    private void loadTargetDetails() {
        if (currentReport == null) return;
        binding.btnInspectJob.setVisibility(View.GONE);
        binding.btnRemoveReportedJob.setVisibility(View.GONE);
        binding.btnSuspendReportedAccount.setVisibility(View.GONE);

        String type = currentReport.targetType;
        String targetId = currentReport.targetId;

        if (AppConstants.REPORT_TARGET_JOB.equals(type) && !TextUtils.isEmpty(targetId)) {
            binding.btnInspectJob.setVisibility(View.VISIBLE);
            firestoreHelper.jobDoc(targetId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                if (!doc.exists()) {
                    binding.tvTargetResolvedSummary.setText("Job posting not found.");
                    return;
                }
                targetJob = doc.toObject(Job.class);
                if (targetJob == null) return;
                targetJob.jobId = doc.getId();
                binding.tvTargetResolvedSummary.setText("Job: " + safe(targetJob.title)
                        + " • State: " + safe(targetJob.jobState)
                        + "\nEmployer: " + safe(targetJob.employerName));
                boolean canRemove = !AppConstants.JOB_STATE_REMOVED_BY_ADMIN.equals(targetJob.jobState)
                        && !AppConstants.JOB_STATE_CLOSED.equals(targetJob.jobState);
                binding.btnRemoveReportedJob.setVisibility(canRemove ? View.VISIBLE : View.GONE);

                if (!TextUtils.isEmpty(targetJob.employerId)) {
                    loadTargetUserForSuspend(targetJob.employerId);
                }
            });
        } else if (AppConstants.REPORT_TARGET_EMPLOYER.equals(type) && !TextUtils.isEmpty(targetId)) {
            firestoreHelper.employerDoc(targetId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                Employer emp = doc.toObject(Employer.class);
                String name = emp != null ? emp.getEffectiveCompanyName() : "";
                binding.tvTargetResolvedSummary.setText("Employer: "
                        + (!name.isEmpty() ? name : targetId)
                        + (emp != null ? " • Verification: " + emp.getEffectiveVerificationStatus() : ""));
            });
            loadTargetUserForSuspend(targetId);
        } else if (AppConstants.REPORT_TARGET_STUDENT.equals(type) && !TextUtils.isEmpty(targetId)) {
            loadTargetUserForSuspend(targetId);
        } else if (AppConstants.REPORT_TARGET_CONVERSATION.equals(type)) {
            String convId = !TextUtils.isEmpty(attachedConversationId) ? attachedConversationId : targetId;
            firestoreHelper.conversationsCol().document(convId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                Conversation conv = doc.toObject(Conversation.class);
                if (conv != null) {
                    binding.tvTargetResolvedSummary.setText("Conversation on job: "
                            + safe(conv.jobTitle) + "\nLast message: " + safe(conv.lastMessage));
                }
            });
        }
    }

    private void loadTargetUserForSuspend(@NonNull String uid) {
        firestoreHelper.userDoc(uid).get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed() || !doc.exists()) return;
            targetAccountUser = doc.toObject(User.class);
            if (targetAccountUser == null) return;
            targetAccountUser.uid = doc.getId();

            boolean suspended = AppConstants.ACCOUNT_STATE_SUSPENDED
                    .equalsIgnoreCase(targetAccountUser.accountState);
            if (currentReport != null
                    && !AppConstants.REPORT_TARGET_JOB.equals(currentReport.targetType)) {
                binding.tvTargetResolvedSummary.setText(safe(targetAccountUser.role) + ": "
                        + safe(targetAccountUser.name) + " (" + safe(targetAccountUser.email) + ")"
                        + "\nAccount State: " + safe(targetAccountUser.accountState));
            }
            if (!suspended && !AppConstants.ROLE_ADMIN.equals(targetAccountUser.role)) {
                binding.btnSuspendReportedAccount.setVisibility(View.VISIBLE);
            } else {
                binding.btnSuspendReportedAccount.setVisibility(View.GONE);
            }
        });
    }

    private void markInReview() {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;
        binding.progressBar.setVisibility(View.VISIBLE);

        firestoreHelper.reportDoc(reportId)
                .update("status", AppConstants.TICKET_STATUS_IN_REVIEW)
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), "Report marked In Review.");
                    loadReport();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Update failed: " + e.getMessage());
                });
    }

    private void promptRemoveReportedJob() {
        if (targetJob == null) return;
        TextInputLayout inputLayout = new TextInputLayout(
                this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Written removal reason");
        TextInputEditText etReason = new TextInputEditText(inputLayout.getContext());
        etReason.setMinLines(2);
        inputLayout.addView(etReason);

        FrameLayout container = new FrameLayout(this);
        int padPx = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(padPx, padPx / 2, padPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Remove Reported Job")
                .setMessage("Removes \"" + safe(targetJob.title) + "\", rescinds open offers, closes open pre-offer applications, and leaves HIRED/ACTIVE hires untouched.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove Job", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = etReason.getText() != null ? etReason.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                inputLayout.setError("Please enter a removal reason.");
                return;
            }
            dialog.dismiss();
            executeRemoveReportedJob(reason);
        }));
        dialog.show();
    }

    private void executeRemoveReportedJob(@NonNull String reason) {
        if (targetJob == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        binding.progressBar.setVisibility(View.VISIBLE);
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> jobUpdates = new HashMap<>();
        jobUpdates.put("jobState", AppConstants.JOB_STATE_REMOVED_BY_ADMIN);
        jobUpdates.put("status", AppConstants.JOB_CLOSED);
        jobUpdates.put("removedReason", reason);
        jobUpdates.put("pendingEdit", null);
        jobUpdates.put("pendingEditSubmittedAt", null);
        batch.update(firestoreHelper.jobDoc(targetJob.jobId), jobUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("jobId", targetJob.jobId);
        notifData.put("reportId", reportId);
        NotificationHelper.addToBatch(
                batch,
                targetJob.employerId,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Job Removed by Admin",
                "Your job posting \"" + safe(targetJob.title) + "\" was removed: " + reason,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_REMOVED,
                "JOB",
                targetJob.jobId,
                "Removed job from report " + reportId + ": " + reason);

        batch.commit()
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null
                                ? task.getException()
                                : new IllegalStateException("Job removal commit failed.");
                    }
                    return ApplicationService.getInstance().handleJobRemovedByAdmin(targetJob.jobId, reason);
                })
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    selectOutcomeChip(AppConstants.REPORT_OUTCOME_JOB_REMOVED);
                    if (binding.etActionTaken.getText() == null
                            || binding.etActionTaken.getText().toString().trim().isEmpty()) {
                        binding.etActionTaken.setText("Removed job posting: " + reason);
                    }
                    SnackbarHelper.show(binding.getRoot(), "Job removed and applicants updated.");
                    loadTargetDetails();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to remove job: " + e.getMessage());
                });
    }

    private void resolveReport() {
        if (currentReport == null) return;
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        String actionTaken = binding.etActionTaken.getText() != null
                ? binding.etActionTaken.getText().toString().trim() : "";
        if (actionTaken.isEmpty()) {
            binding.tilActionTaken.setError("Record the action taken before resolving.");
            return;
        }
        binding.tilActionTaken.setError(null);
        String outcome = !TextUtils.isEmpty(selectedOutcome)
                ? selectedOutcome : AppConstants.REPORT_OUTCOME_NO_VIOLATION;

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnResolveReport.setEnabled(false);

        Date now = new Date();
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> reportUpdates = new HashMap<>();
        reportUpdates.put("status", AppConstants.TICKET_STATUS_RESOLVED);
        reportUpdates.put("outcome", outcome);
        reportUpdates.put("actionTaken", actionTaken);
        reportUpdates.put("resolvedBy", adminUid);
        reportUpdates.put("resolvedAt", now);
        batch.update(firestoreHelper.reportDoc(reportId), reportUpdates);

        if (!TextUtils.isEmpty(currentReport.reporterId)) {
            Map<String, Object> reporterData = new HashMap<>();
            reporterData.put("reportId", reportId);
            reporterData.put("outcome", outcome);
            NotificationHelper.addToBatch(
                    batch,
                    currentReport.reporterId,
                    NotificationHelper.TYPE_JOB_NOTICE,
                    "Report Resolved",
                    "Your misconduct report (" + safe(currentReport.category)
                            + ") was resolved with outcome: " + formatOutcomeLabel(outcome),
                    reporterData);
        }

        if (AppConstants.REPORT_OUTCOME_WARNING_ISSUED.equals(outcome) && targetAccountUser != null) {
            Map<String, Object> warnData = new HashMap<>();
            warnData.put("reportId", reportId);
            NotificationHelper.addToBatch(
                    batch,
                    targetAccountUser.uid,
                    NotificationHelper.TYPE_JOB_NOTICE,
                    "Policy Warning Issued",
                    "An administrator issued a policy warning regarding your account: " + actionTaken,
                    warnData);
        }

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_REPORT_RESOLVED,
                "REPORT",
                reportId,
                "Resolved report (" + outcome + "): " + actionTaken);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnResolveReport.setEnabled(true);
                    SnackbarHelper.show(binding.getRoot(), "Report resolved and logged.");
                    loadReport();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnResolveReport.setEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to resolve report: " + e.getMessage());
                });
    }

    @NonNull
    private static String formatOutcomeLabel(@NonNull String outcome) {
        switch (outcome) {
            case AppConstants.REPORT_OUTCOME_NO_VIOLATION: return "No Violation";
            case AppConstants.REPORT_OUTCOME_WARNING_ISSUED: return "Warning Issued";
            case AppConstants.REPORT_OUTCOME_JOB_REMOVED: return "Job Removed";
            case AppConstants.REPORT_OUTCOME_ACCOUNT_SUSPENDED: return "Account Suspended";
            case AppConstants.REPORT_OUTCOME_DISMISSED: return "Dismissed";
            default: return outcome;
        }
    }

    @NonNull
    private static String safe(@Nullable String value) {
        return value != null && !value.trim().isEmpty() ? value.trim() : "—";
    }
}
