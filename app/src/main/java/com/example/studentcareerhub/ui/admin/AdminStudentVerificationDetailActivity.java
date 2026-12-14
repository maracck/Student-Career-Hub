package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminStudentVerificationDetailBinding;
import com.example.studentcareerhub.databinding.DialogRejectVerificationBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin detail screen to verify a student's school ID and cross-check their registered birth date
 * before approving or rejecting with a written reason.
 */
public class AdminStudentVerificationDetailActivity extends AppCompatActivity {

    public static final String EXTRA_STUDENT_ID = "extra_student_id";

    private ActivityAdminStudentVerificationDetailBinding binding;
    private FirestoreHelper firestoreHelper;
    private String studentUid;
    @Nullable private Student currentStudent;
    @Nullable private User currentUser;
    private final List<String> resolvedDocRefs = new ArrayList<>();

    public static void start(@NonNull Context context, @NonNull String studentUid) {
        Intent intent = new Intent(context, AdminStudentVerificationDetailActivity.class);
        intent.putExtra(EXTRA_STUDENT_ID, studentUid);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminStudentVerificationDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Student ID Verification");

        firestoreHelper = FirestoreHelper.getInstance();
        studentUid = getIntent().getStringExtra(EXTRA_STUDENT_ID);
        if (TextUtils.isEmpty(studentUid)) {
            finish();
            return;
        }

        binding.cbConfirmBirthDate.setOnCheckedChangeListener((buttonView, isChecked) ->
                updateApproveButtonState());

        binding.btnApprove.setOnClickListener(v -> confirmApprove());
        binding.btnReject.setOnClickListener(v -> showRejectDialog());
        binding.btnToggleSuspend.setOnClickListener(v -> toggleAccountSuspension());

        loadDetails();
    }

    private void loadDetails() {
        binding.progressBar.setVisibility(View.VISIBLE);
        Task<DocumentSnapshot> userTask = firestoreHelper.userDoc(studentUid).get();
        Task<DocumentSnapshot> studentTask = firestoreHelper.studentDoc(studentUid).get();
        Task<QuerySnapshot> filesTask = firestoreHelper.verificationFilesCol(studentUid).get();

        Tasks.whenAllComplete(userTask, studentTask, filesTask)
                .addOnSuccessListener(results -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);

                    if (userTask.isSuccessful() && userTask.getResult() != null
                            && userTask.getResult().exists()) {
                        currentUser = FirestoreHelper.safeToObject(userTask.getResult(), User.class);
                        if (currentUser != null) currentUser.uid = userTask.getResult().getId();
                    }
                    if (studentTask.isSuccessful() && studentTask.getResult() != null
                            && studentTask.getResult().exists()) {
                        currentStudent = FirestoreHelper.safeToObject(studentTask.getResult(), Student.class);
                        if (currentStudent != null) currentStudent.uid = studentTask.getResult().getId();
                    }

                    if (currentStudent == null) {
                        SnackbarHelper.showLong(binding.getRoot(), "Student profile not found.");
                        return;
                    }

                    bindStudentAndUser(currentStudent, currentUser);
                    bindUploadedDocuments(currentStudent,
                            filesTask.isSuccessful() ? filesTask.getResult() : null);
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to load student verification: " + exception.getMessage());
                });
    }

    private void bindStudentAndUser(@NonNull Student student, @Nullable User user) {
        String name = (user != null && !TextUtils.isEmpty(user.name))
                ? user.name.trim()
                : "Student (" + student.uid + ")";
        binding.tvStudentName.setText(name);
        binding.tvStudentEmail.setText(user != null && !TextUtils.isEmpty(user.email)
                ? user.email : student.uid);

        boolean suspended = user != null
                && AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState);
        binding.tvAccountState.setText(suspended
                ? "Account State: SUSPENDED (" + (!TextUtils.isEmpty(user.suspendedReason) ? user.suspendedReason : "No reason") + ")"
                : "Account State: ACTIVE");
        binding.tvAccountState.setTextColor(ContextCompat.getColor(
                this, suspended ? R.color.error : R.color.secondary_dark));

        binding.btnToggleSuspend.setVisibility(user != null ? View.VISIBLE : View.GONE);
        if (suspended) {
            binding.btnToggleSuspend.setText("Restore Student Account");
            binding.btnToggleSuspend.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
        } else {
            binding.btnToggleSuspend.setText("Suspend Student Account");
            binding.btnToggleSuspend.setTextColor(ContextCompat.getColor(this, R.color.error));
        }

        String status = AdminStudentVerificationAdapter.resolveStudentStatus(student);
        binding.chipStatus.setText(status);

        if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)
                && !TextUtils.isEmpty(student.verificationRejectedReason)) {
            binding.tvRejectionReason.setVisibility(View.VISIBLE);
            binding.tvRejectionReason.setText("Rejection reason: " + student.verificationRejectedReason);
        } else {
            binding.tvRejectionReason.setVisibility(View.GONE);
        }

        if (student.birthDate != null) {
            int age = AdminJobComplianceHelper.calculateAgeYears(student.birthDate, new Date());
            binding.tvBirthDateProminent.setText(
                    "Registered Birth Date: " + DateUtil.formatDate(student.birthDate));
            String ageLabel;
            if (age < AppConstants.MINIMUM_WORKING_AGE) {
                ageLabel = "Calculated age: " + age + " yrs (UNDER minimum working age 15)";
            } else if (age < AppConstants.MINOR_AGE_THRESHOLD) {
                ageLabel = "Calculated age: " + age + " yrs (Minor: RA 9231 safeguards apply)";
            } else {
                ageLabel = "Calculated age: " + age + " yrs";
            }
            binding.tvAgeNote.setText(ageLabel);
        } else {
            binding.tvBirthDateProminent.setText("Registered Birth Date: Missing");
            binding.tvAgeNote.setText("Student has not registered a birth date.");
        }

        StringBuilder schoolInfo = new StringBuilder();
        schoolInfo.append("School: ").append(!TextUtils.isEmpty(student.school) ? student.school : "Not set");
        if (!TextUtils.isEmpty(student.course)) {
            schoolInfo.append("\nCourse: ").append(student.course);
        }
        if (!TextUtils.isEmpty(student.yearLevel)) {
            schoolInfo.append(" (").append(student.yearLevel).append(")");
        }
        binding.tvSchoolDetails.setText(schoolInfo.toString());
        binding.tvMobileNumber.setText("Mobile: "
                + (!TextUtils.isEmpty(student.mobileNumber) ? student.mobileNumber : "Not provided"));

        boolean canReview = AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)
                || AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status);
        binding.cardBirthDateConfirm.setVisibility(canReview ? View.VISIBLE : View.GONE);
        binding.layoutDecisionBar.setVisibility(canReview ? View.VISIBLE : View.GONE);
        updateApproveButtonState();
    }

    private void bindUploadedDocuments(
            @NonNull Student student,
            @Nullable QuerySnapshot filesSnapshot) {
        binding.layoutDocumentsContainer.removeAllViews();
        resolvedDocRefs.clear();

        if (!TextUtils.isEmpty(student.schoolIdRef)) {
            resolvedDocRefs.add(student.schoolIdRef);
            addDocumentRow("Primary School ID", student.schoolIdRef);
        }

        if (filesSnapshot != null) {
            for (DocumentSnapshot doc : filesSnapshot.getDocuments()) {
                VerificationFileDoc fileDoc = doc.toObject(VerificationFileDoc.class);
                if (fileDoc == null || fileDoc.isChunk) continue;
                String fileId = !TextUtils.isEmpty(fileDoc.fileId) ? fileDoc.fileId : doc.getId();
                String ref = DocumentUploadHelper.buildFileReference(
                        studentUid, fileId, DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
                if (!resolvedDocRefs.contains(ref)) {
                    resolvedDocRefs.add(ref);
                    String label = !TextUtils.isEmpty(fileDoc.fileName)
                            ? fileDoc.fileName : "School ID Document";
                    addDocumentRow(label, ref);
                }
            }
        }

        binding.tvNoDocuments.setVisibility(resolvedDocRefs.isEmpty() ? View.VISIBLE : View.GONE);
        updateApproveButtonState();
    }

    private void addDocumentRow(@NonNull String title, @NonNull String fileRef) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 8, 0, 8);

        TextView tvTitle = new TextView(this);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setText(title);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvTitle.setTextSize(14f);

        MaterialButton btnView = new MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnView.setText("View ID");
        btnView.setOnClickListener(v -> DocumentViewerActivity.open(this, fileRef, title));

        row.addView(tvTitle);
        row.addView(btnView);
        binding.layoutDocumentsContainer.addView(row);
    }

    private void updateApproveButtonState() {
        boolean hasBirthDate = currentStudent != null && currentStudent.birthDate != null;
        boolean hasDoc = !resolvedDocRefs.isEmpty();
        binding.btnApprove.setEnabled(
                binding.cbConfirmBirthDate.isChecked() && hasBirthDate && hasDoc);
    }

    private void confirmApprove() {
        if (currentStudent == null) return;
        if (!binding.cbConfirmBirthDate.isChecked()) {
            SnackbarHelper.show(binding.getRoot(),
                    "Please confirm that the registered birth date matches the school ID.");
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Approve Student Verification?")
                .setMessage("This unlocks job applications and locks the student's birth date ("
                        + DateUtil.formatDate(currentStudent.birthDate) + ").")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.admin_approve, (d, w) -> submitDecision(true, null))
                .show();
    }

    private void showRejectDialog() {
        DialogRejectVerificationBinding dialogBinding =
                DialogRejectVerificationBinding.inflate(getLayoutInflater());

        // Relabel chips for student school ID checks
        int chipCount = dialogBinding.chipGroupReasons.getChildCount();
        String[] studentReasons = new String[]{
                "School ID photo is blurry or unreadable",
                "Birth date does not match school ID",
                "Name does not match school ID",
                "Expired or invalid school ID"
        };
        for (int i = 0; i < chipCount && i < studentReasons.length; i++) {
            View child = dialogBinding.chipGroupReasons.getChildAt(i);
            if (child instanceof Chip) {
                ((Chip) child).setText(studentReasons[i]);
            }
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Reject Student Verification")
                .setView(dialogBinding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.admin_reject, null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String selectedChipText = "";
            int checkedId = dialogBinding.chipGroupReasons.getCheckedChipId();
            if (checkedId != View.NO_ID) {
                Chip chip = dialogBinding.chipGroupReasons.findViewById(checkedId);
                if (chip != null && chip.getText() != null) {
                    selectedChipText = chip.getText().toString().trim();
                }
            }
            String note = dialogBinding.etNote.getText() != null
                    ? dialogBinding.etNote.getText().toString().trim() : "";

            String finalReason;
            if (!selectedChipText.isEmpty() && !note.isEmpty()) {
                finalReason = selectedChipText + " - " + note;
            } else if (!selectedChipText.isEmpty()) {
                finalReason = selectedChipText;
            } else {
                finalReason = note;
            }

            if (finalReason.isEmpty()) {
                dialogBinding.tilNote.setError("Select a reason or enter a note");
                return;
            }
            dialogBinding.tilNote.setError(null);
            dialog.dismiss();
            submitDecision(false, finalReason);
        }));

        dialog.show();
    }

    private void submitDecision(boolean approved, @Nullable String rejectionReason) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) return;

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnApprove.setEnabled(false);
        binding.btnReject.setEnabled(false);

        WriteBatch batch = firestoreHelper.getDb().batch();
        String targetStatus = approved
                ? AppConstants.STUDENT_VERIFICATION_APPROVED
                : AppConstants.STUDENT_VERIFICATION_REJECTED;

        Map<String, Object> studentUpdates = new HashMap<>();
        studentUpdates.put("isVerified", approved);
        studentUpdates.put("verificationStatus", targetStatus);
        studentUpdates.put("verificationRejectedReason", approved ? "" : rejectionReason);
        batch.update(firestoreHelper.studentDoc(studentUid), studentUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("verificationStatus", targetStatus);
        NotificationHelper.addToBatch(
                batch,
                studentUid,
                NotificationHelper.TYPE_STATUS_CHANGE,
                approved ? "School ID Verified" : "School ID Verification Rejected",
                approved
                        ? "Your school ID was approved! You can now apply for jobs."
                        : "Your school ID verification was rejected: " + rejectionReason,
                notifData);

        String auditAction = approved
                ? AppConstants.AUDIT_VERIFICATION_APPROVED
                : AppConstants.AUDIT_VERIFICATION_REJECTED;
        String auditDetails = approved
                ? "Approved student school ID and confirmed birth date"
                : "Rejected student school ID: " + rejectionReason;
        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                auditAction,
                "STUDENT_VERIFICATION",
                studentUid,
                auditDetails);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(),
                            approved ? "Student verified and logged." : "Student verification rejected.");
                    loadDetails();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnReject.setEnabled(true);
                    updateApproveButtonState();
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Decision failed: " + exception.getMessage());
                });
    }

    private void toggleAccountSuspension() {
        if (currentUser == null) return;
        boolean suspended = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(currentUser.accountState);
        if (suspended) {
            AdminAccountActionHelper.showRestoreDialog(this, currentUser, this::loadDetails);
        } else {
            AdminAccountActionHelper.showSuspendDialog(this, currentUser, null, this::loadDetails);
        }
    }
}
