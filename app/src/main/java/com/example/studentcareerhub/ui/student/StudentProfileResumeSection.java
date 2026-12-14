package com.example.studentcareerhub.ui.student;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionStudentProfileResumeBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.ui.common.LegalDocumentActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.SetOptions;

import java.util.Collections;
import java.util.concurrent.ExecutorService;

/**
 * Resume and contact section of {@link StudentProfileFragment} (owned by Track B).
 * Uses {@link DocumentUploadHelper} ({@link DocumentUploadHelper.Visibility#APPLICATION_SHARED}),
 * {@link ResumeBuilderActivity}, {@link DocumentViewerActivity}, {@link LegalDocumentActivity},
 * and {@link AuditLogger}.
 */
public class StudentProfileResumeSection {

    public interface HostCallbacks {
        void setLoading(boolean loading);
        void onResumeUpdated(@NonNull Student student);
        @Nullable View getRootView();
    }

    private final Fragment fragment;
    private final ActivityResultLauncher<String[]> resumePickerLauncher;
    private final ActivityResultLauncher<Intent> resumeBuilderLauncher;

    private SectionStudentProfileResumeBinding binding;
    private FirestoreHelper firestoreHelper;
    private ExecutorService uploadExecutor;
    private HostCallbacks callbacks;
    private String uid;
    private Student currentStudent;
    private String currentResumeUrl = "";
    private String cachedResumeDisplayName = "";

    public StudentProfileResumeSection(@NonNull Fragment fragment) {
        this.fragment = fragment;
        // Must register both launchers before Fragment onStart()
        this.resumePickerLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::handleResumeSelected);
        this.resumeBuilderLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                        return;
                    }
                    String generatedRef = result.getData().getStringExtra(ResumeBuilderActivity.EXTRA_RESUME_REF);
                    String generatedName = result.getData().getStringExtra(ResumeBuilderActivity.EXTRA_RESUME_NAME);
                    if (!TextUtils.isEmpty(generatedRef)) {
                        currentResumeUrl = generatedRef;
                        cachedResumeDisplayName = !TextUtils.isEmpty(generatedName)
                                ? generatedName
                                : "Generated Resume";
                        if (currentStudent != null) {
                            currentStudent.resumeUrl = generatedRef;
                            if (callbacks != null) {
                                callbacks.onResumeUpdated(currentStudent);
                            }
                        }
                        updateResumeStatusView();
                    }
                });
    }

    public void bindView(
            @NonNull SectionStudentProfileResumeBinding binding,
            @NonNull FirestoreHelper firestoreHelper,
            @NonNull ExecutorService uploadExecutor,
            @NonNull String uid,
            @NonNull HostCallbacks callbacks) {
        this.binding = binding;
        this.firestoreHelper = firestoreHelper;
        this.uploadExecutor = uploadExecutor;
        this.uid = uid;
        this.callbacks = callbacks;

        binding.btnSaveMobile.setOnClickListener(v -> saveContactNumber());
        binding.btnUploadResume.setOnClickListener(v ->
                resumePickerLauncher.launch(new String[]{
                        "application/pdf",
                        "image/jpeg",
                        "image/png",
                        "image/webp"
                }));
        binding.btnGenerateResume.setOnClickListener(v -> {
            if (!fragment.isAdded()) return;
            resumeBuilderLauncher.launch(ResumeBuilderActivity.createIntent(fragment.requireContext()));
        });
        binding.btnViewResume.setOnClickListener(v -> {
            if (!fragment.isAdded() || TextUtils.isEmpty(currentResumeUrl)) return;
            DocumentViewerActivity.open(fragment.requireContext(), currentResumeUrl, "My Resume");
        });
        binding.btnRemoveResume.setOnClickListener(v -> removeResume());
        binding.btnOpenPrivacyPolicy.setOnClickListener(v -> {
            if (fragment.isAdded()) {
                LegalDocumentActivity.openPrivacyPolicy(fragment.requireContext());
            }
        });
        binding.btnOpenTermsOfService.setOnClickListener(v -> {
            if (fragment.isAdded()) {
                LegalDocumentActivity.openTermsOfService(fragment.requireContext());
            }
        });
    }

    public void populate(@NonNull Student student) {
        this.currentStudent = student;
        this.currentResumeUrl = student.resumeUrl != null ? student.resumeUrl : "";
        this.cachedResumeDisplayName = "";
        if (binding != null) {
            binding.etMobileNumber.setText(student.mobileNumber != null ? student.mobileNumber : "");
        }
        updateResumeStatusView();
        resolveFirestoreResumeFileNameIfNeeded();
    }

    @NonNull
    public String getCurrentResumeUrl() {
        return currentResumeUrl != null ? currentResumeUrl : "";
    }

    public void unbindView() {
        this.binding = null;
    }

    private void saveContactNumber() {
        if (binding == null || !fragment.isAdded() || callbacks == null) return;
        String mobile = binding.etMobileNumber.getText() != null
                ? binding.etMobileNumber.getText().toString().trim()
                : "";
        if (mobile.length() < 7) {
            binding.tilMobileNumber.setError("Enter a valid contact number");
            return;
        }
        binding.tilMobileNumber.setError(null);

        callbacks.setLoading(true);
        binding.btnSaveMobile.setEnabled(false);
        firestoreHelper.studentDoc(uid)
                .set(Collections.singletonMap("mobileNumber", mobile), SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (binding == null || !fragment.isAdded()) return;
                    callbacks.setLoading(false);
                    binding.btnSaveMobile.setEnabled(true);
                    if (currentStudent != null) {
                        currentStudent.mobileNumber = mobile;
                    }
                    AuditLogger.log(
                            uid,
                            AppConstants.ROLE_STUDENT,
                            ApplyPreflightHelper.AUDIT_CONTACT_UPDATED,
                            "STUDENT",
                            uid,
                            "Updated contact number on student profile");
                    View rootView = callbacks.getRootView();
                    if (rootView != null) {
                        SnackbarHelper.show(rootView, "Contact number saved.");
                    }
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !fragment.isAdded()) return;
                    callbacks.setLoading(false);
                    binding.btnSaveMobile.setEnabled(true);
                    View rootView = callbacks.getRootView();
                    if (rootView != null) {
                        SnackbarHelper.show(rootView, fragment.getString(R.string.error_generic));
                    }
                });
    }

    private void handleResumeSelected(@Nullable Uri uri) {
        if (uri == null || binding == null || !fragment.isAdded() || callbacks == null) return;

        callbacks.setLoading(true);
        binding.btnUploadResume.setEnabled(false);

        DocumentUploadHelper.uploadFile(
                fragment.requireContext(),
                uri,
                DocumentUploadHelper.Visibility.APPLICATION_SHARED,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        if (binding == null || !fragment.isAdded()) return;
                        currentResumeUrl = fileReference;
                        cachedResumeDisplayName = metadata != null && !TextUtils.isEmpty(metadata.fileName)
                                ? metadata.fileName
                                : "Resume uploaded";
                        if (currentStudent != null) {
                            currentStudent.resumeUrl = currentResumeUrl;
                        }
                        firestoreHelper.studentDoc(uid)
                                .set(Collections.singletonMap("resumeUrl", currentResumeUrl), SetOptions.merge())
                                .addOnSuccessListener(unused -> {
                                    if (binding == null || !fragment.isAdded()) return;
                                    callbacks.setLoading(false);
                                    binding.btnUploadResume.setEnabled(true);
                                    updateResumeStatusView();
                                    if (currentStudent != null) {
                                        callbacks.onResumeUpdated(currentStudent);
                                    }
                                    AuditLogger.log(
                                            uid,
                                            AppConstants.ROLE_STUDENT,
                                            ApplyPreflightHelper.AUDIT_RESUME_UPLOADED,
                                            "STUDENT",
                                            uid,
                                            "Uploaded resume " + cachedResumeDisplayName);
                                    View rootView = callbacks.getRootView();
                                    if (rootView != null) {
                                        SnackbarHelper.show(rootView, fragment.getString(R.string.resume_uploaded));
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    if (binding == null || !fragment.isAdded()) return;
                                    callbacks.setLoading(false);
                                    binding.btnUploadResume.setEnabled(true);
                                    View rootView = callbacks.getRootView();
                                    if (rootView != null) {
                                        SnackbarHelper.show(rootView, fragment.getString(R.string.error_generic));
                                    }
                                });
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (binding == null || !fragment.isAdded()) return;
                        callbacks.setLoading(false);
                        binding.btnUploadResume.setEnabled(true);
                        String message = exception != null && !TextUtils.isEmpty(exception.getMessage())
                                ? exception.getMessage()
                                : fragment.getString(R.string.error_generic);
                        View rootView = callbacks.getRootView();
                        if (rootView != null) {
                            SnackbarHelper.showLong(rootView, message);
                        }
                    }
                });
    }

    private void removeResume() {
        if (binding == null || !fragment.isAdded() || callbacks == null) return;
        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle("Remove Resume")
                .setMessage("Remove your active resume from your profile? Previously submitted applications will keep the resume snapshot you sent.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Remove", (d, w) -> {
                    callbacks.setLoading(true);
                    // Clear profile reference only; keep /sharedUploads doc intact for past applications.
                    firestoreHelper.studentDoc(uid)
                            .set(Collections.singletonMap("resumeUrl", ""), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !fragment.isAdded()) return;
                                callbacks.setLoading(false);
                                currentResumeUrl = "";
                                cachedResumeDisplayName = "";
                                if (currentStudent != null) {
                                    currentStudent.resumeUrl = "";
                                    callbacks.onResumeUpdated(currentStudent);
                                }
                                updateResumeStatusView();
                                AuditLogger.log(
                                        uid,
                                        AppConstants.ROLE_STUDENT,
                                        ApplyPreflightHelper.AUDIT_RESUME_REMOVED,
                                        "STUDENT",
                                        uid,
                                        "Removed active resume from profile");
                                Toast.makeText(fragment.requireContext(), "Resume removed", Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !fragment.isAdded()) return;
                                callbacks.setLoading(false);
                                Toast.makeText(fragment.requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                            });
                })
                .show();
    }

    private void resolveFirestoreResumeFileNameIfNeeded() {
        if (TextUtils.isEmpty(currentResumeUrl)
                || !currentResumeUrl.startsWith(DocumentUploadHelper.SCHEME_FIRESTORE)) {
            return;
        }
        DocumentReference fileRef = DocumentUploadHelper.parseFileReference(currentResumeUrl);
        if (fileRef == null) return;
        final String requestedUrl = currentResumeUrl;
        fileRef.get().addOnSuccessListener(snapshot -> {
            if (binding == null || !fragment.isAdded()) return;
            if (!requestedUrl.equals(currentResumeUrl) || !snapshot.exists()) return;
            String fileName = snapshot.getString("fileName");
            if (!TextUtils.isEmpty(fileName)) {
                cachedResumeDisplayName = fileName;
                updateResumeStatusView();
            }
        });
    }

    private void updateResumeStatusView() {
        if (binding == null || !fragment.isAdded()) return;
        if (!TextUtils.isEmpty(currentResumeUrl)) {
            String displayName;
            if (!TextUtils.isEmpty(cachedResumeDisplayName)) {
                displayName = cachedResumeDisplayName;
            } else if (currentResumeUrl.startsWith(DocumentUploadHelper.SCHEME_FIRESTORE)) {
                displayName = "Resume saved (ready to view)";
            } else {
                displayName = "Resume uploaded";
                try {
                    String path = Uri.parse(currentResumeUrl).getLastPathSegment();
                    if (!TextUtils.isEmpty(path)) {
                        int slash = path.lastIndexOf('/');
                        displayName = slash >= 0 ? path.substring(slash + 1) : path;
                    }
                } catch (Exception ignored) {
                }
            }
            binding.tvResumeStatus.setText(displayName);
            binding.tvResumeStatus.setTextColor(fragment.requireContext().getColor(R.color.secondary_dark));
            binding.btnUploadResume.setText("Replace");
            binding.btnViewResume.setVisibility(View.VISIBLE);
            binding.btnRemoveResume.setVisibility(View.VISIBLE);
        } else {
            binding.tvResumeStatus.setText("No resume uploaded");
            binding.tvResumeStatus.setTextColor(fragment.requireContext().getColor(R.color.text_secondary));
            binding.btnUploadResume.setText(R.string.upload_resume);
            binding.btnViewResume.setVisibility(View.GONE);
            binding.btnRemoveResume.setVisibility(View.GONE);
        }
    }
}
