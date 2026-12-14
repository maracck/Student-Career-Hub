package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferDetailActivity;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track G): confirms an accepted offer ({@code OFFER_ACCEPTED -> HIRED}),
 * increments {@code slotsFilled} atomically, saves the read-only offer confirmation record,
 * and closes the job & remaining open applications if all slots are now filled.
 */
public class ConfirmHireActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Confirm hire";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_HIRED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) return;

        String employerUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(employerUid)) {
            Toast.makeText(context, "Please sign in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        StringBuilder summary = new StringBuilder("Confirming this hire reserves a job slot and saves a permanent Offer Confirmation Record.");
        if (application.offer != null) {
            if (!TextUtils.isEmpty(application.offer.position)) {
                summary.append("\n\nPosition: ").append(application.offer.position);
            }
            summary.append("\nPay: ").append(
                    OfferHiringPolicy.formatPay(application.offer.payType, application.offer.payRate));
            summary.append("\nSchedule: ").append(
                    OfferHiringPolicy.formatScheduleSummary(
                            application.offer.workDays,
                            application.offer.startTime,
                            application.offer.endTime,
                            application.offer.hoursPerWeek));
            if (application.offer.studentAcceptedAt != null) {
                summary.append("\nStudent accepted: ")
                        .append(DateUtil.formatDate(application.offer.studentAcceptedAt));
            }
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle("Confirm Hire")
                .setMessage(summary.toString())
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton("View offer", (d, w) ->
                        OfferDetailActivity.start(context, application.applicationId))
                .setPositiveButton("Confirm Hire", (d, w) -> OfferHiringService.confirmHire(
                        application,
                        employerUid,
                        new OfferHiringService.ConfirmHireCallback() {
                            @Override
                            public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                String message = AppConstants.JOB_STATE_FILLED.equals(updatedJobState)
                                        ? "Hire confirmed! All slots are now filled and remaining open offers/applications were closed."
                                        : "Hire confirmed and Offer Confirmation Record saved.";
                                Toast.makeText(context, message, Toast.LENGTH_LONG).show();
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
