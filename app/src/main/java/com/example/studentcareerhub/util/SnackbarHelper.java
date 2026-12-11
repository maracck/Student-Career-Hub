package com.example.studentcareerhub.util;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;

/**
 * Shared helper for displaying consistent Snackbars across the app.
 */
public final class SnackbarHelper {

    private SnackbarHelper() {}

    public static void show(@Nullable View view, @NonNull String message) {
        if (view == null) return;
        Snackbar.make(view, message, Snackbar.LENGTH_SHORT).show();
    }

    public static void show(@Nullable Activity activity, @NonNull String message) {
        if (activity == null) return;
        View root = activity.findViewById(android.R.id.content);
        show(root, message);
    }

    public static void showLong(@Nullable View view, @NonNull String message) {
        if (view == null) return;
        Snackbar.make(view, message, Snackbar.LENGTH_LONG).show();
    }

    public static void showLong(@Nullable Activity activity, @NonNull String message) {
        if (activity == null) return;
        View root = activity.findViewById(android.R.id.content);
        showLong(root, message);
    }

    public static void showWithAction(
            @Nullable View view,
            @NonNull String message,
            @NonNull String actionLabel,
            @NonNull Runnable action) {
        if (view == null) return;
        Snackbar.make(view, message, Snackbar.LENGTH_LONG)
                .setAction(actionLabel, v -> action.run())
                .show();
    }

    public static void showWithRetry(
            @Nullable View view,
            @NonNull String message,
            @NonNull Runnable retryAction) {
        showWithAction(view, message, "Retry", retryAction);
    }

    public static void showWithRetry(
            @Nullable Activity activity,
            @NonNull String message,
            @NonNull Runnable retryAction) {
        if (activity == null) return;
        View root = activity.findViewById(android.R.id.content);
        showWithRetry(root, message, retryAction);
    }
}
