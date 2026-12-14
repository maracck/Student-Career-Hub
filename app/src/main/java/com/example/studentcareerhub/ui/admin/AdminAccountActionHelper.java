package com.example.studentcareerhub.ui.admin;

import android.app.Activity;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared Admin helper for suspending and restoring accounts with mandatory written reasons,
 * linked report references, audit logging, and employer job/application cascading via
 * {@link ApplicationService#closeAllForEmployer(String, String, ApplicationService.StatusChangeCallback)}.
 */
public final class AdminAccountActionHelper {

    public interface ActionCallback {
        void onSuccess();
        void onError(@NonNull Exception exception);
    }

    private AdminAccountActionHelper() {}

    public static void suspendAccount(
            @NonNull String adminUid,
            @NonNull User targetUser,
            @NonNull String reason,
            @Nullable String linkedReportId,
            @NonNull ActionCallback callback) {
        String trimmedReason = reason.trim();
        if (TextUtils.isEmpty(trimmedReason)) {
            callback.onError(new IllegalArgumentException("A written suspension reason is required."));
            return;
        }
        if (TextUtils.isEmpty(targetUser.uid)) {
            callback.onError(new IllegalArgumentException("Target user ID is missing."));
            return;
        }
        if (AppConstants.ROLE_ADMIN.equals(targetUser.role)) {
            callback.onError(new IllegalArgumentException("Admin accounts cannot be suspended from this screen."));
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("accountState", AppConstants.ACCOUNT_STATE_SUSPENDED);
        userUpdates.put("suspendedReason", trimmedReason);
        userUpdates.put("suspendedReportId", !TextUtils.isEmpty(linkedReportId) ? linkedReportId.trim() : "");
        batch.update(firestoreHelper.userDoc(targetUser.uid), userUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("accountState", AppConstants.ACCOUNT_STATE_SUSPENDED);
        if (!TextUtils.isEmpty(linkedReportId)) {
            notifData.put("reportId", linkedReportId.trim());
        }
        NotificationHelper.addToBatch(
                batch,
                targetUser.uid,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Account Suspended",
                "Your account was suspended by an administrator. Reason: " + trimmedReason,
                notifData);

        String auditDetails = "Suspended " + (!TextUtils.isEmpty(targetUser.role) ? targetUser.role : "USER")
                + " (" + trimmedReason + ")"
                + (!TextUtils.isEmpty(linkedReportId) ? " [report=" + linkedReportId.trim() + "]" : "");
        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_ACCOUNT_SUSPENDED,
                "USER",
                targetUser.uid,
                auditDetails);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (AppConstants.ROLE_EMPLOYER.equals(targetUser.role)) {
                        closeEmployerJobsAndApplications(targetUser.uid, trimmedReason, callback);
                    } else {
                        callback.onSuccess();
                    }
                })
                .addOnFailureListener(callback::onError);
    }

    private static void closeEmployerJobsAndApplications(
            @NonNull String employerUid,
            @NonNull String reason,
            @NonNull ActionCallback callback) {
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        firestoreHelper.jobsCol()
                .whereEqualTo("employerId", employerUid)
                .get()
                .continueWithTask(jobsTask -> {
                    if (jobsTask.isSuccessful() && jobsTask.getResult() != null) {
                        WriteBatch jobsBatch = firestoreHelper.getDb().batch();
                        int ops = 0;
                        for (DocumentSnapshot doc : jobsTask.getResult().getDocuments()) {
                            String jobState = doc.getString("jobState");
                            if (AppConstants.JOB_STATE_ACTIVE.equals(jobState)
                                    || AppConstants.JOB_STATE_PAUSED.equals(jobState)
                                    || AppConstants.JOB_STATE_PENDING_REVIEW.equals(jobState)) {
                                Map<String, Object> updates = new HashMap<>();
                                updates.put("jobState", AppConstants.JOB_STATE_CLOSED);
                                updates.put("status", AppConstants.JOB_CLOSED);
                                updates.put("pendingEdit", null);
                                updates.put("pendingEditSubmittedAt", null);
                                jobsBatch.update(doc.getReference(), updates);
                                ops++;
                            }
                        }
                        if (ops > 0) {
                            return jobsBatch.commit();
                        }
                    }
                    return com.google.android.gms.tasks.Tasks.forResult(null);
                })
                .addOnCompleteListener(ignored -> ApplicationService.getInstance().closeAllForEmployer(
                        employerUid,
                        reason,
                        new ApplicationService.StatusChangeCallback() {
                            @Override
                            public void onSuccess() {
                                callback.onSuccess();
                            }

                            @Override
                            public void onError(@NonNull Exception exception) {
                                callback.onError(exception);
                            }
                        }));
    }

    public static void restoreAccount(
            @NonNull String adminUid,
            @NonNull User targetUser,
            @NonNull String restoreNote,
            @NonNull ActionCallback callback) {
        String trimmedNote = restoreNote.trim();
        if (TextUtils.isEmpty(trimmedNote)) {
            callback.onError(new IllegalArgumentException("A written restore reason/note is required."));
            return;
        }
        if (TextUtils.isEmpty(targetUser.uid)) {
            callback.onError(new IllegalArgumentException("Target user ID is missing."));
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        userUpdates.put("suspendedReason", "");
        userUpdates.put("suspendedReportId", "");
        batch.update(firestoreHelper.userDoc(targetUser.uid), userUpdates);

        Map<String, Object> notifData = new HashMap<>();
        notifData.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        NotificationHelper.addToBatch(
                batch,
                targetUser.uid,
                NotificationHelper.TYPE_JOB_NOTICE,
                "Account Restored",
                "Your account has been restored by an administrator. Note: " + trimmedNote,
                notifData);

        AuditLogger.addToBatch(
                batch,
                adminUid,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_ACCOUNT_RESTORED,
                "USER",
                targetUser.uid,
                "Restored " + (!TextUtils.isEmpty(targetUser.role) ? targetUser.role : "USER")
                        + " (" + trimmedNote + ")");

        batch.commit()
                .addOnSuccessListener(unused -> callback.onSuccess())
                .addOnFailureListener(callback::onError);
    }

    public static void showSuspendDialog(
            @NonNull Activity activity,
            @NonNull User targetUser,
            @Nullable String linkedReportId,
            @Nullable Runnable onSuccess) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) {
            SnackbarHelper.show(activity, "Admin session expired.");
            return;
        }
        if (AppConstants.ROLE_ADMIN.equals(targetUser.role)) {
            SnackbarHelper.show(activity, "Admin accounts cannot be suspended.");
            return;
        }

        TextInputLayout inputLayout = buildReasonInputLayout(activity, "Written suspension reason (required)");
        TextInputEditText inputEditText = (TextInputEditText) inputLayout.getEditText();
        FrameLayout container = wrapWithMargins(activity, inputLayout);

        String displayName = !TextUtils.isEmpty(targetUser.name) ? targetUser.name : targetUser.email;
        String message = "Suspend " + displayName + " (" + targetUser.role + ")?"
                + (AppConstants.ROLE_EMPLOYER.equals(targetUser.role)
                ? "\n\nOpen applications and offers across this employer's jobs will be closed. Confirmed HIRED/ACTIVE hires remain untouched."
                : "");

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("Suspend Account")
                .setMessage(message)
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Suspend", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = inputEditText != null && inputEditText.getText() != null
                    ? inputEditText.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                inputLayout.setError("Please enter a written suspension reason.");
                return;
            }
            inputLayout.setError(null);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);

            suspendAccount(adminUid, targetUser, reason, linkedReportId, new ActionCallback() {
                @Override
                public void onSuccess() {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    dialog.dismiss();
                    SnackbarHelper.show(activity, "Account suspended and logged.");
                    if (onSuccess != null) onSuccess.run();
                }

                @Override
                public void onError(@NonNull Exception exception) {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    SnackbarHelper.showLong(activity, "Failed to suspend account: " + exception.getMessage());
                }
            });
        }));
        dialog.show();
    }

    public static void showRestoreDialog(
            @NonNull Activity activity,
            @NonNull User targetUser,
            @Nullable Runnable onSuccess) {
        String adminUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(adminUid)) {
            SnackbarHelper.show(activity, "Admin session expired.");
            return;
        }

        TextInputLayout inputLayout = buildReasonInputLayout(activity, "Restore note / reason (required)");
        TextInputEditText inputEditText = (TextInputEditText) inputLayout.getEditText();
        FrameLayout container = wrapWithMargins(activity, inputLayout);

        String displayName = !TextUtils.isEmpty(targetUser.name) ? targetUser.name : targetUser.email;
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("Restore Account")
                .setMessage("Restore access for " + displayName + "?")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restore", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String note = inputEditText != null && inputEditText.getText() != null
                    ? inputEditText.getText().toString().trim() : "";
            if (note.isEmpty()) {
                inputLayout.setError("Please enter a restore note.");
                return;
            }
            inputLayout.setError(null);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);

            restoreAccount(adminUid, targetUser, note, new ActionCallback() {
                @Override
                public void onSuccess() {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    dialog.dismiss();
                    SnackbarHelper.show(activity, "Account restored and logged.");
                    if (onSuccess != null) onSuccess.run();
                }

                @Override
                public void onError(@NonNull Exception exception) {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    SnackbarHelper.showLong(activity, "Failed to restore account: " + exception.getMessage());
                }
            });
        }));
        dialog.show();
    }

    private static TextInputLayout buildReasonInputLayout(@NonNull Activity activity, @NonNull String hint) {
        TextInputLayout layout = new TextInputLayout(
                activity, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        layout.setHint(hint);
        TextInputEditText editText = new TextInputEditText(layout.getContext());
        editText.setMinLines(2);
        editText.setMaxLines(4);
        layout.addView(editText);
        return layout;
    }

    private static FrameLayout wrapWithMargins(@NonNull Activity activity, @NonNull TextInputLayout inputLayout) {
        FrameLayout container = new FrameLayout(activity);
        int padPx = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        container.setPadding(padPx, padPx / 2, padPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return container;
    }
}
