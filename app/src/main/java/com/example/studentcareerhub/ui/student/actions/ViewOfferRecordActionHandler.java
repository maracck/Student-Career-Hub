package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferDetailActivity;

/**
 * Action handler (Track G): opens {@link OfferDetailActivity} in read-only mode to inspect
 * the saved Offer Confirmation Record (final terms + both confirmation timestamps).
 */
public class ViewOfferRecordActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "View offer record";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (application == null) {
            return false;
        }
        if (!AppConstants.ROLE_STUDENT.equals(role) && !AppConstants.ROLE_EMPLOYER.equals(role)) {
            return false;
        }
        return OfferHiringPolicy.hasOfferConfirmationRecord(application);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;
        OfferDetailActivity.start(context, application.applicationId);
    }
}
