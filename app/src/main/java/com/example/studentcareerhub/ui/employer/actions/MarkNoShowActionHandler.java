package com.example.studentcareerhub.ui.employer.actions;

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
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.ConversationHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Track F employer action handler: records a student interview no-show and
 * transitions the
 * application to {@link AppConstants#STATUS_REJECTED} with reason
 * {@link AppConstants#REJECT_REASON_NO_SHOW} via {@link ApplicationService}.
 */
public class MarkNoShowActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Mark no-show";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        if (!AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status,
                AppConstants.STATUS_REJECTED,
                role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }

        EditText feedbackInput = new EditText(context);
        feedbackInput.setHint("Optional private note (never shown to student)");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(feedbackInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Mark Interview No-Show")
                .setMessage("Reject this applicant with reason \""
                        + AppConstants.REJECT_REASON_NO_SHOW + "\"?")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Mark No-Show", (d, which) -> {
                    String privateFeedback = feedbackInput.getText() != null
                            ? feedbackInput.getText().toString().trim()
                            : "";

                    InterviewReminderScheduler.cancelAllRemindersForApplication(
                            context, application.applicationId);

                    InterviewService.markActiveRoundsStatus(
                            application.applicationId,
                            Interview.STATUS_NO_SHOW,
                            privateFeedback,
                            null)
                            .continueWithTask(roundTask -> ApplicationService.getInstance().changeStatus(
                                    application.applicationId,
                                    AppConstants.STATUS_REJECTED,
                                    AuthHelper.getCurrentUid(),
                                    AppConstants.ROLE_EMPLOYER,
                                    AppConstants.REJECT_REASON_NO_SHOW,
                                    null,
                                    null))
                            .addOnSuccessListener(unused -> {
                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatNoShowMessage(
                                                application, null));
                                Toast.makeText(context,
                                        "Applicant marked as no-show.",
                                        Toast.LENGTH_SHORT).show();
                                if (context instanceof Activity) {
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
