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

import java.util.HashMap;
import java.util.Map;

/**
 * Track F employer action handler: cancels an active interview and returns the application to
 * {@link AppConstants#STATUS_SHORTLISTED} via {@link ApplicationService}.
 */
public class CancelInterviewActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Cancel interview";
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
                AppConstants.STATUS_SHORTLISTED,
                role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Optional cancellation note for the applicant");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        new MaterialAlertDialogBuilder(context)
                .setTitle("Cancel Interview")
                .setMessage("Cancel the scheduled interview and move this applicant back to Shortlisted?")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Cancel Interview", (dialog, which) -> {
                    String cancelReason = reasonInput.getText() != null
                            ? reasonInput.getText().toString().trim() : "";

                    InterviewReminderScheduler.cancelAllRemindersForApplication(
                            context, application.applicationId);

                    InterviewService.markActiveRoundsStatus(
                                    application.applicationId,
                                    Interview.STATUS_CANCELLED,
                                    null,
                                    cancelReason)
                            .continueWithTask(roundTask -> {
                                Map<String, Object> extraUpdates = new HashMap<>();
                                extraUpdates.put("interviewDate", null);
                                return ApplicationService.getInstance().changeStatus(
                                        application.applicationId,
                                        AppConstants.STATUS_SHORTLISTED,
                                        AuthHelper.getCurrentUid(),
                                        AppConstants.ROLE_EMPLOYER,
                                        cancelReason,
                                        extraUpdates,
                                        null);
                            })
                            .addOnSuccessListener(unused -> {
                                ConversationHelper.autoPostInterviewMessage(
                                        application,
                                        InterviewMessageFormatter.formatCancelledMessage(
                                                application, null, cancelReason));
                                Toast.makeText(context,
                                        "Interview cancelled. Applicant moved back to Shortlisted.",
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
