package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferDetailActivity;

import java.util.Date;

/**
 * Student action handler (Track G): opens {@link OfferDetailActivity} to review, accept,
 * decline, or request changes on an open unexpired offer (or inspect an accepted offer waiting
 * for employer confirmation).
 */
public class ViewOfferActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "View offer";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        if (AppConstants.STATUS_OFFERED.equals(application.status)
                && !application.isOfferExpired(new Date())) {
            return true;
        }
        return AppConstants.STATUS_OFFER_ACCEPTED.equals(application.status);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;
        OfferDetailActivity.start(context, application.applicationId);
    }
}
