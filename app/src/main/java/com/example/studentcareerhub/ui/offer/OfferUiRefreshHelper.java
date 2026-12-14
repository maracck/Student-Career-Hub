package com.example.studentcareerhub.ui.offer;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;

/**
 * Shared UI refresh helper for Track G action handlers across {@link OfferDetailActivity},
 * {@link ApplicationDetailActivity}, and {@code ApplicantsActivity}.
 */
public final class OfferUiRefreshHelper {

    private OfferUiRefreshHelper() {}

    public static void refreshHost(@NonNull Context context) {
        if (context instanceof OfferDetailActivity) {
            ((OfferDetailActivity) context).loadOffer();
        } else if (context instanceof ApplicationDetailActivity) {
            ((ApplicationDetailActivity) context).refreshApplication();
        } else if (context instanceof Activity) {
            ((Activity) context).recreate();
        }
    }
}
