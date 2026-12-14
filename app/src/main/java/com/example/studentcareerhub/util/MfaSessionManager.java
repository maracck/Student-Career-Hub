package com.example.studentcareerhub.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.FirebaseUserMetadata;

/**
 * Tracks whether the current Firebase Auth sign-in session has passed the local TOTP 2FA step.
 * Keyed by UID and {@link FirebaseUserMetadata#getLastSignInTimestamp()} so every new sign-in
 * requires a fresh 6-digit code when {@code mfaEnabled} is true.
 */
public final class MfaSessionManager {

    private static final String PREF_MFA_SESSION = "mfa_session_prefs";
    private static final String KEY_VERIFIED_UID = "verified_uid";
    private static final String KEY_VERIFIED_SIGN_IN_TS = "verified_sign_in_ts";

    private MfaSessionManager() {}

    public static void markSessionVerified(
            @NonNull Context context,
            @Nullable FirebaseUser firebaseUser) {
        if (firebaseUser == null) {
            return;
        }
        long signInTimestamp = resolveSignInTimestamp(firebaseUser);
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREF_MFA_SESSION, Context.MODE_PRIVATE);
        preferences.edit()
                .putString(KEY_VERIFIED_UID, firebaseUser.getUid())
                .putLong(KEY_VERIFIED_SIGN_IN_TS, signInTimestamp)
                .apply();
    }

    public static boolean isSessionVerified(
            @NonNull Context context,
            @Nullable FirebaseUser firebaseUser) {
        if (firebaseUser == null) {
            return false;
        }
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREF_MFA_SESSION, Context.MODE_PRIVATE);
        String storedUid = preferences.getString(KEY_VERIFIED_UID, null);
        long storedTimestamp = preferences.getLong(KEY_VERIFIED_SIGN_IN_TS, -1L);
        long currentTimestamp = resolveSignInTimestamp(firebaseUser);

        if (TextUtils.isEmpty(storedUid) || !storedUid.equals(firebaseUser.getUid())) {
            return false;
        }
        return currentTimestamp > 0L && storedTimestamp == currentTimestamp;
    }

    public static void clearSession(@NonNull Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREF_MFA_SESSION, Context.MODE_PRIVATE);
        preferences.edit().clear().apply();
    }

    private static long resolveSignInTimestamp(@NonNull FirebaseUser firebaseUser) {
        FirebaseUserMetadata metadata = firebaseUser.getMetadata();
        if (metadata != null && metadata.getLastSignInTimestamp() > 0L) {
            return metadata.getLastSignInTimestamp();
        }
        return 1L;
    }
}
