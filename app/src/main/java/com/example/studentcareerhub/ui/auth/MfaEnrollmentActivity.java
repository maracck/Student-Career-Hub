package com.example.studentcareerhub.ui.auth;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityMfaEnrollmentBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.MfaSessionManager;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.example.studentcareerhub.util.TotpHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TOTP 2FA enrollment and management screen.
 * Required for {@link AppConstants#ROLE_ADMIN} and {@link AppConstants#ROLE_EMPLOYER};
 * optional for {@link AppConstants#ROLE_STUDENT}.
 * Secrets and hashed backup codes are stored strictly in {@code /users/{uid}/private/mfa}.
 */
public class MfaEnrollmentActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";
    public static final String EXTRA_REQUIRED = "extra_required";
    public static final String EXTRA_REENROLL = "extra_reenroll";

    private ActivityMfaEnrollmentBinding binding;
    private FirestoreHelper firestoreHelper;
    private FirebaseUser firebaseUser;
    private String role;
    private boolean required;
    private boolean isReenroll;

    private String pendingSecret;
    private String currentStoredSecret;
    private List<String> generatedPlainCodes = new ArrayList<>();

    public static void start(
            @NonNull Context context,
            @Nullable String role,
            boolean required,
            boolean isReenroll) {
        Intent intent = new Intent(context, MfaEnrollmentActivity.class);
        if (!TextUtils.isEmpty(role)) {
            intent.putExtra(EXTRA_ROLE, role);
        }
        intent.putExtra(EXTRA_REQUIRED, required);
        intent.putExtra(EXTRA_REENROLL, isReenroll);
        if (required) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMfaEnrollmentBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        firestoreHelper = FirestoreHelper.getInstance();
        firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        if (firebaseUser == null) {
            AuthHelper.signOut(this);
            finish();
            return;
        }

        role = getIntent().getStringExtra(EXTRA_ROLE);
        required = getIntent().getBooleanExtra(EXTRA_REQUIRED, false);
        isReenroll = getIntent().getBooleanExtra(EXTRA_REENROLL, false);

        if (required) {
            binding.toolbar.setTitle("Set Up Required 2FA");
            binding.btnSignOutRequired.setVisibility(View.VISIBLE);
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    SnackbarHelper.show(
                            binding.getRoot(),
                            "Two-factor authentication is required for your role before continuing.");
                }
            });
        } else {
            ToolbarHelper.setupSecondaryToolbar(
                    this, binding.toolbar, binding.getRoot(), "Two-Factor Authentication");
        }

        setupListeners();
        loadMfaState();
    }

    private void setupListeners() {
        binding.btnCopySecret.setOnClickListener(view ->
                copyToClipboard("2FA Setup Key", pendingSecret != null ? pendingSecret : ""));
        binding.btnConfirmEnroll.setOnClickListener(view -> confirmEnrollment());
        binding.btnCopyBackupCodes.setOnClickListener(view ->
                copyToClipboard("2FA Backup Codes", TextUtils.join("\n", generatedPlainCodes)));
        binding.btnFinishMfa.setOnClickListener(view -> completeFlow());
        binding.btnSignOutRequired.setOnClickListener(view -> {
            AuthHelper.signOut(this);
            finish();
        });

        binding.btnReenrollMfa.setOnClickListener(view -> startEnrollmentView());
        binding.btnRegenerateBackupCodes.setOnClickListener(view -> promptRegenerateBackupCodes());
        binding.btnDisableMfa.setOnClickListener(view -> confirmDisableMfa());
    }

    private void loadMfaState() {
        setLoading(true);
        String uid = firebaseUser.getUid();

        firestoreHelper.userDoc(uid).get()
                .addOnSuccessListener(userDoc -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (TextUtils.isEmpty(role) && userDoc.exists()) {
                        role = userDoc.getString("role");
                    }
                    boolean mfaEnabled = userDoc.exists() && Boolean.TRUE.equals(userDoc.getBoolean("mfaEnabled"));
                    if (isReenroll || !mfaEnabled) {
                        setLoading(false);
                        startEnrollmentView();
                        return;
                    }
                    firestoreHelper.userMfaDoc(uid).get()
                            .addOnSuccessListener(mfaDoc -> {
                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                setLoading(false);
                                if (!mfaDoc.exists()) {
                                    startEnrollmentView();
                                    return;
                                }
                                currentStoredSecret = mfaDoc.getString("secret");
                                Long remaining = mfaDoc.getLong("backupCodesRemaining");
                                showManageView(remaining != null ? remaining.intValue() : 0);
                            })
                            .addOnFailureListener(exception -> {
                                if (isFinishing() || isDestroyed()) return;
                                setLoading(false);
                                startEnrollmentView();
                            });
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load 2FA settings.");
                });
    }

    private void showManageView(int backupCodesRemaining) {
        binding.cardManageMfa.setVisibility(View.VISIBLE);
        binding.cardEnrollMfa.setVisibility(View.GONE);
        binding.cardBackupCodes.setVisibility(View.GONE);

        String roleNote = AccountGateHelper.isMfaRequiredForRole(role)
                ? "2FA is required for " + role + " accounts."
                : "2FA is enabled on your student account.";
        binding.tvManageSummary.setText(
                roleNote + "\nRemaining unused backup codes: " + backupCodesRemaining);

        binding.btnDisableMfa.setVisibility(
                AppConstants.ROLE_STUDENT.equals(role) ? View.VISIBLE : View.GONE);
    }

    private void startEnrollmentView() {
        binding.cardManageMfa.setVisibility(View.GONE);
        binding.cardBackupCodes.setVisibility(View.GONE);
        binding.cardEnrollMfa.setVisibility(View.VISIBLE);
        binding.tilConfirmCode.setError(null);
        binding.etConfirmCode.setText("");

        if (required) {
            binding.tvEnrollSubtitle.setText(
                    "Two-factor authentication is required for "
                            + (role != null ? role : "your")
                            + " accounts. Scan this QR code in your authenticator app, then enter one 6-digit code to finish setup.");
        }

        pendingSecret = TotpHelper.generateSecret();
        String accountEmail = !TextUtils.isEmpty(firebaseUser.getEmail())
                ? firebaseUser.getEmail()
                : firebaseUser.getUid();
        String otpAuthUri = TotpHelper.buildOtpAuthUri(
                TotpHelper.ISSUER_NAME, accountEmail, pendingSecret);

        binding.tvManualKey.setText(TotpHelper.formatSecretForDisplay(pendingSecret));
        try {
            int sizePx = Math.round(220 * getResources().getDisplayMetrics().density);
            Bitmap qrBitmap = TotpHelper.renderQrCodeBitmap(otpAuthUri, sizePx);
            binding.ivQrCode.setImageBitmap(qrBitmap);
        } catch (Exception exception) {
            SnackbarHelper.showLong(binding.getRoot(), "Could not render QR code. Use the manual key below.");
        }
    }

    private void confirmEnrollment() {
        String candidateCode = binding.etConfirmCode.getText() != null
                ? binding.etConfirmCode.getText().toString().trim() : "";

        if (!TotpHelper.verifyCode(pendingSecret, candidateCode, System.currentTimeMillis())) {
            binding.tilConfirmCode.setError("Invalid 6-digit code. Check your authenticator app clock.");
            return;
        }
        binding.tilConfirmCode.setError(null);

        generatedPlainCodes = TotpHelper.generateBackupCodes(TotpHelper.DEFAULT_BACKUP_CODE_COUNT);
        List<String> hashedCodes = new ArrayList<>();
        for (String plainCode : generatedPlainCodes) {
            hashedCodes.add(TotpHelper.hashBackupCode(plainCode));
        }

        String uid = firebaseUser.getUid();
        Date now = new Date();

        Map<String, Object> privateMfaPayload = new HashMap<>();
        privateMfaPayload.put("secret", pendingSecret);
        privateMfaPayload.put("method", "TOTP_LOCAL");
        privateMfaPayload.put("enrolledAt", now);
        privateMfaPayload.put("backupCodeHashes", hashedCodes);
        privateMfaPayload.put("backupCodesRemaining", hashedCodes.size());

        Map<String, Object> userMfaFlag = new HashMap<>();
        userMfaFlag.put("mfaEnabled", true);

        setLoading(true);
        WriteBatch batch = firestoreHelper.getDb().batch();
        DocumentReference mfaRef = firestoreHelper.userMfaDoc(uid);
        DocumentReference userRef = firestoreHelper.userDoc(uid);
        batch.set(mfaRef, privateMfaPayload);
        batch.set(userRef, userMfaFlag, SetOptions.merge());
        AuditLogger.addToBatch(
                batch,
                uid,
                role,
                AppConstants.AUDIT_MFA_ENROLLED,
                "USER",
                uid,
                isReenroll ? "Re-enrolled local RFC 6238 TOTP 2FA" : "Enrolled local RFC 6238 TOTP 2FA");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    MfaSessionManager.markSessionVerified(this, firebaseUser);
                    currentStoredSecret = pendingSecret;
                    showBackupCodesPanel();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Could not save 2FA enrollment: " + exception.getMessage());
                });
    }

    private void showBackupCodesPanel() {
        binding.cardEnrollMfa.setVisibility(View.GONE);
        binding.cardManageMfa.setVisibility(View.GONE);
        binding.cardBackupCodes.setVisibility(View.VISIBLE);
        binding.tvBackupCodesList.setText(TextUtils.join("\n", generatedPlainCodes));
    }

    private void promptRegenerateBackupCodes() {
        EditText codeInput = new EditText(this);
        codeInput.setHint("Current 6-digit authenticator code");
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Regenerate Backup Codes")
                .setMessage("This replaces all previously unused backup codes. Enter your current 6-digit code to continue.")
                .setView(codeInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Regenerate", (dialog, which) -> {
                    String enteredCode = codeInput.getText() != null ? codeInput.getText().toString().trim() : "";
                    if (!TotpHelper.verifyCode(currentStoredSecret, enteredCode, System.currentTimeMillis())) {
                        SnackbarHelper.show(binding.getRoot(), "Incorrect 6-digit code.");
                        return;
                    }
                    regenerateBackupCodes();
                })
                .show();
    }

    private void regenerateBackupCodes() {
        generatedPlainCodes = TotpHelper.generateBackupCodes(TotpHelper.DEFAULT_BACKUP_CODE_COUNT);
        List<String> hashedCodes = new ArrayList<>();
        for (String plainCode : generatedPlainCodes) {
            hashedCodes.add(TotpHelper.hashBackupCode(plainCode));
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put("backupCodeHashes", hashedCodes);
        updates.put("backupCodesRemaining", hashedCodes.size());
        updates.put("backupCodesRegeneratedAt", new Date());

        setLoading(true);
        firestoreHelper.userMfaDoc(firebaseUser.getUid())
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    showBackupCodesPanel();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to regenerate backup codes.");
                });
    }

    private void confirmDisableMfa() {
        if (AccountGateHelper.isMfaRequiredForRole(role)) {
            SnackbarHelper.show(binding.getRoot(), "2FA cannot be disabled for " + role + " accounts.");
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Disable 2FA?")
                .setMessage("Your account will no longer ask for an authenticator code when signing in.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Disable", (dialog, which) -> disableMfaForStudent())
                .show();
    }

    private void disableMfaForStudent() {
        String uid = firebaseUser.getUid();
        setLoading(true);
        WriteBatch batch = firestoreHelper.getDb().batch();
        batch.delete(firestoreHelper.userMfaDoc(uid));
        batch.update(firestoreHelper.userDoc(uid), "mfaEnabled", false);
        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), "2FA disabled.");
                    startEnrollmentView();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Could not disable 2FA.");
                });
    }

    private void completeFlow() {
        if (required || isReenroll) {
            AccountGateHelper.routeAuthenticatedUser(
                    this,
                    firebaseUser,
                    true,
                    false,
                    () -> finish());
        } else {
            finish();
        }
    }

    private void copyToClipboard(@NonNull String label, @NonNull String value) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
            SnackbarHelper.show(binding.getRoot(), label + " copied.");
        }
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnConfirmEnroll.setEnabled(!loading);
    }
}
