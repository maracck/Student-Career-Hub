package com.example.studentcareerhub.ui.student;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityResumeBuilderBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Built-in Resume Builder & Editor for students.
 * Pre-fills fields from the student's profile, renders a JPEG resume via {@link ResumeImageRenderer},
 * uploads it via {@link DocumentUploadHelper} ({@link DocumentUploadHelper.Visibility#APPLICATION_SHARED}),
 * saves {@code resumeUrl} and draft fields on {@code /students/{uid}}, and logs the action via
 * {@link AuditLogger}.
 */
public class ResumeBuilderActivity extends AppCompatActivity {

    public static final String EXTRA_RESUME_REF = "extra_resume_ref";
    public static final String EXTRA_RESUME_NAME = "extra_resume_name";

    private ActivityResumeBuilderBinding binding;
    private FirestoreHelper firestoreHelper;
    private ExecutorService renderExecutor;
    private String studentUid;

    @NonNull
    public static Intent createIntent(@NonNull Context context) {
        return new Intent(context, ResumeBuilderActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityResumeBuilderBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                getString(R.string.resume_builder_title));

        firestoreHelper = FirestoreHelper.getInstance();
        renderExecutor = Executors.newSingleThreadExecutor();
        studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) {
            Toast.makeText(this, "Please sign in to build your resume.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.btnGenerateResume.setOnClickListener(v -> generateAndSaveResume());
        loadProfileDefaults();
    }

    private void loadProfileDefaults() {
        setLoading(true);
        Task<DocumentSnapshot> userTask = firestoreHelper.userDoc(studentUid).get();
        Task<DocumentSnapshot> studentTask = firestoreHelper.studentDoc(studentUid).get();

        Tasks.whenAllComplete(userTask, studentTask)
                .addOnSuccessListener(tasks -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);

                    FirebaseUser authUser = FirebaseAuth.getInstance().getCurrentUser();
                    if (authUser != null) {
                        if (!TextUtils.isEmpty(authUser.getDisplayName())) {
                            binding.etFullName.setText(authUser.getDisplayName());
                        }
                        if (!TextUtils.isEmpty(authUser.getEmail())) {
                            binding.etEmail.setText(authUser.getEmail());
                        }
                    }

                    if (userTask.isSuccessful() && userTask.getResult() != null && userTask.getResult().exists()) {
                        User user = userTask.getResult().toObject(User.class);
                        if (user != null) {
                            if (!TextUtils.isEmpty(user.name)) binding.etFullName.setText(user.name);
                            if (!TextUtils.isEmpty(user.email)) binding.etEmail.setText(user.email);
                        }
                    }

                    if (studentTask.isSuccessful() && studentTask.getResult() != null
                            && studentTask.getResult().exists()) {
                        DocumentSnapshot studentDoc = studentTask.getResult();
                        Student student = studentDoc.toObject(Student.class);
                        if (student != null) {
                            if (!TextUtils.isEmpty(student.mobileNumber)) {
                                binding.etMobileNumber.setText(student.mobileNumber);
                            }
                            if (!TextUtils.isEmpty(student.school)) {
                                binding.etSchool.setText(student.school);
                            }
                            if (!TextUtils.isEmpty(student.course)) {
                                binding.etCourse.setText(student.course);
                            }
                            if (!TextUtils.isEmpty(student.yearLevel)) {
                                binding.etYearLevel.setText(student.yearLevel);
                            }
                            if (student.skills != null && !student.skills.isEmpty()) {
                                binding.etSkills.setText(TextUtils.join(", ", student.skills));
                            }
                            if (student.scheduleAvailable != null && !student.scheduleAvailable.isEmpty()) {
                                binding.etAvailability.setText(TextUtils.join(", ", student.scheduleAvailable));
                            }
                        }
                        String savedSummary = studentDoc.getString("resumeSummary");
                        String savedExperience = studentDoc.getString("resumeExperience");
                        String savedAchievements = studentDoc.getString("resumeAchievements");
                        if (!TextUtils.isEmpty(savedSummary)) binding.etSummary.setText(savedSummary);
                        if (!TextUtils.isEmpty(savedExperience)) binding.etExperience.setText(savedExperience);
                        if (!TextUtils.isEmpty(savedAchievements)) binding.etAchievements.setText(savedAchievements);
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Could not pre-fill profile details.");
                });
    }

    private void generateAndSaveResume() {
        ResumeImageRenderer.ResumeDraft draft = new ResumeImageRenderer.ResumeDraft();
        draft.fullName = textOf(binding.etFullName);
        draft.email = textOf(binding.etEmail);
        draft.mobileNumber = textOf(binding.etMobileNumber);
        draft.school = textOf(binding.etSchool);
        draft.course = textOf(binding.etCourse);
        draft.yearLevel = textOf(binding.etYearLevel);
        draft.skillsText = textOf(binding.etSkills);
        draft.availabilityText = textOf(binding.etAvailability);
        draft.summary = textOf(binding.etSummary);
        draft.experience = textOf(binding.etExperience);
        draft.achievements = textOf(binding.etAchievements);

        String validationError = ResumeImageRenderer.validateDraft(draft);
        if (validationError != null) {
            if (TextUtils.isEmpty(draft.fullName)) {
                binding.tilFullName.setError("Full name is required");
            } else {
                binding.tilFullName.setError(null);
            }
            SnackbarHelper.showLong(binding.getRoot(), validationError);
            return;
        }
        binding.tilFullName.setError(null);

        setLoading(true);
        String fileName = ResumeImageRenderer.buildSafeFileName(draft.fullName);

        renderExecutor.execute(() -> {
            byte[] jpegBytes;
            try {
                jpegBytes = ResumeImageRenderer.renderResumeToJpegBytes(draft);
            } catch (Exception renderError) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not generate resume image: " + renderError.getMessage());
                });
                return;
            }

            DocumentUploadHelper.uploadImageBytes(
                    studentUid,
                    fileName,
                    "image/jpeg",
                    jpegBytes,
                    DocumentUploadHelper.Visibility.APPLICATION_SHARED,
                    new DocumentUploadHelper.UploadCallback() {
                        @Override
                        public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                            if (isFinishing() || isDestroyed()) return;
                            persistGeneratedResume(fileReference, fileName, draft);
                        }

                        @Override
                        public void onError(Exception exception) {
                            if (isFinishing() || isDestroyed()) return;
                            setLoading(false);
                            SnackbarHelper.showLong(binding.getRoot(),
                                    "Resume upload failed: " + exception.getMessage());
                        }
                    });
        });
    }

    private void persistGeneratedResume(
            @NonNull String resumeFileReference,
            @NonNull String fileName,
            @NonNull ResumeImageRenderer.ResumeDraft draft) {
        Map<String, Object> studentUpdates = new HashMap<>();
        studentUpdates.put("resumeUrl", resumeFileReference);
        studentUpdates.put("resumeSummary", draft.summary);
        studentUpdates.put("resumeExperience", draft.experience);
        studentUpdates.put("resumeAchievements", draft.achievements);
        if (!TextUtils.isEmpty(draft.mobileNumber)) {
            studentUpdates.put("mobileNumber", draft.mobileNumber);
        }

        firestoreHelper.studentDoc(studentUid).set(studentUpdates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    AuditLogger.log(
                            studentUid,
                            AppConstants.ROLE_STUDENT,
                            ApplyPreflightHelper.AUDIT_RESUME_GENERATED,
                            "STUDENT",
                            studentUid,
                            "Generated resume " + fileName);

                    Intent resultIntent = new Intent();
                    resultIntent.putExtra(EXTRA_RESUME_REF, resumeFileReference);
                    resultIntent.putExtra(EXTRA_RESUME_NAME, fileName);
                    setResult(RESULT_OK, resultIntent);

                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Resume Generated")
                            .setMessage("Your resume (" + fileName + ") has been saved to your profile.")
                            .setNeutralButton("Preview", (dialog, which) -> {
                                DocumentViewerActivity.open(this, resumeFileReference, "Generated Resume");
                                finish();
                            })
                            .setPositiveButton("Done", (dialog, which) -> finish())
                            .setCancelable(false)
                            .show();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not save resume to profile: " + e.getMessage());
                });
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnGenerateResume.setEnabled(!loading);
    }

    @NonNull
    private String textOf(@Nullable com.google.android.material.textfield.TextInputEditText editText) {
        return editText != null && editText.getText() != null
                ? editText.getText().toString().trim()
                : "";
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (renderExecutor != null) {
            renderExecutor.shutdown();
        }
    }
}
