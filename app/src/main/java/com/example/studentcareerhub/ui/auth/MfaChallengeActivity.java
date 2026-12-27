package com.example.studentcareerhub.ui.auth;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityMfaChallengeBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.MfaSessionManager;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.TotpHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.ActionCodeSettings;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Post-password 6-digit TOTP verification screen when {@code mfaEnabled} is true.
 * Provides lost-phone recovery via one-time backup codes, email-link re-enrollment,
 * or administrator console reset instructions.
 */
public class MfaChallengeActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";

    private ActivityMfaChallengeBinding binding;
    private FirestoreHelper firestoreHelper;
    private FirebaseUser firebaseUser;
    private String role;
    private String storedSecret;
    private List<String> storedBackupHashes = new ArrayList<>();

    public static void start(@NonNull Context context, @Nullable String role) {
        Intent intent = new Intent(context, MfaChallengeActivity.class);
        if (!TextUtils.isEmpty(role)) {
            intent.putExtra(EXTRA_ROLE, role);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMfaChallengeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        firestoreHelper = FirestoreHelper.getInstance();
        firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        if (firebaseUser == null) {
            AuthHelper.signOut(this);
            finish();
            return;
        }
        role = getIntent().getStringExtra(EXTRA_ROLE);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                SnackbarHelper.show(
                        binding.getRoot(),
                        "Enter your 6-digit code or sign out to cancel.");
            }
        });

        binding.btnVerifyTotp.setOnClickListener(view -> verifyTotpCode());
        binding.btnRecoveryOptions.setOnClickListener(view -> showRecoveryOptionsDialog());
        binding.btnSignOut.setOnClickListener(view -> {
            AuthHelper.signOut(this);
            finish();
        });

        resolveRoleAndLoadPrivateMfa();
    }

    private void resolveRoleAndLoadPrivateMfa() {
        if (!TextUtils.isEmpty(role)) {
            loadPrivateMfaRecord();
            return;
        }
        setLoading(true);
        firestoreHelper.userDoc(firebaseUser.getUid()).get()
                .addOnSuccessListener(userDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!userDoc.exists()) {
                        AuthHelper.signOut(this);
                        finish();
                        return;
                    }
                    role = userDoc.getString("role");
                    loadPrivateMfaRecord();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Failed to verify account role: " + exception.getMessage());
                });
    }

    @SuppressWarnings("unchecked")
    private void loadPrivateMfaRecord() {
        setLoading(true);
        String uid = firebaseUser.getUid();
        firestoreHelper.userMfaDoc(uid).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setLoading(false);
                    if (!snapshot.exists() || TextUtils.isEmpty(snapshot.getString("secret"))) {
                        handleAdminResetDetected();
                        return;
                    }
                    storedSecret = snapshot.getString("secret");
                    Object rawHashes = snapshot.get("backupCodeHashes");
                    storedBackupHashes = new ArrayList<>();
                    if (rawHashes instanceof List<?>) {
                        for (Object item : (List<?>) rawHashes) {
                            if (item instanceof String) {
                                storedBackupHashes.add((String) item);
                            }
                        }
                    }
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Failed to load 2FA secret: " + exception.getMessage());
                });
    }

    private void handleAdminResetDetected() {
        String uid = firebaseUser.getUid();
        if (AccountGateHelper.isMfaRequiredForRole(role)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("2FA Setup Needed")
                    .setMessage("Your 2FA configuration was reset. Please pair your authenticator app again.")
                    .setCancelable(false)
                    .setPositiveButton("Set Up 2FA", (dialog, which) -> {
                        MfaEnrollmentActivity.start(this, role, true, true);
                        finish();
                    })
                    .show();
        } else {
            firestoreHelper.userDoc(uid).update("mfaEnabled", false);
            AccountGateHelper.routeAuthenticatedUser(this, firebaseUser, true, false, null);
        }
    }

    private void verifyTotpCode() {
        String code = binding.etTotpCode.getText() != null
                ? binding.etTotpCode.getText().toString().trim() : "";

        if (TextUtils.isEmpty(storedSecret)) {
            SnackbarHelper.show(binding.getRoot(), "Still loading 2FA settings. Try again.");
            return;
        }
        if (!TotpHelper.verifyCode(storedSecret, code, System.currentTimeMillis())) {
            binding.tilTotpCode.setError("Incorrect 6-digit code. Try again or use a recovery option.");
            return;
        }
        binding.tilTotpCode.setError(null);
        MfaSessionManager.markSessionVerified(this, firebaseUser);
        AccountGateHelper.routeAuthenticatedUser(this, firebaseUser, true, false, null);
    }

    private void showRecoveryOptionsDialog() {
        String[] options = new String[]{
                "Use a one-time backup code",
                "Email link to re-enroll authenticator",
                "Admin console reset instructions"
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle("2FA Recovery Options")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        promptBackupCodeRecovery();
                    } else if (which == 1) {
                        startEmailLinkRecovery();
                    } else {
                        showAdminResetInstructions();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promptBackupCodeRecovery() {
        if (storedBackupHashes.isEmpty()) {
            SnackbarHelper.showLong(
                    binding.getRoot(),
                    "No unused backup codes remain. Use email-link recovery or ask an admin to reset 2FA.");
            return;
        }
        EditText codeInput = new EditText(this);
        codeInput.setHint("e.g. ABCD-EFGH");
        codeInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Enter Backup Code")
                .setMessage("Enter one of your unused 8-character backup codes.")
                .setView(codeInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Verify Backup Code", (dialog, which) -> {
                    String enteredCode = codeInput.getText() != null
                            ? codeInput.getText().toString().trim() : "";
                    consumeBackupCode(enteredCode);
                })
                .show();
    }

    private void consumeBackupCode(@NonNull String enteredCode) {
        int matchedIndex = TotpHelper.verifyAndConsumeBackupCode(enteredCode, storedBackupHashes);
        if (matchedIndex < 0) {
            SnackbarHelper.show(binding.getRoot(), "Invalid or already used backup code.");
            return;
        }

        List<String> remainingHashes = new ArrayList<>(storedBackupHashes);
        remainingHashes.remove(matchedIndex);

        Map<String, Object> updates = new HashMap<>();
        updates.put("backupCodeHashes", remainingHashes);
        updates.put("backupCodesRemaining", remainingHashes.size());

        setLoading(true);
        firestoreHelper.userMfaDoc(firebaseUser.getUid())
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    storedBackupHashes = remainingHashes;
                    MfaSessionManager.markSessionVerified(this, firebaseUser);
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Backup Code Accepted")
                            .setMessage("Remaining backup codes: " + remainingHashes.size()
                                    + ". Do you want to re-enroll a new authenticator app now?")
                            .setNegativeButton("Continue to App", (dialog, which) ->
                                    AccountGateHelper.routeAuthenticatedUser(
                                            this, firebaseUser, true, false, null))
                            .setPositiveButton("Re-enroll Authenticator", (dialog, which) -> {
                                MfaEnrollmentActivity.start(this, role, true, true);
                                finish();
                            })
                            .show();
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to consume backup code.");
                });
    }

    private void startEmailLinkRecovery() {
        String email = firebaseUser.getEmail();
        if (TextUtils.isEmpty(email)) {
            SnackbarHelper.show(binding.getRoot(), "No email address is attached to this account.");
            return;
        }

        String projectId = FirebaseApp.getInstance().getOptions().getProjectId();
        String continueUrl = "https://"
                + (!TextUtils.isEmpty(projectId) ? projectId : "studentcareerhub")
                + ".firebaseapp.com/mfa-recovery";

        ActionCodeSettings settings = ActionCodeSettings.newBuilder()
                .setUrl(continueUrl)
                .setHandleCodeInApp(true)
                .setAndroidPackageName(getPackageName(), true, null)
                .build();

        setLoading(true);
        FirebaseAuth.getInstance().sendSignInLinkToEmail(email, settings)
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    promptPasteEmailLink(email);
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Email Link Not Enabled")
                            .setMessage("Firebase Email-Link sign-in is not enabled in this project ("
                                    + exception.getMessage()
                                    + "). You can send a password-reset email instead, or ask an admin to reset 2FA in the Firebase Console.")
                            .setNegativeButton("Close", null)
                            .setPositiveButton("Send Password Reset Email", (dialog, which) ->
                                    FirebaseAuth.getInstance().sendPasswordResetEmail(email)
                                            .addOnSuccessListener(v -> {
                                                if (isFinishing() || isDestroyed()) return;
                                                SnackbarHelper.showLong(
                                                        binding.getRoot(),
                                                        "Password reset email sent to " + email);
                                            }))
                            .show();
                });
    }

    private void promptPasteEmailLink(@NonNull String email) {
        EditText linkInput = new EditText(this);
        linkInput.setHint("Paste the sign-in link from your email");

        new MaterialAlertDialogBuilder(this)
                .setTitle("Email Recovery Link Sent")
                .setMessage("Check " + email + " and paste the sign-in link here to re-enroll your authenticator.")
                .setView(linkInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Verify Link", (dialog, which) -> {
                    String link = linkInput.getText() != null ? linkInput.getText().toString().trim() : "";
                    FirebaseAuth auth = FirebaseAuth.getInstance();
                    if (!auth.isSignInWithEmailLink(link)) {
                        SnackbarHelper.show(binding.getRoot(), "That does not look like a valid email sign-in link.");
                        return;
                    }
                    setLoading(true);
                    auth.signInWithEmailLink(email, link)
                            .addOnSuccessListener(result -> {
                                if (isFinishing() || isDestroyed()) return;
                                setLoading(false);
                                firebaseUser = result.getUser();
                                MfaSessionManager.markSessionVerified(this, firebaseUser);
                                MfaEnrollmentActivity.start(this, role, true, true);
                                finish();
                            })
                            .addOnFailureListener(exception -> {
                                if (isFinishing() || isDestroyed()) return;
                                setLoading(false);
                                SnackbarHelper.showLong(
                                        binding.getRoot(),
                                        "Email link verification failed: " + exception.getMessage());
                            });
                })
                .show();
    }

    private void showAdminResetInstructions() {
        String uid = firebaseUser.getUid();
        new MaterialAlertDialogBuilder(this)
                .setTitle("Admin Console Reset")
                .setMessage("Ask an administrator to open Firestore in the Firebase Console for UID:\n\n"
                        + uid
                        + "\n\n1. Delete /users/" + uid + "/private/mfa\n"
                        + "2. Set mfaEnabled = false on /users/" + uid + "\n\n"
                        + "Then tap Refresh or sign in again.")
                .setNeutralButton("Copy UID", (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("User UID", uid));
                        SnackbarHelper.show(binding.getRoot(), "UID copied.");
                    }
                })
                .setPositiveButton("Close", null)
                .show();
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnVerifyTotp.setEnabled(!loading);
    }
}
