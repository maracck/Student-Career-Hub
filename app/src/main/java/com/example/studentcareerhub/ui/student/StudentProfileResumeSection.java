package com.example.studentcareerhub.ui.student;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionStudentProfileResumeBinding;
import com.example.studentcareerhub.util.CloudinaryUploadUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.SetOptions;

import java.util.Collections;
import java.util.concurrent.ExecutorService;

/**
 * Resume and contact section of {@link StudentProfileFragment} (owned by Track B).
 */
public class StudentProfileResumeSection {

    public interface HostCallbacks {
        void setLoading(boolean loading);
        void onResumeUpdated(@NonNull Student student);
        @Nullable View getRootView();
    }

    private final Fragment fragment;
    private final ActivityResultLauncher<String[]> resumePickerLauncher;

    private SectionStudentProfileResumeBinding binding;
    private FirestoreHelper firestoreHelper;
    private ExecutorService uploadExecutor;
    private HostCallbacks callbacks;
    private String uid;
    private Student currentStudent;
    private String currentResumeUrl = "";

    public StudentProfileResumeSection(@NonNull Fragment fragment) {
        this.fragment = fragment;
        // Must register before Fragment onStart()
        this.resumePickerLauncher = fragment.registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::handleResumeSelected);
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

        binding.btnUploadResume.setOnClickListener(v ->
                resumePickerLauncher.launch(new String[]{
                        "application/pdf",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                }));
        binding.btnRemoveResume.setOnClickListener(v -> removeResume());
    }

    public void populate(@NonNull Student student) {
        this.currentStudent = student;
        this.currentResumeUrl = student.resumeUrl != null ? student.resumeUrl : "";
        updateResumeStatusView();
    }

    @NonNull
    public String getCurrentResumeUrl() {
        return currentResumeUrl != null ? currentResumeUrl : "";
    }

    public void unbindView() {
        this.binding = null;
    }

    private void handleResumeSelected(@Nullable Uri uri) {
        if (uri == null || binding == null || !fragment.isAdded() || callbacks == null) return;

        String filename = getFileNameFromUri(uri);
        ContentResolver resolver = fragment.requireContext().getContentResolver();
        View rootView = callbacks.getRootView();
        if (!CloudinaryUploadUtil.isAcceptedDocument(resolver, uri, filename, false)) {
            if (rootView != null) {
                SnackbarHelper.showLong(rootView, "Please choose a PDF, DOC, or DOCX file (max 5 MB).");
            }
            return;
        }
        if (!CloudinaryUploadUtil.isConfigured()) {
            if (rootView != null) {
                SnackbarHelper.showLong(rootView, "Document upload is not configured yet.");
            }
            return;
        }

        callbacks.setLoading(true);
        binding.btnUploadResume.setEnabled(false);

        uploadExecutor.execute(() -> {
            try {
                String downloadUrl = CloudinaryUploadUtil.uploadDocument(resolver, uri, filename);
                if (!fragment.isAdded()) return;
                fragment.requireActivity().runOnUiThread(() -> {
                    if (binding == null || !fragment.isAdded()) return;
                    currentResumeUrl = downloadUrl;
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
                                if (callbacks.getRootView() != null) {
                                    SnackbarHelper.show(callbacks.getRootView(),
                                            fragment.getString(R.string.resume_uploaded));
                                }
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !fragment.isAdded()) return;
                                callbacks.setLoading(false);
                                binding.btnUploadResume.setEnabled(true);
                                if (callbacks.getRootView() != null) {
                                    SnackbarHelper.show(callbacks.getRootView(),
                                            fragment.getString(R.string.error_generic));
                                }
                            });
                });
            } catch (Exception e) {
                if (!fragment.isAdded()) return;
                fragment.requireActivity().runOnUiThread(() -> {
                    if (binding == null || !fragment.isAdded()) return;
                    callbacks.setLoading(false);
                    binding.btnUploadResume.setEnabled(true);
                    String msg = e.getMessage() != null ? e.getMessage() : fragment.getString(R.string.error_generic);
                    if (callbacks.getRootView() != null) {
                        SnackbarHelper.showLong(callbacks.getRootView(), msg);
                    }
                });
            }
        });
    }

    private String getFileNameFromUri(@NonNull Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = fragment.requireContext().getContentResolver()
                    .query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) {
                        result = cursor.getString(index);
                    }
                }
            }
        }
        if (result == null || result.trim().isEmpty()) {
            result = "resume_" + System.currentTimeMillis();
        }
        return result;
    }

    private void removeResume() {
        if (binding == null || !fragment.isAdded() || callbacks == null) return;
        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle("Remove Resume")
                .setMessage("Remove your uploaded resume from your profile?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Remove", (d, w) -> {
                    callbacks.setLoading(true);
                    firestoreHelper.studentDoc(uid)
                            .set(Collections.singletonMap("resumeUrl", ""), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !fragment.isAdded()) return;
                                callbacks.setLoading(false);
                                currentResumeUrl = "";
                                if (currentStudent != null) {
                                    currentStudent.resumeUrl = "";
                                    callbacks.onResumeUpdated(currentStudent);
                                }
                                updateResumeStatusView();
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

    private void updateResumeStatusView() {
        if (binding == null || !fragment.isAdded()) return;
        if (currentResumeUrl != null && !currentResumeUrl.trim().isEmpty()) {
            String displayName = "Resume uploaded";
            try {
                String path = Uri.parse(currentResumeUrl).getLastPathSegment();
                if (path != null && !path.isEmpty()) {
                    int slash = path.lastIndexOf('/');
                    displayName = slash >= 0 ? path.substring(slash + 1) : path;
                }
            } catch (Exception ignored) {
            }
            binding.tvResumeStatus.setText(displayName);
            binding.tvResumeStatus.setTextColor(fragment.requireContext().getColor(R.color.secondary_dark));
            binding.btnUploadResume.setText("Replace");
            binding.btnRemoveResume.setVisibility(View.VISIBLE);
        } else {
            binding.tvResumeStatus.setText("No resume uploaded");
            binding.tvResumeStatus.setTextColor(fragment.requireContext().getColor(R.color.text_secondary));
            binding.btnUploadResume.setText(R.string.upload_resume);
            binding.btnRemoveResume.setVisibility(View.GONE);
        }
    }
}
