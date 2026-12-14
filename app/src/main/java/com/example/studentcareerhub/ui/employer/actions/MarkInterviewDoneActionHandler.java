package com.example.studentcareerhub.ui.employer.actions;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
 * Track F employer action handler: marks the interview stage completed
 * ({@link AppConstants#STATUS_INTERVIEW_DONE}) via {@link ApplicationService} and saves optional
 * private employer feedback on the interview round.
 */
public class MarkInterviewDoneActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Mark interview done";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status,
                AppConstants.STATUS_INTERVIEW_DONE,
                role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }

        EditText feedbackInput = new EditText(context);
        feedbackInput.setHint("Optional private feedback (never shown to student)");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(feedbackInput);

        new MaterialAlertDialogBuilder(context)
                .setTitle("Mark Interview Done")
                .setMessage("Mark all interview rounds as completed? If you want another round first, use \"Schedule interview\" instead.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Mark Done", (dialog, which) -> {
                    String privateFeedback = feedbackInput.getText() != null
                            ? feedbackInput.getText().toString().trim() : "";

                    InterviewReminderScheduler.cancelAllRemindersForApplication(
                            context, application.applicationId);

                    InterviewService.markActiveRoundsStatus(
                                    application.applicationId,
                                    Interview.STATUS_COMPLETED,
                                    privateFeedback,
                                    null)
                            .continueWithTask(roundTask -> ApplicationService.getInstance().changeStatus(
                                    application.applicationId,
                                    AppConstants.STATUS_INTERVIEW_DONE,
                                    AuthHelper.getCurrentUid(),
                                    AppConstants.ROLE_EMPLOYER,
                                    null,
                                    null,
                                    null))
                            .addOnSuccessListener(unused -> {
                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatCompletedMessage(
                                                application, null));
                                Toast.makeText(context,
                                        "Interview marked completed.",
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
                .show();
    }
}
