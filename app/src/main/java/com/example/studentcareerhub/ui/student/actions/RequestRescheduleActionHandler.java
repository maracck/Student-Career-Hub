package com.example.studentcareerhub.ui.student.actions;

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
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.interview.InterviewService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.interview.StudentInterviewActivity;
import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/**
 * Track F student action handler: lets a student request a reschedule with
 * preferred times/reason
 * on the active interview round.
 */
public class RequestRescheduleActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Request reschedule";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        if (!AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
            return false;
        }
        return !ApplicationStatusRules.isFinalStatus(application.status);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }
        InterviewService.loadRounds(application.applicationId, new InterviewService.RoundsCallback() {
            @Override
            public void onLoaded(@NonNull List<Interview> interviews) {
                Interview targetRound = InterviewService.findLatestActiveRound(interviews);
                if (targetRound == null && !interviews.isEmpty()) {
                    targetRound = interviews.get(interviews.size() - 1);
                }
                if (targetRound == null) {
                    Toast.makeText(context,
                            "No interview round is ready to reschedule yet.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                showRescheduleDialog(context, application, targetRound);
            }

            @Override
            public void onError(@NonNull Exception exception) {
                Toast.makeText(context,
                        exception.getMessage() != null
                                ? exception.getMessage()
                                : context.getString(R.string.error_generic),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showRescheduleDialog(
            @NonNull Context context,
            @NonNull Application application,
            @NonNull Interview targetRound) {
        EditText noteInput = new EditText(context);
        noteInput.setHint("Explain the conflict and list times you are available");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(noteInput);

        new MaterialAlertDialogBuilder(context)
                .setTitle("Request Reschedule — Round " + targetRound.roundNumber)
                .setMessage("Share your reason and preferred days/times with the employer.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Send Request", (dialog, which) -> {
                    String rescheduleNote = noteInput.getText() != null
                            ? noteInput.getText().toString().trim()
                            : "";
                    if (TextUtils.isEmpty(rescheduleNote)) {
                        Toast.makeText(context,
                                "Please enter your preferred dates or reason.",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    InterviewService.requestReschedule(
                            context,
                            application,
                            targetRound,
                            rescheduleNote,
                            new InterviewService.ActionCallback() {
                                @Override
                                public void onSuccess() {
                                    Toast.makeText(context,
                                            "Reschedule request sent to employer.",
                                            Toast.LENGTH_SHORT).show();
                                    if (context instanceof StudentInterviewActivity) {
                                        ((StudentInterviewActivity) context).refreshInterviewScreen();
                                    } else if (context instanceof ApplicationDetailActivity) {
                                        ((ApplicationDetailActivity) context).refreshApplication();
                                    } else if (context instanceof Activity) {
                                        ((Activity) context).recreate();
                                    }
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    Toast.makeText(context,
                                            exception.getMessage() != null
                                                    ? exception.getMessage()
                                                    : context.getString(R.string.error_generic),
                                            Toast.LENGTH_SHORT).show();
                                }
                            });
                })
                .show();
    }
}
