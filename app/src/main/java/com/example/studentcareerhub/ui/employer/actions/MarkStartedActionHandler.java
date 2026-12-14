package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track G): marks a {@code HIRED} applicant as {@code ACTIVE}
 * (working) when they begin work.
 */
public class MarkStartedActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Mark started";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_ACTIVE, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;

        new MaterialAlertDialogBuilder(context)
                .setTitle("Mark Employment Started")
                .setMessage("Mark this hire as Active (started work)?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Mark Started", (d, w) ->
                        ApplicationService.getInstance().changeStatus(
                                application.applicationId,
                                AppConstants.STATUS_ACTIVE,
                                AuthHelper.getCurrentUid(),
                                AppConstants.ROLE_EMPLOYER,
                                "Student started work",
                                null,
                                new ApplicationService.StatusChangeCallback() {
                                    @Override
                                    public void onSuccess() {
                                        Toast.makeText(context, "Marked as working (Active).", Toast.LENGTH_SHORT).show();
                                        OfferUiRefreshHelper.refreshHost(context);
                                    }

                                    @Override
                                    public void onError(@NonNull Exception exception) {
                                        String message = exception.getMessage() != null
                                                ? exception.getMessage()
                                                : context.getString(R.string.error_generic);
                                        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
                                    }
                                }))
                .show();
    }
}
