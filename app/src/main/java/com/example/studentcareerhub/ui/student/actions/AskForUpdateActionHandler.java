package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;

/**
 * Student action handler (Track A, optional): sends a polite update nudge notification to the
 * employer after several days without status movement.
 */
public class AskForUpdateActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Ask for an update";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role)) {
            return false;
        }
        return ApplicationService.canNudgeEmployerForUpdate(application, new Date());
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (application.applicationId == null) return;

        new MaterialAlertDialogBuilder(context)
                .setTitle("Ask for an Update")
                .setMessage("Send a polite notification asking the employer for an update on your application?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Send Request", (dialog, which) ->
                        ApplicationService.getInstance().sendUpdateRequestNudge(
                                context,
                                application,
                                new ApplicationService.StatusChangeCallback() {
                                    @Override
                                    public void onSuccess() {
                                        Toast.makeText(context, "Update request sent to employer.", Toast.LENGTH_SHORT).show();
                                    }

                                    @Override
                                    public void onError(@NonNull Exception exception) {
                                        String message = exception.getMessage() != null
                                                ? exception.getMessage()
                                                : context.getString(R.string.error_generic);
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                                    }
                                }))
                .show();
    }
}
