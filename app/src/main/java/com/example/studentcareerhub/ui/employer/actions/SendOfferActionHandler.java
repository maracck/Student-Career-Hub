package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferComposerDialog;
import com.example.studentcareerhub.ui.offer.OfferDetailActivity;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;

import java.util.Date;

/**
 * Employer action handler (Track G): opens the offer composer to send a new written offer,
 * or opens {@link OfferDetailActivity} to view/revise an open offer, review an accepted offer,
 * or inspect a read-only offer confirmation record.
 */
public class SendOfferActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Send / View offer";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        if (ApplicationStatusRules.canTransition(application.status, AppConstants.STATUS_OFFERED, role)) {
            return true;
        }
        if (AppConstants.STATUS_OFFERED.equals(application.status)
                && !application.isOfferExpired(new Date())) {
            return true;
        }
        if (AppConstants.STATUS_OFFER_ACCEPTED.equals(application.status)) {
            return true;
        }
        return OfferHiringPolicy.hasOfferConfirmationRecord(application);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;

        if (ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_OFFERED, AppConstants.ROLE_EMPLOYER)) {
            OfferComposerDialog.show(context, application, () -> OfferUiRefreshHelper.refreshHost(context));
            return;
        }

        if (AppConstants.STATUS_OFFERED.equals(application.status)
                && application.isOfferExpired(new Date())) {
            ApplicationService.getInstance().expireOfferIfPast(application, new ApplicationService.StatusChangeCallback() {
                @Override
                public void onSuccess() {
                    Toast.makeText(context, "This offer has already expired.", Toast.LENGTH_SHORT).show();
                    OfferUiRefreshHelper.refreshHost(context);
                }

                @Override
                public void onError(@NonNull Exception exception) {
                    Toast.makeText(context, "This offer has already expired.", Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }

        OfferDetailActivity.start(context, application.applicationId);
    }
}
