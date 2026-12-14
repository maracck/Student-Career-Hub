package com.example.studentcareerhub.ui.employer.actions;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track A): moves an application to {@link AppConstants#STATUS_SHORTLISTED}.
 */
public class ShortlistActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Shortlist";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        String status = application.status;
        if (!AppConstants.STATUS_PENDING.equals(status)
                && !AppConstants.STATUS_UNDER_REVIEW.equals(status)
                && !AppConstants.STATUS_ON_HOLD.equals(status)) {
            return false;
        }
        return ApplicationStatusRules.canTransition(status, AppConstants.STATUS_SHORTLISTED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (application.applicationId == null) return;
        new MaterialAlertDialogBuilder(context)
                .setTitle("Shortlist Applicant")
                .setMessage("Move this applicant to Shortlisted and notify them?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Shortlist", (dialog, which) ->
                        ApplicationService.getInstance().changeStatus(
                                application.applicationId,
                                AppConstants.STATUS_SHORTLISTED,
                                AuthHelper.getCurrentUid(),
                                AppConstants.ROLE_EMPLOYER,
                                null,
                                null,
                                new ApplicationService.StatusChangeCallback() {
                                    @Override
                                    public void onSuccess() {
                                        Toast.makeText(context, "Applicant shortlisted.", Toast.LENGTH_SHORT).show();
                                        if (context instanceof Activity) {
                                            ((Activity) context).recreate();
                                        }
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
