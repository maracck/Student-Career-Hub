package com.example.studentcareerhub.util;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.example.studentcareerhub.ui.employer.CreateJobActivity;
import com.example.studentcareerhub.ui.student.JobDetailActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Enforces email verification across Track B ({@link JobDetailActivity}), Track D
 * ({@link CreateJobActivity}), and Track F ({@link ChatActivity}) without editing files
 * owned by those parallel tracks.
 */
public final class EmailVerificationGateObserver implements Application.ActivityLifecycleCallbacks {

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        if (!AuthHelper.isLoggedIn()) {
            return;
        }
        if (EmailVerificationHelper.isEmailVerified()) {
            enableChatControlsIfPresent(activity);
            return;
        }

        if (activity instanceof CreateJobActivity) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle("Email Verification Required")
                    .setMessage("Verify your email address before posting a job.")
                    .setCancelable(false)
                    .setNegativeButton("Go Back", (dialog, which) -> activity.finish())
                    .setPositiveButton("Verify Email", (dialog, which) -> {
                        EmailVerificationActivity.start(activity, null, true);
                        activity.finish();
                    })
                    .show();
        } else if (activity instanceof ChatActivity) {
            View sendButton = activity.findViewById(R.id.btnSend);
            View messageInput = activity.findViewById(R.id.etMessage);
            if (sendButton != null) {
                sendButton.setEnabled(false);
            }
            if (messageInput != null) {
                messageInput.setEnabled(false);
            }
            new MaterialAlertDialogBuilder(activity)
                    .setTitle("Email Verification Required")
                    .setMessage("Verify your email address before sending messages.")
                    .setNegativeButton("Read Only", null)
                    .setPositiveButton("Verify Email", (dialog, which) ->
                            EmailVerificationActivity.start(activity, null, true))
                    .show();
        } else if (activity instanceof JobDetailActivity) {
            View applyButton = activity.findViewById(R.id.btnApply);
            if (applyButton != null) {
                applyButton.setOnTouchListener((view, event) -> {
                    if (!EmailVerificationHelper.isEmailVerified()) {
                        if (event.getAction() == MotionEvent.ACTION_UP) {
                            EmailVerificationHelper.requireVerifiedEmail(activity, "apply for jobs");
                        }
                        return true;
                    }
                    return false;
                });
            }
        }
    }

    private static void enableChatControlsIfPresent(@NonNull Activity activity) {
        if (!(activity instanceof ChatActivity)) {
            return;
        }
        View sendButton = activity.findViewById(R.id.btnSend);
        View messageInput = activity.findViewById(R.id.etMessage);
        if (sendButton != null) {
            sendButton.setEnabled(true);
        }
        if (messageInput != null) {
            messageInput.setEnabled(true);
        }
    }

    @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}
    @Override public void onActivityStarted(@NonNull Activity activity) {}
    @Override public void onActivityPaused(@NonNull Activity activity) {}
    @Override public void onActivityStopped(@NonNull Activity activity) {}
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
