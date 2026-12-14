package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Report;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityReportFormBinding;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.chip.Chip;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.WriteBatch;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Shared misconduct & fraud reporting form (owned by Track E2).
 * Fixed public signature: {@link #start(Context, String, String, String)}.
 * Callable from Job Detail, Employer Profile, Applicant Profile, and Chat ("Report this conversation").
 */
public class ReportFormActivity extends AppCompatActivity {

    public static final String EXTRA_TARGET_TYPE = "extra_target_type";
    public static final String EXTRA_TARGET_ID = "extra_target_id";
    public static final String EXTRA_ATTACHMENT_ID = "extra_attachment_id";

    private ActivityReportFormBinding binding;
    private FirestoreHelper firestoreHelper;
    private String targetType;
    private String targetId;
    @Nullable private String attachmentId;
    @Nullable private String selectedCategory;
    @Nullable private String currentUserRole;

    private final ActivityResultLauncher<String[]> evidencePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::uploadEvidenceFile);

    public static void start(
            @NonNull Context context,
            @NonNull String targetType,
            @NonNull String targetId,
            @Nullable String attachmentId) {
        Intent intent = new Intent(context, ReportFormActivity.class);
        intent.putExtra(EXTRA_TARGET_TYPE, targetType);
        intent.putExtra(EXTRA_TARGET_ID, targetId);
        if (attachmentId != null) {
            intent.putExtra(EXTRA_ATTACHMENT_ID, attachmentId);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityReportFormBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Report Misconduct");

        if (!AuthHelper.isLoggedIn()) {
            finish();
            return;
        }

        firestoreHelper = FirestoreHelper.getInstance();
        targetType = getIntent().getStringExtra(EXTRA_TARGET_TYPE);
        targetId = getIntent().getStringExtra(EXTRA_TARGET_ID);
        attachmentId = getIntent().getStringExtra(EXTRA_ATTACHMENT_ID);

        if (TextUtils.isEmpty(targetType) || TextUtils.isEmpty(targetId)) {
            SnackbarHelper.show(binding.getRoot(), "Missing report target.");
            finish();
            return;
        }

        setupCategoryChips();
        loadReporterRoleAndRefreshChips();
        loadTargetSummary();

        boolean isConversationReport = AppConstants.REPORT_TARGET_CONVERSATION.equals(targetType)
                || (!TextUtils.isEmpty(attachmentId) && !attachmentId.startsWith("firestore://")
                && !attachmentId.startsWith("http"));
        if (isConversationReport) {
            String convId = !TextUtils.isEmpty(attachmentId) ? attachmentId : targetId;
            if (TextUtils.isEmpty(attachmentId)) {
                attachmentId = convId;
            }
            binding.tvAttachmentBadge.setVisibility(View.VISIBLE);
            binding.tvAttachmentBadge.setText("Conversation thread attached (" + convId + ")");
            binding.btnAttachEvidence.setVisibility(View.GONE);
        } else if (!TextUtils.isEmpty(attachmentId)) {
            binding.tvEvidenceStatus.setVisibility(View.VISIBLE);
            binding.tvEvidenceStatus.setText("Attached evidence: " + attachmentId);
        }

        binding.btnAttachEvidence.setOnClickListener(v ->
                evidencePickerLauncher.launch(new String[]{"image/*", "application/pdf"}));
        binding.btnSubmitReport.setOnClickListener(v -> submitReport());
    }

    @NonNull
    public static List<String> getReportCategoriesForRoleAndTarget(
            @Nullable String reporterRole,
            @Nullable String targetType) {
        if (AppConstants.REPORT_TARGET_STUDENT.equals(targetType)
                || AppConstants.ROLE_EMPLOYER.equals(reporterRole)) {
            return Collections.unmodifiableList(Arrays.asList(
                    "Fake or abusive applicant",
                    "Harassment",
                    "Other"
            ));
        }
        if (AppConstants.REPORT_TARGET_JOB.equals(targetType)
                || AppConstants.REPORT_TARGET_EMPLOYER.equals(targetType)
                || AppConstants.ROLE_STUDENT.equals(reporterRole)) {
            return Collections.unmodifiableList(Arrays.asList(
                    "Fake job advertisement",
                    "Suspicious employer",
                    "Unpaid compensation",
                    "Harassment",
                    "Misleading job description",
                    "Other"
            ));
        }
        return AppConstants.REPORT_CATEGORIES;
    }

    private void loadReporterRoleAndRefreshChips() {
        String reporterUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(reporterUid)) {
            return;
        }
        firestoreHelper.userDoc(reporterUid).get()
                .addOnSuccessListener(userDoc -> {
                    if (isFinishing() || isDestroyed() || !userDoc.exists()) return;
                    currentUserRole = userDoc.getString("role");
                    setupCategoryChips();
                });
    }

    private void setupCategoryChips() {
        binding.chipGroupCategory.setOnCheckedStateChangeListener(null);
        binding.chipGroupCategory.removeAllViews();
        selectedCategory = null;

        List<String> categories = getReportCategoriesForRoleAndTarget(currentUserRole, targetType);
        for (int i = 0; i < categories.size(); i++) {
            String label = categories.get(i);
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setText(label);
            chip.setCheckable(true);
            if (i == 0 || (AppConstants.REPORT_TARGET_CONVERSATION.equals(targetType)
                    && label.equalsIgnoreCase("Harassment"))) {
                chip.setChecked(true);
                selectedCategory = label;
            }
            binding.chipGroupCategory.addView(chip);
        }

        binding.chipGroupCategory.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            Chip selected = group.findViewById(checkedIds.get(0));
            if (selected != null && selected.getText() != null) {
                selectedCategory = selected.getText().toString();
            }
        });
    }

    private void loadTargetSummary() {
        binding.tvTargetTitle.setText(targetType + " • " + targetId);
        binding.tvTargetSubtitle.setText("Loading target info...");

        if (AppConstants.REPORT_TARGET_JOB.equals(targetType)) {
            firestoreHelper.jobDoc(targetId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                String title = doc.getString("title");
                String employerName = doc.getString("employerName");
                binding.tvTargetTitle.setText(!TextUtils.isEmpty(title) ? title : "Job Posting");
                binding.tvTargetSubtitle.setText("Employer: "
                        + (!TextUtils.isEmpty(employerName) ? employerName : doc.getString("employerId")));
            });
        } else if (AppConstants.REPORT_TARGET_EMPLOYER.equals(targetType)) {
            firestoreHelper.employerDoc(targetId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                Employer employer = doc.toObject(Employer.class);
                String name = employer != null ? employer.getEffectiveCompanyName() : "";
                binding.tvTargetTitle.setText(!name.isEmpty() ? name : "Employer Account");
                binding.tvTargetSubtitle.setText("Employer UID: " + targetId);
            });
        } else if (AppConstants.REPORT_TARGET_STUDENT.equals(targetType)) {
            firestoreHelper.userDoc(targetId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                String name = doc.getString("name");
                binding.tvTargetTitle.setText(!TextUtils.isEmpty(name) ? name : "Student Account");
                binding.tvTargetSubtitle.setText("Student UID: " + targetId);
            });
        } else if (AppConstants.REPORT_TARGET_CONVERSATION.equals(targetType)) {
            String convId = !TextUtils.isEmpty(attachmentId) ? attachmentId : targetId;
            firestoreHelper.conversationsCol().document(convId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                Conversation conv = doc.toObject(Conversation.class);
                String jobTitle = conv != null && !TextUtils.isEmpty(conv.jobTitle)
                        ? conv.jobTitle : "In-app conversation";
                binding.tvTargetTitle.setText("Conversation: " + jobTitle);
                binding.tvTargetSubtitle.setText("Thread ID: " + convId);
            });
        }
    }

    private void uploadEvidenceFile(@Nullable Uri fileUri) {
        if (fileUri == null) return;
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnAttachEvidence.setEnabled(false);
        binding.btnSubmitReport.setEnabled(false);

        DocumentUploadHelper.uploadFile(
                this,
                fileUri,
                DocumentUploadHelper.Visibility.APPLICATION_SHARED,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        binding.btnAttachEvidence.setEnabled(true);
                        binding.btnSubmitReport.setEnabled(true);
                        attachmentId = fileReference;
                        binding.tvEvidenceStatus.setVisibility(View.VISIBLE);
                        binding.tvEvidenceStatus.setText("Evidence attached: " + metadata.fileName);
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        binding.btnAttachEvidence.setEnabled(true);
                        binding.btnSubmitReport.setEnabled(true);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Evidence upload failed: " + exception.getMessage());
                    }
                });
    }

    private void submitReport() {
        String reporterUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(reporterUid)) {
            SnackbarHelper.show(binding.getRoot(), "You must be signed in to submit a report.");
            return;
        }
        String details = binding.etDetails.getText() != null
                ? binding.etDetails.getText().toString().trim() : "";
        if (details.length() < 10) {
            binding.tilDetails.setError("Please provide at least 10 characters explaining the issue.");
            return;
        }
        binding.tilDetails.setError(null);
        if (TextUtils.isEmpty(selectedCategory)) {
            SnackbarHelper.show(binding.getRoot(), "Please choose a category.");
            return;
        }

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnSubmitReport.setEnabled(false);

        firestoreHelper.userDoc(reporterUid).get()
                .addOnSuccessListener(userDoc -> {
                    String reporterRole = userDoc.getString("role");
                    if (TextUtils.isEmpty(reporterRole)) reporterRole = AppConstants.ROLE_STUDENT;

                    DocumentReference reportRef = firestoreHelper.reportsCol().document();
                    Report report = new Report();
                    report.reportId = reportRef.getId();
                    report.reporterId = reporterUid;
                    report.reporterRole = reporterRole;
                    report.targetType = targetType;
                    report.targetId = targetId;
                    report.attachmentId = attachmentId;
                    report.category = selectedCategory;
                    report.details = details;
                    report.status = AppConstants.TICKET_STATUS_OPEN;
                    report.createdAt = new Date();

                    WriteBatch batch = firestoreHelper.getDb().batch();
                    batch.set(reportRef, report);
                    AuditLogger.addToBatch(
                            batch,
                            reporterUid,
                            reporterRole,
                            AppConstants.AUDIT_REPORT_FILED,
                            targetType,
                            targetId,
                            "Filed misconduct report [" + selectedCategory + "] id=" + reportRef.getId());

                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                if (isFinishing() || isDestroyed()) return;
                                binding.progressBar.setVisibility(View.GONE);
                                SnackbarHelper.show(binding.getRoot(),
                                        "Report submitted. An administrator will review it.");
                                binding.getRoot().postDelayed(this::finish, 650);
                            })
                            .addOnFailureListener(e -> {
                                if (isFinishing() || isDestroyed()) return;
                                binding.progressBar.setVisibility(View.GONE);
                                binding.btnSubmitReport.setEnabled(true);
                                SnackbarHelper.showLong(binding.getRoot(),
                                        "Failed to submit report: " + e.getMessage());
                            });
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnSubmitReport.setEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not verify account role: " + e.getMessage());
                });
    }
}
