package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track G): reopens a slot after a student resigns, is terminated,
 * or abandons work ({@code ENDED} excluding contract completion). Decrements {@code slotsFilled}
 * via transaction and returns a {@code FILLED} job to {@code ACTIVE} without admin review.
 */
public class ReopenSlotActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Reopen slot";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return OfferHiringPolicy.canReopenSlotForEndedApplication(application);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) return;

        String employerUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(employerUid)) {
            Toast.makeText(context, "Please sign in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle("Reopen This Slot")
                .setMessage("This will reduce filled slots by 1 and return a Filled job to Active (if before the deadline) without requiring admin re-approval.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Reopen Slot", (d, w) -> OfferHiringService.reopenSlot(
                        application,
                        employerUid,
                        new OfferHiringService.SlotActionCallback() {
                            @Override
                            public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                Toast.makeText(context,
                                        "Slot reopened (" + updatedSlotsFilled + " filled).",
                                        Toast.LENGTH_SHORT).show();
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
