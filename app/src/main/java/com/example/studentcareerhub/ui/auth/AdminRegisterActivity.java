package com.example.studentcareerhub.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityAdminRegisterBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.MfaSessionManager;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Separate registration screen for Admin accounts, gated by a Firestore invite code
 * under {@code /adminInvites/{code}}.
 */
public class AdminRegisterActivity extends AppCompatActivity {

    private ActivityAdminRegisterBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore mFirestore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), getString(R.string.admin_register_title));
        applyKeyboardInsets();

        mAuth = FirebaseAuth.getInstance();
        mFirestore = FirebaseFirestore.getInstance();

        binding.btnCreateAdmin.setOnClickListener(v -> attemptAdminRegister());
    }

    private void applyKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.scrollView, (v, windowInsets) -> {
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            int extraBottom = Math.max(0, ime.bottom - bars.bottom);
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), extraBottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(binding.scrollView);
    }

    private void attemptAdminRegister() {
        String name = getTrimmedText(binding.etAdminName);
        String email = getTrimmedText(binding.etAdminEmail);
        String password = getTrimmedText(binding.etAdminPassword);
        String confirmPassword = getTrimmedText(binding.etAdminConfirmPassword);
        String inviteCode = getTrimmedText(binding.etInviteCode);

        clearErrors();

        if (TextUtils.isEmpty(name)) {
            binding.tilAdminName.setError("Full name is required");
            return;
        }
        if (TextUtils.isEmpty(email)) {
            binding.tilAdminEmail.setError("Email is required");
            return;
        }
        if (TextUtils.isEmpty(password) || password.length() < 6) {
            binding.tilAdminPassword.setError("Password must be at least 6 characters");
            return;
        }
        if (!password.equals(confirmPassword)) {
            binding.tilAdminConfirmPassword.setError("Passwords do not match");
            return;
        }
        if (TextUtils.isEmpty(inviteCode)) {
            binding.tilInviteCode.setError("Admin invite code is required");
            return;
        }

        setLoading(true);
        verifyInviteCodeAndRegister(name, email, password, inviteCode);
    }

    private void verifyInviteCodeAndRegister(
            String name, String email, String password, String inviteCode) {
        mFirestore.collection(AppConstants.COL_ADMIN_INVITES)
                .document(inviteCode)
                .get()
                .addOnSuccessListener(inviteDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    boolean isActive = inviteDoc.exists()
                            && Boolean.TRUE.equals(inviteDoc.getBoolean("active"));
                    if (!isActive) {
                        setLoading(false);
                        binding.tilInviteCode.setError("Invalid or inactive invite code");
                        return;
                    }
                    boolean reusable = Boolean.TRUE.equals(inviteDoc.getBoolean("reusable"));
                    createAuthAccount(name, email, password, inviteCode, reusable);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Could not verify invite code: " + e.getMessage());
                });
    }

    private void createAuthAccount(
            String name, String email, String password, String inviteCode, boolean reusable) {
        mAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (authResult.getUser() == null) {
                        setLoading(false);
                        SnackbarHelper.show(binding.getRoot(), "Failed to create account.");
                        return;
                    }
                    FirebaseUser adminUser = authResult.getUser();
                    MfaSessionManager.clearSession(this);
                    adminUser.sendEmailVerification();
                    String uid = adminUser.getUid();
                    saveAdminUserDocument(uid, name, email, inviteCode, reusable);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(), "Registration failed: " + e.getMessage());
                });
    }

    private void saveAdminUserDocument(
            String uid, String name, String email, String inviteCode, boolean reusable) {
        Map<String, Object> userDoc = new HashMap<>();
        userDoc.put("uid", uid);
        userDoc.put("name", name);
        userDoc.put("email", email);
        userDoc.put("role", AppConstants.ROLE_ADMIN);
        userDoc.put("inviteCode", inviteCode);
        userDoc.put("photoUrl", "");
        userDoc.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        userDoc.put("mfaEnabled", false);
        userDoc.put("deletionRequested", false);
        userDoc.put("consentAcceptedAt", new Date());
        userDoc.put("createdAt", new Date());

        mFirestore.collection(AppConstants.COL_USERS)
                .document(uid)
                .set(userDoc)
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    AuditLogger.log(
                            uid,
                            AppConstants.ROLE_ADMIN,
                            AppConstants.AUDIT_SIGN_UP,
                            "USER",
                            uid,
                            "Admin account registered");
                    if (!reusable) {
                        consumeInviteCode(inviteCode, uid);
                    }
                    onAdminRegistered();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(), "Failed to save admin profile: " + e.getMessage());
                });
    }

    private void consumeInviteCode(String inviteCode, String uid) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("active", false);
        updates.put("usedBy", uid);
        updates.put("usedAt", new Date());
        mFirestore.collection(AppConstants.COL_ADMIN_INVITES)
                .document(inviteCode)
                .update(updates);
    }

    private void onAdminRegistered() {
        NotificationHelper.syncFcmToken();
        setLoading(false);
        AccountGateHelper.routeAuthenticatedUser(
                this,
                mAuth.getCurrentUser(),
                false,
                false,
                null);
    }

    private void clearErrors() {
        binding.tilAdminName.setError(null);
        binding.tilAdminEmail.setError(null);
        binding.tilAdminPassword.setError(null);
        binding.tilAdminConfirmPassword.setError(null);
        binding.tilInviteCode.setError(null);
    }

    private String getTrimmedText(com.google.android.material.textfield.TextInputEditText field) {
        return field.getText() != null ? field.getText().toString().trim() : "";
    }

    private void setLoading(boolean loading) {
        binding.btnCreateAdmin.setEnabled(!loading);
        binding.btnCreateAdmin.setText(loading
                ? getString(R.string.creating_account)
                : getString(R.string.admin_register_button));
    }
}
