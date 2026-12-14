package com.example.studentcareerhub.ui.auth;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.databinding.ActivityRegisterBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.MfaSessionManager;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class RegisterActivity extends AppCompatActivity {

    private ActivityRegisterBinding binding;
    private FirebaseAuth firebaseAuth;
    private FirebaseFirestore firestore;

    // Tracks the currently selected role ("STUDENT" or "EMPLOYER")
    private String selectedRole = AppConstants.ROLE_STUDENT;
    private Uri selectedPermitUri = null;
    private Date selectedBirthDate = null;
    private boolean isGoogleFirstTimeUser = false;

    private final ActivityResultLauncher<String[]> permitPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    selectedPermitUri = uri;
                    String fileName = getFileNameFromUri(uri);
                    binding.tvPermitFileName.setText(fileName);
                    binding.tvPermitFileName.setTextColor(getResources().getColor(R.color.primary));
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        firebaseAuth = FirebaseAuth.getInstance();
        firestore = FirebaseFirestore.getInstance();

        setupRoleCards();
        prefillIfGoogleUser();

        binding.etBirthDate.setOnClickListener(view -> showBirthDatePicker());
        binding.tilBirthDate.setOnClickListener(view -> showBirthDatePicker());

        binding.btnSelectPermit.setOnClickListener(view ->
                permitPickerLauncher.launch(new String[]{"image/*", "application/pdf"}));

        binding.btnRegister.setOnClickListener(view -> attemptRegister());
        binding.tvToLogin.setOnClickListener(view -> finish());
    }

    private void showBirthDatePicker() {
        Calendar calendar = Calendar.getInstance();
        if (selectedBirthDate != null) {
            calendar.setTime(selectedBirthDate);
        } else {
            calendar.add(Calendar.YEAR, -18);
        }

        DatePickerDialog datePickerDialog = new DatePickerDialog(
                this,
                (picker, year, month, dayOfMonth) -> {
                    Calendar picked = Calendar.getInstance();
                    picked.set(year, month, dayOfMonth, 0, 0, 0);
                    picked.set(Calendar.MILLISECOND, 0);
                    selectedBirthDate = picked.getTime();
                    binding.etBirthDate.setText(DateUtil.formatDate(selectedBirthDate));
                    binding.tilBirthDate.setError(null);
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        datePickerDialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        datePickerDialog.show();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Role Card Toggle
    // ─────────────────────────────────────────────────────────────────────────

    private void setupRoleCards() {
        highlightRole(AppConstants.ROLE_STUDENT);

        binding.cardStudent.setOnClickListener(view -> highlightRole(AppConstants.ROLE_STUDENT));
        binding.cardEmployer.setOnClickListener(view -> highlightRole(AppConstants.ROLE_EMPLOYER));
    }

    private void highlightRole(String role) {
        selectedRole = role;

        int primaryColor = getResources().getColor(R.color.primary);
        int borderColor = getResources().getColor(R.color.border);
        int primaryText = getResources().getColor(R.color.primary);
        int secondaryText = getResources().getColor(R.color.text_secondary);
        int primaryBg = getResources().getColor(R.color.primary_light);
        int surfaceBg = getResources().getColor(R.color.surface);

        if (AppConstants.ROLE_STUDENT.equals(role)) {
            binding.cardStudent.setStrokeColor(primaryColor);
            binding.cardStudent.setStrokeWidth(3);
            binding.cardStudent.setCardBackgroundColor(primaryBg);
            binding.tvStudentLabel.setTextColor(primaryText);
            binding.ivStudentIcon.setColorFilter(primaryText);

            binding.cardEmployer.setStrokeColor(borderColor);
            binding.cardEmployer.setStrokeWidth(1);
            binding.cardEmployer.setCardBackgroundColor(surfaceBg);
            binding.tvEmployerLabel.setTextColor(secondaryText);
            binding.ivEmployerIcon.setColorFilter(secondaryText);

            binding.tilBirthDate.setVisibility(View.VISIBLE);
            binding.cardBusinessPermit.setVisibility(View.GONE);
        } else {
            binding.cardEmployer.setStrokeColor(primaryColor);
            binding.cardEmployer.setStrokeWidth(3);
            binding.cardEmployer.setCardBackgroundColor(primaryBg);
            binding.tvEmployerLabel.setTextColor(primaryText);
            binding.ivEmployerIcon.setColorFilter(primaryText);

            binding.cardStudent.setStrokeColor(borderColor);
            binding.cardStudent.setStrokeWidth(1);
            binding.cardStudent.setCardBackgroundColor(surfaceBg);
            binding.tvStudentLabel.setTextColor(secondaryText);
            binding.ivStudentIcon.setColorFilter(secondaryText);

            binding.tilBirthDate.setVisibility(View.GONE);
            binding.cardBusinessPermit.setVisibility(View.VISIBLE);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Registration Logic
    // ─────────────────────────────────────────────────────────────────────────

    private void prefillIfGoogleUser() {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser != null) {
            isGoogleFirstTimeUser = true;
            if (currentUser.getDisplayName() != null) {
                binding.etRegisterName.setText(currentUser.getDisplayName());
            }
            if (currentUser.getEmail() != null) {
                binding.etRegisterEmail.setText(currentUser.getEmail());
                binding.etRegisterEmail.setEnabled(false);
            }
            binding.etRegisterPassword.setVisibility(View.GONE);
            binding.etRegisterConfirmPassword.setVisibility(View.GONE);
        }
    }

    private void attemptRegister() {
        String fullName = binding.etRegisterName.getText() != null
                ? binding.etRegisterName.getText().toString().trim() : "";
        String email = binding.etRegisterEmail.getText() != null
                ? binding.etRegisterEmail.getText().toString().trim() : "";
        String password = binding.etRegisterPassword.getText() != null
                ? binding.etRegisterPassword.getText().toString().trim() : "";
        String confirmPassword = binding.etRegisterConfirmPassword.getText() != null
                ? binding.etRegisterConfirmPassword.getText().toString().trim() : "";

        binding.tilName.setError(null);
        binding.tilBirthDate.setError(null);

        if (TextUtils.isEmpty(fullName)) {
            binding.tilName.setError("Full name is required");
            return;
        }

        if (TextUtils.isEmpty(email)) {
            Snackbar.make(binding.getRoot(), "Email is required", Snackbar.LENGTH_SHORT).show();
            return;
        }

        if (AppConstants.ROLE_STUDENT.equals(selectedRole)
                && !AccountGateHelper.isValidStudentBirthDate(selectedBirthDate, new Date())) {
            binding.tilBirthDate.setError("Birth date is required and must be a valid past date");
            return;
        }

        if (!binding.cbConsent.isChecked()) {
            SnackbarHelper.show(
                    binding.getRoot(),
                    "Please accept the Privacy Policy and Terms of Service to continue.");
            return;
        }

        if (isGoogleFirstTimeUser && firebaseAuth.getCurrentUser() != null) {
            setLoading(true);
            MfaSessionManager.clearSession(this);
            saveUserToFirestore(firebaseAuth.getCurrentUser(), fullName, email);
            return;
        }

        if (TextUtils.isEmpty(password) || password.length() < 6) {
            Snackbar.make(binding.getRoot(), "Password must be at least 6 characters", Snackbar.LENGTH_SHORT).show();
            return;
        }
        if (!password.equals(confirmPassword)) {
            Snackbar.make(binding.getRoot(), "Passwords do not match", Snackbar.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        MfaSessionManager.clearSession(this);

        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    if (isFinishing() || isDestroyed()) return;
                    FirebaseUser createdUser = authResult.getUser();
                    if (createdUser == null) {
                        setLoading(false);
                        SnackbarHelper.show(binding.getRoot(), "Account creation failed.");
                        return;
                    }
                    createdUser.sendEmailVerification();
                    saveUserToFirestore(createdUser, fullName, email);
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Snackbar.make(binding.getRoot(),
                            "Registration failed: " + exception.getMessage(),
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private void saveUserToFirestore(
            @NonNull FirebaseUser createdUser,
            @NonNull String fullName,
            @NonNull String email) {
        String uid = createdUser.getUid();
        Date now = new Date();

        Map<String, Object> userDoc = new HashMap<>();
        userDoc.put("uid", uid);
        userDoc.put("name", fullName);
        userDoc.put("email", email);
        userDoc.put("role", selectedRole);
        userDoc.put("photoUrl", "");
        userDoc.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        userDoc.put("isVerified", false);
        userDoc.put("mfaEnabled", false);
        userDoc.put("deletionRequested", false);
        userDoc.put("consentAcceptedAt", now);
        userDoc.put("createdAt", now);

        firestore.collection(AppConstants.COL_USERS).document(uid)
                .set(userDoc)
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    AuditLogger.log(
                            uid,
                            selectedRole,
                            AppConstants.AUDIT_SIGN_UP,
                            "USER",
                            uid,
                            "Account registered as " + selectedRole);
                    saveRoleDocument(createdUser, fullName);
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    Snackbar.make(binding.getRoot(),
                            "Failed to save profile: " + exception.getMessage(),
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private void saveRoleDocument(@NonNull FirebaseUser createdUser, @NonNull String fullName) {
        String uid = createdUser.getUid();
        Map<String, Object> roleDoc = new HashMap<>();

        if (AppConstants.ROLE_STUDENT.equals(selectedRole)) {
            roleDoc.put("birthDate", selectedBirthDate);
            roleDoc.put("mobileNumber", "");
            roleDoc.put("school", "");
            roleDoc.put("course", "");
            roleDoc.put("yearLevel", "");
            roleDoc.put("skills", new ArrayList<String>());
            roleDoc.put("scheduleAvailable", new ArrayList<String>());
            roleDoc.put("resumeUrl", "");
            roleDoc.put("schoolIdRef", "");
            roleDoc.put("isVerified", false);
            roleDoc.put("verificationStatus", AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED);

            firestore.collection(AppConstants.COL_STUDENTS).document(uid).set(roleDoc)
                    .addOnSuccessListener(unused -> {
                        if (isFinishing() || isDestroyed()) return;
                        onRegistrationSuccess(createdUser);
                    })
                    .addOnFailureListener(exception -> {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        Snackbar.make(binding.getRoot(),
                                "Profile setup failed: " + exception.getMessage(),
                                Snackbar.LENGTH_LONG).show();
                    });
        } else {
            roleDoc.put("businessName", fullName);
            roleDoc.put("companyName", fullName);
            roleDoc.put("logoUrl", "");
            roleDoc.put("address", "");
            roleDoc.put("description", "");
            roleDoc.put("isVerified", false);
            roleDoc.put("pendingVerification", false);
            roleDoc.put("verificationStatus", AppConstants.VERIFICATION_UNVERIFIED);
            roleDoc.put("contactNumber", "");
            roleDoc.put("evidenceUrl", "");
            roleDoc.put("verificationDocRefs", new ArrayList<String>());

            firestore.collection(AppConstants.COL_EMPLOYERS).document(uid).set(roleDoc)
                    .addOnSuccessListener(unused -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (selectedPermitUri != null) {
                            uploadBusinessPermit(createdUser);
                        } else {
                            onRegistrationSuccess(createdUser);
                        }
                    })
                    .addOnFailureListener(exception -> {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        Snackbar.make(binding.getRoot(),
                                "Profile setup failed: " + exception.getMessage(),
                                Snackbar.LENGTH_LONG).show();
                    });
        }
    }

    private void uploadBusinessPermit(@NonNull FirebaseUser createdUser) {
        String uid = createdUser.getUid();
        DocumentUploadHelper.uploadFile(
                this,
                selectedPermitUri,
                DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        Map<String, Object> updates = new HashMap<>();
                        updates.put("pendingVerification", true);
                        updates.put("verificationStatus", AppConstants.VERIFICATION_PENDING);
                        updates.put("verificationSubmittedAt", new Date());
                        updates.put("evidenceUrl", fileReference);
                        updates.put("verificationDocRefs", Collections.singletonList(fileReference));

                        firestore.collection(AppConstants.COL_EMPLOYERS).document(uid)
                                .update(updates)
                                .addOnSuccessListener(unused -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    AuditLogger.log(
                                            uid,
                                            AppConstants.ROLE_EMPLOYER,
                                            AppConstants.AUDIT_VERIFICATION_SUBMITTED,
                                            "EMPLOYER_VERIFICATION",
                                            uid,
                                            "Submitted business verification document at registration");
                                    onRegistrationSuccess(createdUser);
                                })
                                .addOnFailureListener(exception -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    SnackbarHelper.showLong(binding.getRoot(),
                                            "Permit uploaded, but profile update failed. You can submit again under Verification.");
                                    onRegistrationSuccess(createdUser);
                                });
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Permit upload skipped: " + exception.getMessage());
                        onRegistrationSuccess(createdUser);
                    }
                });
    }

    private String getFileNameFromUri(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) {
                        result = cursor.getString(nameIndex);
                    }
                }
            }
        }
        if (result == null) {
            result = uri.getLastPathSegment();
        }
        return result != null ? result : "Selected file";
    }

    private void onRegistrationSuccess(@NonNull FirebaseUser createdUser) {
        NotificationHelper.syncFcmToken();
        setLoading(false);
        Intent intent = new Intent(this, AccountCreatedActivity.class);
        intent.putExtra(AccountCreatedActivity.EXTRA_ROLE, selectedRole);
        intent.putExtra(AccountCreatedActivity.EXTRA_NEEDS_EMAIL_VERIFY, !createdUser.isEmailVerified());
        startActivity(intent);
        finish();
    }

    private void setLoading(boolean loading) {
        binding.btnRegister.setEnabled(!loading);
        binding.btnRegister.setText(loading ? "Creating account…" : "Sign Up");
    }
}
