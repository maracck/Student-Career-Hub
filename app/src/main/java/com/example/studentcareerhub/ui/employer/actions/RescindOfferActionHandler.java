package com.example.studentcareerhub.ui.employer.actions;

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
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Date;

/**
 * Employer action handler (Track G): rescinds an {@code OFFERED} or {@code OFFER_ACCEPTED} offer
 * with a required reason ({@link AppConstants#STATUS_OFFER_RESCINDED}).
 */
public class RescindOfferActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Rescind offer";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        if (AppConstants.STATUS_OFFERED.equals(application.status)
                && application.isOfferExpired(new Date())) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_OFFER_RESCINDED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;

        if (AppConstants.STATUS_OFFERED.equals(application.status)
                && application.isOfferExpired(new Date())) {
            ApplicationService.getInstance().expireOfferIfPast(application);
            Toast.makeText(context, "This offer has already expired.", Toast.LENGTH_SHORT).show();
            OfferUiRefreshHelper.refreshHost(context);
            return;
        }

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Required reason (e.g., Position requirements changed)");
        reasonInput.setMinLines(2);
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Rescind Offer")
                .setMessage("Enter the reason for rescinding this offer. The applicant will be notified.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Rescind Offer", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String reason = reasonInput.getText() != null
                        ? reasonInput.getText().toString().trim() : "";
                if (reason.isEmpty()) {
                    Toast.makeText(context, "Please enter a reason for rescinding the offer.", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.dismiss();
                ApplicationService.getInstance().changeStatus(
                        application.applicationId,
                        AppConstants.STATUS_OFFER_RESCINDED,
                        AuthHelper.getCurrentUid(),
                        AppConstants.ROLE_EMPLOYER,
                        reason,
                        null,
                        new ApplicationService.StatusChangeCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(context, "Offer rescinded.", Toast.LENGTH_SHORT).show();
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
