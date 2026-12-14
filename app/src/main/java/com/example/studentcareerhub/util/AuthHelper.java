package com.example.studentcareerhub.util;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;

import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Shared authentication utilities for checking login state and signing out.
 */
public final class AuthHelper {

    private AuthHelper() {}

    /**
     * Returns the current authenticated user's UID, or null if not signed in.
     */
    @Nullable
    public static String getCurrentUid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user != null ? user.getUid() : null;
    }

    /**
     * Returns true if a Firebase user is currently signed in.
     */
    public static boolean isLoggedIn() {
        return FirebaseAuth.getInstance().getCurrentUser() != null;
    }

    /**
     * Signs out of FirebaseAuth, clears local MFA session state, and navigates to LoginActivity.
     */
    public static void signOut(Context context) {
        MfaSessionManager.clearSession(context);
        FirebaseAuth.getInstance().signOut();
        Intent intent = new Intent(context, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(intent);
    }
}
