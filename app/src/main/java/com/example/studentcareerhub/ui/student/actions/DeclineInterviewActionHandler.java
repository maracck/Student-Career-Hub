package com.example.studentcareerhub.ui.student.actions;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.interview.InterviewMessageFormatter;
import com.example.studentcareerhub.service.interview.InterviewReminderScheduler;
import com.example.studentcareerhub.service.interview.InterviewService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.interview.StudentInterviewActivity;
import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.ConversationHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Track F student action handler: declines the scheduled interview and moves
 * the application from
 * {@link AppConstants#STATUS_INTERVIEW_SCHEDULED} to
 * {@link AppConstants#STATUS_WITHDRAWN} via
 * {@link ApplicationService}.
 */
public class DeclineInterviewActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Decline interview";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        if (!AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status,
                AppConstants.STATUS_WITHDRAWN,
                role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Optional reason (e.g., Accepted another opportunity)");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Decline Interview")
                .setMessage("Declining the interview will withdraw your application. Continue?")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Decline & Withdraw", (d, which) -> {
                    String enteredReason = reasonInput.getText() != null
                            ? reasonInput.getText().toString().trim()
                            : "";
                    String reason = !TextUtils.isEmpty(enteredReason)
                            ? enteredReason
                            : "Declined interview";

                    InterviewReminderScheduler.cancelAllRemindersForApplication(
                            context, application.applicationId);

                    InterviewService.markActiveRoundsStatus(
                            application.applicationId,
                            Interview.STATUS_CANCELLED,
                            null,
                            reason)
                            .continueWithTask(roundTask -> ApplicationService.getInstance().changeStatus(
                                    application.applicationId,
                                    AppConstants.STATUS_WITHDRAWN,
                                    AuthHelper.getCurrentUid(),
                                    AppConstants.ROLE_STUDENT,
                                    reason,
                                    null,
                                    null))
                            .addOnSuccessListener(unused -> {
                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatStudentDeclinedMessage(
                                                application, reason));
                                Toast.makeText(context,
                                        "Interview declined and application withdrawn.",
                                        Toast.LENGTH_SHORT).show();
                                if (context instanceof StudentInterviewActivity) {
                                    ((StudentInterviewActivity) context).finish();
                                } else if (context instanceof ApplicationDetailActivity) {
                                    ((ApplicationDetailActivity) context).refreshApplication();
                                } else if (context instanceof Activity) {
                                    ((Activity) context).recreate();
                                }
                            })
                            .addOnFailureListener(exception -> {
                                String message = exception.getMessage() != null
                                        ? exception.getMessage()
                                        : context.getString(R.string.error_generic);
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                            });
                })
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(context, R.color.error)));
        dialog.show();
    }
}
