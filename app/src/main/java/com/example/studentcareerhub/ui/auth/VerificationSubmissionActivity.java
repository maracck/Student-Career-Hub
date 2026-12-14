package com.example.studentcareerhub.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityVerificationSubmissionBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Verification submission screen for both Students (school ID) and Employers (business documents).
 * Files are uploaded via {@link DocumentUploadHelper} with {@link DocumentUploadHelper.Visibility#PRIVATE_VERIFICATION}
 * (one Firestore document per file/chunk under {@code /verificationDocs/{uid}/files/{fileId}}).
 */
public class VerificationSubmissionActivity extends AppCompatActivity {

    private ActivityVerificationSubmissionBinding binding;
    private FirestoreHelper firestoreHelper;
    private String currentUid;
    private String userRole = AppConstants.ROLE_STUDENT;
    private boolean isAccountVerified = false;

    private Student currentStudent;
    private Employer currentEmployer;
    private final List<VerificationFileDoc> privateDocuments = new ArrayList<>();
    private final List<String> pendingDocumentRefs = new ArrayList<>();

    private final ActivityResultLauncher<String[]> documentPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleDocumentSelected);

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, VerificationSubmissionActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityVerificationSubmissionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                getString(R.string.verification_submission_title));

        firestoreHelper = FirestoreHelper.getInstance();
        currentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUid)) {
            AuthHelper.signOut(this);
            finish();
            return;
        }

        binding.btnUploadDocument.setOnClickListener(view ->
                documentPickerLauncher.launch(new String[]{"image/*", "application/pdf"}));
        binding.btnSubmitVerification.setOnClickListener(view -> submitVerificationRequest());

        loadUserAndVerificationState();
    }

    private void loadUserAndVerificationState() {
        setLoading(true);
        firestoreHelper.userDoc(currentUid).get()
                .addOnSuccessListener(userSnapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    User userAccount = userSnapshot.toObject(User.class);
                    userRole = userAccount != null && !TextUtils.isEmpty(userAccount.role)
                            ? userAccount.role
                            : AppConstants.ROLE_STUDENT;

                    if (AppConstants.ROLE_EMPLOYER.equals(userRole)) {
                        loadEmployerVerification();
                    } else {
                        loadStudentVerification();
                    }
                    loadPrivateVerificationFiles();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Could not load account profile: " + exception.getMessage());
                });
    }

    private void loadStudentVerification() {
        binding.tvUploadSectionTitle.setText("School ID Upload");
        binding.tvRoleGuidance.setText(
                "Upload a clear photo of your valid school ID. An administrator will verify your enrollment and birth date before you can apply for jobs.");

        firestoreHelper.studentDoc(currentUid).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    currentStudent = snapshot.toObject(Student.class);
                    if (currentStudent == null) {
                        currentStudent = new Student();
                    }
                    pendingDocumentRefs.clear();
                    if (!TextUtils.isEmpty(currentStudent.schoolIdRef)) {
                        pendingDocumentRefs.add(currentStudent.schoolIdRef);
                    }
                    if (currentStudent.birthDate != null) {
                        binding.tvBirthDateNote.setVisibility(View.VISIBLE);
                        binding.tvBirthDateNote.setText(
                                "Registered Birth Date: " + DateUtil.formatDate(currentStudent.birthDate)
                                        + (currentStudent.isVerified ? " (Locked after verification)" : ""));
                    } else {
                        binding.tvBirthDateNote.setVisibility(View.GONE);
                    }
                    bindStudentStatus(currentStudent);
                    renderUploadedDocuments();
                })
                .addOnFailureListener(exception -> {
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load student verification.");
                });
    }

    private void loadEmployerVerification() {
        binding.tvUploadSectionTitle.setText("Business Verification Documents");
        binding.tvRoleGuidance.setText(
                "Upload clear photos of your business permit, DTI/SEC registration, or barangay clearance. You can attach multiple documents; each file is stored privately.");
        binding.tvBirthDateNote.setVisibility(View.GONE);

        firestoreHelper.employerDoc(currentUid).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    currentEmployer = snapshot.toObject(Employer.class);
                    if (currentEmployer == null) {
                        currentEmployer = new Employer();
                    }
                    pendingDocumentRefs.clear();
                    if (currentEmployer.verificationDocRefs != null) {
                        for (String docRef : currentEmployer.verificationDocRefs) {
                            if (!TextUtils.isEmpty(docRef) && !pendingDocumentRefs.contains(docRef)) {
                                pendingDocumentRefs.add(docRef);
                            }
                        }
                    }
                    if (!TextUtils.isEmpty(currentEmployer.evidenceUrl)
                            && !pendingDocumentRefs.contains(currentEmployer.evidenceUrl)) {
                        pendingDocumentRefs.add(currentEmployer.evidenceUrl);
                    }
                    bindEmployerStatus(currentEmployer);
                    renderUploadedDocuments();
                })
                .addOnFailureListener(exception -> {
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load employer verification.");
                });
    }

    private void loadPrivateVerificationFiles() {
        firestoreHelper.verificationFilesCol(currentUid).get()
                .addOnSuccessListener(querySnapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    privateDocuments.clear();
                    for (DocumentSnapshot snapshot : querySnapshot.getDocuments()) {
                        VerificationFileDoc fileDoc = snapshot.toObject(VerificationFileDoc.class);
                        if (fileDoc != null && !fileDoc.isChunk) {
                            privateDocuments.add(fileDoc);
                            String builtRef = DocumentUploadHelper.buildFileReference(
                                    currentUid,
                                    fileDoc.fileId != null ? fileDoc.fileId : snapshot.getId(),
                                    DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
                            if (!pendingDocumentRefs.contains(builtRef)) {
                                pendingDocumentRefs.add(builtRef);
                            }
                        }
                    }
                    renderUploadedDocuments();
                });
    }

    private void bindStudentStatus(@NonNull Student student) {
        String status = !TextUtils.isEmpty(student.verificationStatus)
                ? student.verificationStatus
                : (student.isVerified
                ? AppConstants.STUDENT_VERIFICATION_APPROVED
                : AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED);

        isAccountVerified = student.isVerified
                || AppConstants.STUDENT_VERIFICATION_APPROVED.equals(status);

        if (isAccountVerified) {
            applyStatusBadge(
                    "Verified Student",
                    "Approved",
                    R.color.verified,
                    "School ID reviewed by the admin. You can now apply for jobs, and your birth date is locked.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setVisibility(View.GONE);
            binding.btnSubmitVerification.setVisibility(View.GONE);
        } else if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) {
            applyStatusBadge(
                    "Verification Pending",
                    "Pending",
                    R.color.primary,
                    "Your school ID has been submitted and is waiting for admin review. You can still browse jobs while waiting.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setText("Replace School ID Photo");
            binding.btnSubmitVerification.setText("Resubmit for Admin Review");
        } else if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)) {
            applyStatusBadge(
                    "Verification Rejected",
                    "Rejected",
                    R.color.error,
                    "Please review the feedback below and upload a clearer school ID photo.");
            if (!TextUtils.isEmpty(student.verificationRejectedReason)) {
                binding.tvRejectionReason.setVisibility(View.VISIBLE);
                binding.tvRejectionReason.setText("Rejection reason: " + student.verificationRejectedReason);
            } else {
                binding.tvRejectionReason.setVisibility(View.GONE);
            }
            binding.btnUploadDocument.setText("Upload New School ID");
            binding.btnSubmitVerification.setText("Resubmit for Admin Review");
        } else {
            applyStatusBadge(
                    "Not Verified Yet",
                    "Not Submitted",
                    R.color.text_secondary,
                    "Upload your school ID so an admin can verify your student identity and unlock job applications.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setText("Upload School ID Photo");
            binding.btnSubmitVerification.setText("Submit for Admin Review");
        }
    }

    private void bindEmployerStatus(@NonNull Employer employer) {
        String status = employer.getEffectiveVerificationStatus();
        isAccountVerified = employer.isVerified || AppConstants.VERIFICATION_VERIFIED.equals(status);

        if (isAccountVerified) {
            applyStatusBadge(
                    "Verified Employer",
                    "Verified",
                    R.color.verified,
                    "The admin reviewed the submitted business documents. Your verified badge is visible on your employer profile and job postings.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setText("Add Another Document");
            binding.btnSubmitVerification.setVisibility(View.GONE);
        } else if (AppConstants.VERIFICATION_PENDING.equals(status)) {
            applyStatusBadge(
                    "Verification Pending",
                    "Pending",
                    R.color.primary,
                    "Your business documents are currently under admin review.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setText("Add Another Business Document");
            binding.btnSubmitVerification.setText("Update Submitted Documents");
        } else if (AppConstants.VERIFICATION_REJECTED.equals(status)) {
            applyStatusBadge(
                    "Verification Rejected",
                    "Rejected",
                    R.color.error,
                    "Please review the rejection reason below, upload updated business documents, and resubmit.");
            if (!TextUtils.isEmpty(employer.rejectionReason)) {
                binding.tvRejectionReason.setVisibility(View.VISIBLE);
                binding.tvRejectionReason.setText("Rejection reason: " + employer.rejectionReason);
            } else {
                binding.tvRejectionReason.setVisibility(View.GONE);
            }
            binding.btnUploadDocument.setText("Upload Business Document");
            binding.btnSubmitVerification.setText("Resubmit for Admin Review");
        } else {
            applyStatusBadge(
                    "Unverified Business",
                    "Unverified",
                    R.color.text_secondary,
                    "Upload at least one business permit or registration document so an admin can verify your account.");
            binding.tvRejectionReason.setVisibility(View.GONE);
            binding.btnUploadDocument.setText("Upload Business Document");
            binding.btnSubmitVerification.setText("Submit for Admin Review");
        }
    }

    private void applyStatusBadge(
            @NonNull String title,
            @NonNull String chipText,
            int colorRes,
            @NonNull String explanation) {
        int resolvedColor = ContextCompat.getColor(this, colorRes);
        binding.tvStatusTitle.setText(title);
        binding.ivVerificationBadge.setColorFilter(resolvedColor);
        binding.chipStatus.setText(chipText);
        binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(resolvedColor));
        binding.chipStatus.setTextColor(ContextCompat.getColor(this, R.color.white));
        binding.tvStatusExplanation.setText(explanation);
    }

    private void handleDocumentSelected(@Nullable Uri selectedUri) {
        if (selectedUri == null) {
            return;
        }
        setLoading(true);
        DocumentUploadHelper.uploadFile(
                this,
                selectedUri,
                DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setLoading(false);
                        if (AppConstants.ROLE_STUDENT.equals(userRole)) {
                            pendingDocumentRefs.clear();
                        }
                        if (!pendingDocumentRefs.contains(fileReference)) {
                            pendingDocumentRefs.add(fileReference);
                        }
                        privateDocuments.add(metadata);
                        renderUploadedDocuments();
                        SnackbarHelper.show(
                                binding.getRoot(),
                                "Uploaded privately. Tap \"Submit for Admin Review\" to finish.");
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setLoading(false);
                        SnackbarHelper.showLong(
                                binding.getRoot(),
                                "Upload failed: " + exception.getMessage());
                    }
                });
    }

    private void renderUploadedDocuments() {
        binding.layoutUploadedDocsContainer.removeAllViews();

        List<String> displayedRefs = new ArrayList<>();
        for (VerificationFileDoc fileDoc : privateDocuments) {
            String ref = DocumentUploadHelper.buildFileReference(
                    currentUid,
                    fileDoc.fileId,
                    DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
            displayedRefs.add(ref);
            addDocumentRow(
                    !TextUtils.isEmpty(fileDoc.fileName) ? fileDoc.fileName : "Verification Document",
                    fileDoc.uploadedAt != null ? DateUtil.formatDate(fileDoc.uploadedAt) : "Uploaded",
                    ref,
                    fileDoc);
        }

        for (String extraRef : pendingDocumentRefs) {
            if (!TextUtils.isEmpty(extraRef) && !displayedRefs.contains(extraRef)) {
                addDocumentRow("Verification Document", "Attached", extraRef, null);
            }
        }

        binding.tvNoDocuments.setVisibility(
                binding.layoutUploadedDocsContainer.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void addDocumentRow(
            @NonNull String displayName,
            @NonNull String subtitle,
            @NonNull String fileReference,
            @Nullable VerificationFileDoc fileDoc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 8, 0, 8);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textCol.setLayoutParams(textParams);

        TextView titleView = new TextView(this);
        titleView.setText(displayName);
        titleView.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        titleView.setTextSize(14f);

        TextView subView = new TextView(this);
        subView.setText(subtitle);
        subView.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        subView.setTextSize(12f);

        textCol.addView(titleView);
        textCol.addView(subView);
        row.addView(textCol);

        MaterialButton viewBtn = new MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        viewBtn.setText("View");
        viewBtn.setOnClickListener(view ->
                DocumentViewerActivity.open(this, fileReference, displayName));
        row.addView(viewBtn);

        if (!isAccountVerified) {
            MaterialButton removeBtn = new MaterialButton(
                    this, null, com.google.android.material.R.attr.borderlessButtonStyle);
            removeBtn.setText("Remove");
            removeBtn.setTextColor(ContextCompat.getColor(this, R.color.error));
            removeBtn.setOnClickListener(view -> confirmDeleteDoc(fileReference, fileDoc));
            row.addView(removeBtn);
        }

        binding.layoutUploadedDocsContainer.addView(row);
    }

    private void confirmDeleteDoc(
            @NonNull String fileReference,
            @Nullable VerificationFileDoc fileDoc) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Remove Document?")
                .setMessage("This will delete the uploaded verification file from Firestore.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> {
                    setLoading(true);
                    DocumentUploadHelper.deleteUploadedFile(fileReference, new DocumentUploadHelper.DeleteCallback() {
                        @Override
                        public void onSuccess() {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            setLoading(false);
                            pendingDocumentRefs.remove(fileReference);
                            if (fileDoc != null) {
                                privateDocuments.remove(fileDoc);
                            }
                            renderUploadedDocuments();
                            SnackbarHelper.show(binding.getRoot(), "Document removed.");
                        }

                        @Override
                        public void onError(Exception exception) {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            setLoading(false);
                            SnackbarHelper.showLong(binding.getRoot(), "Delete failed: " + exception.getMessage());
                        }
                    });
                })
                .show();
    }

    private void submitVerificationRequest() {
        if (pendingDocumentRefs.isEmpty()) {
            SnackbarHelper.show(binding.getRoot(), "Please upload at least one verification document first.");
            return;
        }

        setLoading(true);
        if (AppConstants.ROLE_EMPLOYER.equals(userRole)) {
            String primaryDocRef = pendingDocumentRefs.get(0);
            Map<String, Object> updates = new HashMap<>();
            updates.put("verificationDocRefs", new ArrayList<>(pendingDocumentRefs));
            updates.put("evidenceUrl", primaryDocRef);
            updates.put("verificationStatus", AppConstants.VERIFICATION_PENDING);
            updates.put("pendingVerification", true);
            updates.put("verificationSubmittedAt", new Date());

            firestoreHelper.employerDoc(currentUid)
                    .set(updates, SetOptions.merge())
                    .addOnSuccessListener(unused -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        AuditLogger.log(
                                currentUid,
                                AppConstants.ROLE_EMPLOYER,
                                AppConstants.AUDIT_VERIFICATION_SUBMITTED,
                                "EMPLOYER_VERIFICATION",
                                currentUid,
                                "Submitted " + pendingDocumentRefs.size() + " private business document(s)");
                        setLoading(false);
                        SnackbarHelper.show(binding.getRoot(), "Business verification submitted for admin review.");
                        loadEmployerVerification();
                    })
                    .addOnFailureListener(exception -> {
                        setLoading(false);
                        SnackbarHelper.showLong(
                                binding.getRoot(),
                                "Failed to submit verification: " + exception.getMessage());
                    });
        } else {
            String schoolIdRef = pendingDocumentRefs.get(pendingDocumentRefs.size() - 1);
            Map<String, Object> updates = new HashMap<>();
            updates.put("schoolIdRef", schoolIdRef);
            updates.put("verificationStatus", AppConstants.STUDENT_VERIFICATION_PENDING);

            firestoreHelper.studentDoc(currentUid)
                    .set(updates, SetOptions.merge())
                    .addOnSuccessListener(unused -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        AuditLogger.log(
                                currentUid,
                                AppConstants.ROLE_STUDENT,
                                AppConstants.AUDIT_VERIFICATION_SUBMITTED,
                                "STUDENT_VERIFICATION",
                                currentUid,
                                "Submitted private school ID document");
                        setLoading(false);
                        SnackbarHelper.show(binding.getRoot(), "School ID submitted for admin review.");
                        loadStudentVerification();
                    })
                    .addOnFailureListener(exception -> {
                        setLoading(false);
                        SnackbarHelper.showLong(
                                binding.getRoot(),
                                "Failed to submit school ID: " + exception.getMessage());
                    });
        }
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnUploadDocument.setEnabled(!loading);
        binding.btnSubmitVerification.setEnabled(!loading);
    }
}
