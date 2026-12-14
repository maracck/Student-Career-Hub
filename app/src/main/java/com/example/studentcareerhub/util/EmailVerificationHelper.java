package com.example.studentcareerhub.util;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Shared Firebase email verification helper.
 * Refreshes the ID token via {@code reload()} + {@code getIdToken(true)} once verified so
 * Firestore rules checking {@code request.auth.token.email_verified == true} succeed immediately.
 */
public final class EmailVerificationHelper {

    private static final String PREF_EMAIL_AUDIT = "email_verification_audit_prefs";
    private static final String KEY_LOGGED_PREFIX = "email_verified_logged_";

    public interface ActionCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    public interface VerificationCallback {
        void onVerified();
        void onNotVerified();
        void onError(@NonNull Exception exception);
    }

    private EmailVerificationHelper() {}

    public static boolean isEmailVerified() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        return currentUser != null && currentUser.isEmailVerified();
    }

    public static void sendVerificationEmail(@NonNull ActionCallback callback) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            callback.onError(new IllegalStateException("No signed-in user."));
            return;
        }
        currentUser.sendEmailVerification()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(callback::onError);
    }

    /**
     * Reloads the Firebase user, refreshes the ID token when verified, and writes a one-time
     * {@link AppConstants#AUDIT_EMAIL_VERIFIED} entry.
     */
    public static void reloadAndRefreshToken(
            @NonNull Context context,
            @Nullable String actorRole,
            @NonNull VerificationCallback callback) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            callback.onError(new IllegalStateException("No signed-in user."));
            return;
        }
        currentUser.reload()
                .addOnSuccessListener(unused -> {
                    FirebaseUser reloadedUser = FirebaseAuth.getInstance().getCurrentUser();
                    if (reloadedUser == null || !reloadedUser.isEmailVerified()) {
                        callback.onNotVerified();
                        return;
                    }
                    reloadedUser.getIdToken(true)
                            .addOnSuccessListener(tokenResult -> {
                                logEmailVerifiedOnce(context, reloadedUser.getUid(), actorRole);
                                callback.onVerified();
                            })
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    public static void logEmailVerifiedOnce(
            @NonNull Context context,
            @NonNull String uid,
            @Nullable String actorRole) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREF_EMAIL_AUDIT, Context.MODE_PRIVATE);
        String key = KEY_LOGGED_PREFIX + uid;
        if (preferences.getBoolean(key, false)) {
            return;
        }
        preferences.edit().putBoolean(key, true).apply();
        AuditLogger.log(
                uid,
                actorRole != null ? actorRole : "",
                AppConstants.AUDIT_EMAIL_VERIFIED,
                "USER",
                uid,
                "Email address verified and ID token refreshed");
    }

    /**
     * Gates key actions (applying, posting jobs, messaging) on a verified Firebase email.
     * Returns {@code true} if verified; otherwise displays a prompt to verify and returns {@code false}.
     */
    public static boolean requireVerifiedEmail(
            @NonNull Activity activity,
            @NonNull String actionDescription) {
        if (isEmailVerified()) {
            return true;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Email Verification Required")
                .setMessage("You must verify your email address before you can " + actionDescription + ".")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Verify Email", (dialog, which) ->
                        EmailVerificationActivity.start(activity, null, true))
                .show();
        return false;
    }
}
