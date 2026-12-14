package com.example.studentcareerhub.ui.auth;

import android.app.DatePickerDialog;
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
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityMyDataBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "My Data & Privacy" screen: allows users to inspect and update their profile details
 * (keeping a verified student's {@code birthDate} locked for non-admins), review their
 * consent record, view/delete their own uploaded documents, and submit an account deletion
 * request logged via {@link AuditLogger}.
 */
public class MyDataActivity extends AppCompatActivity {

    private ActivityMyDataBinding binding;
    private FirestoreHelper firestoreHelper;
    private String currentUid;
    private String userRole = AppConstants.ROLE_STUDENT;
    private User currentUserAccount;
    private Student currentStudent;
    private Employer currentEmployer;
    private Date editableBirthDate;
    private boolean isStudentBirthDateLocked = true;
    private boolean isRoleProfileLoaded = false;
    private boolean birthDateModifiedByUser = false;
    private Date accountConsentTimestamp;

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, MyDataActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMyDataBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                getString(R.string.my_data_title));

        firestoreHelper = FirestoreHelper.getInstance();
        currentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUid)) {
            AuthHelper.signOut(this);
            finish();
            return;
        }

        binding.btnVerifyEmailAction.setOnClickListener(view ->
                EmailVerificationActivity.start(this, userRole, true));
        binding.btnManageMfaAction.setOnClickListener(view ->
                MfaEnrollmentActivity.start(this, userRole, false, false));
        binding.etBirthDate.setOnClickListener(view -> showBirthDatePickerIfEditable());
        binding.btnSaveProfileData.setOnClickListener(view -> saveProfileChanges());
        binding.btnRequestDeletion.setOnClickListener(view -> confirmDeletionRequest());

        loadAllMyData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUserAccount != null) {
            bindAccountSecuritySummary();
        }
        if (!EmailVerificationHelper.isEmailVerified()) {
            EmailVerificationHelper.reloadAndRefreshToken(
                    this,
                    userRole,
                    new EmailVerificationHelper.VerificationCallback() {
                        @Override
                        public void onVerified() {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            if (currentUserAccount != null) {
                                bindAccountSecuritySummary();
                            }
                        }

                        @Override
                        public void onNotVerified() {}

                        @Override
                        public void onError(@NonNull Exception exception) {}
                    });
        }
    }

    private void loadAllMyData() {
        setLoading(true);
        firestoreHelper.userDoc(currentUid).get()
                .addOnSuccessListener(userSnapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    currentUserAccount = userSnapshot.toObject(User.class);
                    if (currentUserAccount == null) {
                        currentUserAccount = new User();
                    }
                    userRole = !TextUtils.isEmpty(currentUserAccount.role)
                            ? currentUserAccount.role
                            : AppConstants.ROLE_STUDENT;
                    accountConsentTimestamp = userSnapshot.getDate("consentAcceptedAt");
                    if (accountConsentTimestamp == null) {
                        accountConsentTimestamp = currentUserAccount.createdAt;
                    }

                    binding.etFullName.setText(currentUserAccount.name != null ? currentUserAccount.name : "");
                    bindAccountSecuritySummary();
                    bindDeletionSection();
                    loadRoleProfile();
                    loadConsentRecord();
                    loadMyUploadedDocuments();
                })
                .addOnFailureListener(exception -> {
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Failed to load your account data: " + exception.getMessage());
                });
    }

    private void bindAccountSecuritySummary() {
        FirebaseUser authUser = FirebaseAuth.getInstance().getCurrentUser();
        String email = authUser != null && !TextUtils.isEmpty(authUser.getEmail())
                ? authUser.getEmail()
                : (currentUserAccount != null && currentUserAccount.email != null ? currentUserAccount.email : "");
        boolean emailVerified = EmailVerificationHelper.isEmailVerified();
        boolean mfaEnabled = currentUserAccount != null && currentUserAccount.mfaEnabled;

        binding.tvAccountSummary.setText(
                "Email: " + email
                        + "\nRole: " + userRole
                        + "\nEmail Verification: " + (emailVerified ? "Verified" : "Not verified")
                        + "\nTwo-Factor Auth (2FA): " + (mfaEnabled ? "Enabled" : "Not enabled"));
        binding.btnVerifyEmailAction.setVisibility(emailVerified ? View.GONE : View.VISIBLE);
    }

    private void loadRoleProfile() {
        if (AppConstants.ROLE_STUDENT.equals(userRole)) {
            binding.layoutStudentFields.setVisibility(View.VISIBLE);
            binding.layoutEmployerFields.setVisibility(View.GONE);
            firestoreHelper.studentDoc(currentUid).get()
                    .addOnSuccessListener(snapshot -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        currentStudent = snapshot.toObject(Student.class);
                        if (currentStudent == null) {
                            currentStudent = new Student();
                        }
                        isRoleProfileLoaded = true;
                        birthDateModifiedByUser = false;
                        editableBirthDate = currentStudent.birthDate;
                        isStudentBirthDateLocked = currentStudent.isVerified
                                || AppConstants.STUDENT_VERIFICATION_APPROVED.equals(currentStudent.verificationStatus);
                        binding.etBirthDate.setText(editableBirthDate != null
                                ? DateUtil.formatDate(editableBirthDate) : "");
                        if (isStudentBirthDateLocked) {
                            binding.etBirthDate.setEnabled(false);
                            binding.tilBirthDate.setEnabled(false);
                            binding.tilBirthDate.setHelperText(
                                    "Locked after school ID verification. Only an admin can modify your birth date.");
                        } else {
                            binding.etBirthDate.setEnabled(true);
                            binding.tilBirthDate.setEnabled(true);
                            binding.tilBirthDate.setHelperText(
                                    "Editable until your school ID is verified.");
                        }
                        binding.etStudentMobile.setText(nonNull(currentStudent.mobileNumber));
                        binding.etStudentSchool.setText(nonNull(currentStudent.school));
                        binding.etStudentCourse.setText(nonNull(currentStudent.course));
                        binding.etStudentYearLevel.setText(nonNull(currentStudent.yearLevel));
                    });
        } else if (AppConstants.ROLE_EMPLOYER.equals(userRole)) {
            binding.layoutStudentFields.setVisibility(View.GONE);
            binding.layoutEmployerFields.setVisibility(View.VISIBLE);
            firestoreHelper.employerDoc(currentUid).get()
                    .addOnSuccessListener(snapshot -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        currentEmployer = snapshot.toObject(Employer.class);
                        if (currentEmployer == null) {
                            currentEmployer = new Employer();
                        }
                        isRoleProfileLoaded = true;
                        binding.etCompanyName.setText(currentEmployer.getEffectiveCompanyName());
                        binding.etEmployerPhone.setText(nonNull(currentEmployer.contactNumber));
                        binding.etEmployerAddress.setText(currentEmployer.getDisplayAddress());
                        binding.etEmployerDescription.setText(nonNull(currentEmployer.description));
                    });
        } else {
            isRoleProfileLoaded = true;
            binding.layoutStudentFields.setVisibility(View.GONE);
            binding.layoutEmployerFields.setVisibility(View.GONE);
        }
    }

    private void showBirthDatePickerIfEditable() {
        if (isStudentBirthDateLocked) {
            SnackbarHelper.show(
                    binding.getRoot(),
                    "Birth date is locked once your student account is verified.");
            return;
        }
        Calendar calendar = Calendar.getInstance();
        if (editableBirthDate != null) {
            calendar.setTime(editableBirthDate);
        } else {
            calendar.add(Calendar.YEAR, -18);
        }
        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (picker, year, month, dayOfMonth) -> {
                    Calendar picked = Calendar.getInstance();
                    picked.set(year, month, dayOfMonth, 0, 0, 0);
                    picked.set(Calendar.MILLISECOND, 0);
                    editableBirthDate = picked.getTime();
                    birthDateModifiedByUser = true;
                    binding.etBirthDate.setText(DateUtil.formatDate(editableBirthDate));
                    binding.tilBirthDate.setError(null);
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void saveProfileChanges() {
        String fullName = textOf(binding.etFullName);
        if (TextUtils.isEmpty(fullName)) {
            binding.tilFullName.setError("Full name is required");
            return;
        }
        binding.tilFullName.setError(null);

        if ((AppConstants.ROLE_STUDENT.equals(userRole) || AppConstants.ROLE_EMPLOYER.equals(userRole))
                && !isRoleProfileLoaded) {
            SnackbarHelper.show(binding.getRoot(), "Still loading your profile details. Please try again.");
            return;
        }

        if (AppConstants.ROLE_STUDENT.equals(userRole) && !isStudentBirthDateLocked) {
            if (!AccountGateHelper.isValidStudentBirthDate(editableBirthDate, new Date())) {
                binding.tilBirthDate.setError("Please select a valid birth date");
                return;
            }
            binding.tilBirthDate.setError(null);
        }

        setLoading(true);
        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("name", fullName);

        Task<Void> userSaveTask = firestoreHelper.userDoc(currentUid).set(userUpdates, SetOptions.merge());
        Task<Void> roleSaveTask;

        if (AppConstants.ROLE_STUDENT.equals(userRole)) {
            boolean shouldIncludeBirthDate = birthDateModifiedByUser
                    || (currentStudent != null && currentStudent.birthDate == null);
            Map<String, Object> studentUpdates = buildStudentProfileUpdates(
                    textOf(binding.etStudentMobile),
                    textOf(binding.etStudentSchool),
                    textOf(binding.etStudentCourse),
                    textOf(binding.etStudentYearLevel),
                    editableBirthDate,
                    isStudentBirthDateLocked,
                    shouldIncludeBirthDate);
            roleSaveTask = firestoreHelper.studentDoc(currentUid).set(studentUpdates, SetOptions.merge());
        } else if (AppConstants.ROLE_EMPLOYER.equals(userRole)) {
            String companyName = textOf(binding.etCompanyName);
            Map<String, Object> employerUpdates = new HashMap<>();
            employerUpdates.put("companyName", companyName);
            employerUpdates.put("businessName", companyName);
            employerUpdates.put("contactNumber", textOf(binding.etEmployerPhone));
            employerUpdates.put("address", textOf(binding.etEmployerAddress));
            employerUpdates.put("description", textOf(binding.etEmployerDescription));
            roleSaveTask = firestoreHelper.employerDoc(currentUid).set(employerUpdates, SetOptions.merge());
        } else {
            roleSaveTask = Tasks.forResult(null);
        }

        Tasks.whenAllComplete(userSaveTask, roleSaveTask)
                .addOnSuccessListener(results -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    for (Task<?> task : results) {
                        if (!task.isSuccessful()) {
                            Exception error = task.getException();
                            SnackbarHelper.showLong(
                                    binding.getRoot(),
                                    "Failed to save profile: "
                                            + (error != null ? error.getMessage() : "Unknown error"));
                            return;
                        }
                    }
                    SnackbarHelper.show(binding.getRoot(), "Profile details updated.");
                })
                .addOnFailureListener(exception -> {
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to save profile: " + exception.getMessage());
                });
    }

    private void loadConsentRecord() {
        StringBuilder consentText = new StringBuilder();
        if (accountConsentTimestamp != null) {
            consentText.append("Account Privacy & Terms accepted on: ")
                    .append(DateUtil.formatDate(accountConsentTimestamp));
        } else {
            consentText.append("Account Privacy & Terms: Accepted at account setup.");
        }
        consentText.append("\nChat & safety retention: In-app messages are retained for safety investigations and cannot be edited or deleted.");

        if (!AppConstants.ROLE_STUDENT.equals(userRole)) {
            binding.tvConsentRecord.setText(consentText.toString());
            return;
        }

        binding.tvConsentRecord.setText(consentText.toString());
        firestoreHelper.applicationsCol()
                .whereEqualTo("studentId", currentUid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    int consentedApplications = 0;
                    Date latestConsent = null;
                    for (DocumentSnapshot snapshot : querySnapshot.getDocuments()) {
                        Application application = snapshot.toObject(Application.class);
                        if (application != null && application.consentAcceptedAt != null) {
                            consentedApplications++;
                            if (latestConsent == null || application.consentAcceptedAt.after(latestConsent)) {
                                latestConsent = application.consentAcceptedAt;
                            }
                        }
                    }
                    if (consentedApplications > 0) {
                        consentText.append("\nApplication privacy consents recorded: ")
                                .append(consentedApplications)
                                .append(" (latest ")
                                .append(DateUtil.formatDate(latestConsent))
                                .append(")");
                    } else {
                        consentText.append("\nApplication privacy consents recorded: 0");
                    }
                    binding.tvConsentRecord.setText(consentText.toString());
                });
    }

    private void loadMyUploadedDocuments() {
        Task<QuerySnapshot> privateTask = firestoreHelper.verificationFilesCol(currentUid).get();
        Task<QuerySnapshot> sharedTask = firestoreHelper.sharedUploadsCol()
                .whereEqualTo("ownerUid", currentUid)
                .get();

        Tasks.whenAllComplete(privateTask, sharedTask)
                .addOnSuccessListener(results -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    binding.layoutMyDocuments.removeAllViews();

                    if (privateTask.isSuccessful() && privateTask.getResult() != null) {
                        for (DocumentSnapshot snapshot : privateTask.getResult().getDocuments()) {
                            VerificationFileDoc fileDoc = snapshot.toObject(VerificationFileDoc.class);
                            if (fileDoc != null && !fileDoc.isChunk) {
                                String fileId = !TextUtils.isEmpty(fileDoc.fileId) ? fileDoc.fileId : snapshot.getId();
                                String fileReference = DocumentUploadHelper.buildFileReference(
                                        currentUid,
                                        fileId,
                                        DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
                                addUploadedFileRow(fileDoc, fileReference, "Private Verification");
                            }
                        }
                    }

                    if (sharedTask.isSuccessful() && sharedTask.getResult() != null) {
                        for (DocumentSnapshot snapshot : sharedTask.getResult().getDocuments()) {
                            VerificationFileDoc fileDoc = snapshot.toObject(VerificationFileDoc.class);
                            if (fileDoc != null && !fileDoc.isChunk) {
                                String fileId = !TextUtils.isEmpty(fileDoc.fileId) ? fileDoc.fileId : snapshot.getId();
                                String fileReference = DocumentUploadHelper.buildFileReference(
                                        currentUid,
                                        fileId,
                                        DocumentUploadHelper.Visibility.APPLICATION_SHARED);
                                addUploadedFileRow(fileDoc, fileReference, "Shared Application Upload");
                            }
                        }
                    }

                    binding.tvNoDocuments.setVisibility(
                            binding.layoutMyDocuments.getChildCount() == 0 ? View.VISIBLE : View.GONE);
                });
    }

    private void addUploadedFileRow(
            @NonNull VerificationFileDoc fileDoc,
            @NonNull String fileReference,
            @NonNull String scopeLabel) {
        String displayName = !TextUtils.isEmpty(fileDoc.fileName) ? fileDoc.fileName : "Document";
        String dateLabel = fileDoc.uploadedAt != null ? DateUtil.formatDate(fileDoc.uploadedAt) : "Uploaded";

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 8, 0, 8);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(this);
        titleView.setText(displayName);
        titleView.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        titleView.setTextSize(14f);

        TextView metaView = new TextView(this);
        metaView.setText(scopeLabel + " • " + dateLabel);
        metaView.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        metaView.setTextSize(12f);

        infoCol.addView(titleView);
        infoCol.addView(metaView);
        row.addView(infoCol);

        MaterialButton viewButton = new MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        viewButton.setText("View");
        viewButton.setOnClickListener(view ->
                DocumentViewerActivity.open(this, fileReference, displayName));
        row.addView(viewButton);

        MaterialButton deleteButton = new MaterialButton(
                this, null, com.google.android.material.R.attr.borderlessButtonStyle);
        deleteButton.setText("Delete");
        deleteButton.setTextColor(ContextCompat.getColor(this, R.color.error));
        deleteButton.setOnClickListener(view -> confirmDeleteUploadedFile(fileReference, displayName));
        row.addView(deleteButton);

        binding.layoutMyDocuments.addView(row);
    }

    private void confirmDeleteUploadedFile(@NonNull String fileReference, @NonNull String displayName) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete Uploaded Document?")
                .setMessage("Remove \"" + displayName + "\" from your account storage? This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    setLoading(true);
                    DocumentUploadHelper.deleteUploadedFile(fileReference, new DocumentUploadHelper.DeleteCallback() {
                        @Override
                        public void onSuccess() {
                            clearProfileFileReferenceIfMatched(fileReference);
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            setLoading(false);
                            SnackbarHelper.show(binding.getRoot(), "Document deleted.");
                            loadMyUploadedDocuments();
                        }

                        @Override
                        public void onError(Exception exception) {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            setLoading(false);
                            SnackbarHelper.showLong(
                                    binding.getRoot(),
                                    "Could not delete document: " + exception.getMessage());
                        }
                    });
                })
                .show();
    }

    private void clearProfileFileReferenceIfMatched(@NonNull String deletedReference) {
        if (AppConstants.ROLE_STUDENT.equals(userRole) && currentStudent != null) {
            Map<String, Object> updates = new HashMap<>();
            if (deletedReference.equals(currentStudent.schoolIdRef)) {
                updates.put("schoolIdRef", "");
                currentStudent.schoolIdRef = "";
            }
            if (deletedReference.equals(currentStudent.resumeUrl)) {
                updates.put("resumeUrl", "");
                currentStudent.resumeUrl = "";
            }
            if (!updates.isEmpty()) {
                firestoreHelper.studentDoc(currentUid).set(updates, SetOptions.merge());
            }
        } else if (AppConstants.ROLE_EMPLOYER.equals(userRole) && currentEmployer != null) {
            Map<String, Object> updates = new HashMap<>();
            if (deletedReference.equals(currentEmployer.evidenceUrl)) {
                updates.put("evidenceUrl", "");
                currentEmployer.evidenceUrl = "";
            }
            if (currentEmployer.verificationDocRefs != null
                    && currentEmployer.verificationDocRefs.contains(deletedReference)) {
                List<String> updatedRefs = new ArrayList<>(currentEmployer.verificationDocRefs);
                updatedRefs.remove(deletedReference);
                currentEmployer.verificationDocRefs = updatedRefs;
                updates.put("verificationDocRefs", updatedRefs);
            }
            if (!updates.isEmpty()) {
                firestoreHelper.employerDoc(currentUid).set(updates, SetOptions.merge());
            }
        }
    }

    private void bindDeletionSection() {
        boolean alreadyRequested = currentUserAccount != null && currentUserAccount.deletionRequested;
        if (alreadyRequested) {
            String requestedDate = currentUserAccount.deletionRequestedAt != null
                    ? DateUtil.formatDate(currentUserAccount.deletionRequestedAt)
                    : "recently";
            binding.tvDeletionStatus.setText(
                    "Deletion Request Submitted on " + requestedDate
                            + ". An administrator will review and process your request.");
            binding.tilDeletionReason.setVisibility(View.GONE);
            binding.btnRequestDeletion.setEnabled(false);
            binding.btnRequestDeletion.setText("Deletion Request Pending");
        } else {
            binding.tilDeletionReason.setVisibility(View.VISIBLE);
            binding.btnRequestDeletion.setEnabled(true);
            binding.btnRequestDeletion.setText("Request Account Deletion");
        }
    }

    private void confirmDeletionRequest() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Request Account Deletion?")
                .setMessage("This logs an account deletion request for administrator handling. You can continue using the app until an admin processes the request.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Submit Request", (dialog, which) -> submitDeletionRequest())
                .show();
    }

    private void submitDeletionRequest() {
        String reason = textOf(binding.etDeletionReason);
        Date now = new Date();
        Map<String, Object> updates = new HashMap<>();
        updates.put("deletionRequested", true);
        updates.put("deletionRequestedAt", now);

        setLoading(true);
        firestoreHelper.userDoc(currentUid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    String auditDetails = TextUtils.isEmpty(reason)
                            ? "User requested account deletion"
                            : "User requested account deletion: " + reason;
                    AuditLogger.log(
                            currentUid,
                            userRole,
                            AppConstants.AUDIT_DATA_DELETION_REQUESTED,
                            "USER",
                            currentUid,
                            auditDetails);

                    if (currentUserAccount != null) {
                        currentUserAccount.deletionRequested = true;
                        currentUserAccount.deletionRequestedAt = now;
                    }
                    setLoading(false);
                    bindDeletionSection();
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Account deletion request submitted for admin review.");
                })
                .addOnFailureListener(exception -> {
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Could not submit deletion request: " + exception.getMessage());
                });
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSaveProfileData.setEnabled(!loading);
    }

    /**
     * Builds the allowed student profile update map without protected verification/role keys,
     * omitting {@code birthDate} whenever the student is verified or the date was not modified.
     */
    @NonNull
    public static Map<String, Object> buildStudentProfileUpdates(
            @NonNull String mobileNumber,
            @NonNull String school,
            @NonNull String course,
            @NonNull String yearLevel,
            @Nullable Date editableBirthDate,
            boolean isBirthDateLocked,
            boolean shouldIncludeBirthDate) {
        Map<String, Object> studentUpdates = new HashMap<>();
        studentUpdates.put("mobileNumber", mobileNumber);
        studentUpdates.put("school", school);
        studentUpdates.put("course", course);
        studentUpdates.put("yearLevel", yearLevel);
        if (!isBirthDateLocked && shouldIncludeBirthDate && editableBirthDate != null) {
            studentUpdates.put("birthDate", editableBirthDate);
        }
        return studentUpdates;
    }

    @NonNull
    private static String textOf(@NonNull com.google.android.material.textfield.TextInputEditText field) {
        return field.getText() != null ? field.getText().toString().trim() : "";
    }

    @NonNull
    private static String nonNull(@Nullable String value) {
        return value != null ? value : "";
    }
}
