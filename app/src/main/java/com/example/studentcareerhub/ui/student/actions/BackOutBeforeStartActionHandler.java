package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;

/**
 * Student action handler (Track G): allows a {@code HIRED} student to back out before their
 * start date with a required reason ({@code HIRED -> WITHDRAWN}), freeing the slot and
 * returning a {@code FILLED} job to {@code ACTIVE} if its deadline has not passed.
 */
public class BackOutBeforeStartActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Back out before start";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        if (!ApplicationStatusRules.canTransition(application.status, AppConstants.STATUS_WITHDRAWN, role)) {
            return false;
        }
        return OfferHiringPolicy.canBackOutBeforeStart(application, new Date());
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) return;

        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) {
            Toast.makeText(context, "Please sign in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!OfferHiringPolicy.canBackOutBeforeStart(application, new Date())) {
            OfferHiringService.syncAutomaticEmploymentTransitions(
                    application,
                    null,
                    new OfferHiringService.AutoTransitionCallback() {
                        @Override
                        public void onChanged(@NonNull String newStatus) {
                            Toast.makeText(context,
                                    "Your start date has arrived. Please use Resign instead.",
                                    Toast.LENGTH_LONG).show();
                            OfferUiRefreshHelper.refreshHost(context);
                        }

                        @Override
                        public void onNoChange() {
                            Toast.makeText(context,
                                    "Cannot back out once the start date has arrived; use Resign instead.",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
            return;
        }

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Required reason for backing out before start");
        reasonInput.setMinLines(2);
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Back Out Before Start")
                .setMessage("Backing out before your start date frees this slot for another applicant. Please explain why:")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Confirm Back Out", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String reason = reasonInput.getText() != null
                        ? reasonInput.getText().toString().trim() : "";
                if (reason.isEmpty()) {
                    Toast.makeText(context, "A reason is required to back out.", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                OfferHiringService.backOutBeforeStart(
                        application,
                        studentUid,
                        reason,
                        new OfferHiringService.SlotActionCallback() {
                            @Override
                            public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                Toast.makeText(context,
                                        "Backed out before start. The slot was freed.",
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
                        });
            });
        });

        dialog.show();
    }
}
