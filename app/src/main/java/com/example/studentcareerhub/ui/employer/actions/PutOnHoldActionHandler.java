package com.example.studentcareerhub.ui.employer.actions;

import android.app.Activity;
import android.content.Context;
import android.widget.EditText;
import android.widget.FrameLayout;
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
 * Employer action handler (Track A): moves an application to {@link AppConstants#STATUS_ON_HOLD}.
 */
public class PutOnHoldActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Put on hold";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_ON_HOLD, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (application.applicationId == null) return;

        EditText noteInput = new EditText(context);
        noteInput.setHint("Optional note (e.g., Talent pool for next opening)");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(noteInput);

        new MaterialAlertDialogBuilder(context)
                .setTitle("Put Applicant on Hold")
                .setMessage("Place this applicant on hold? You can shortlist them again later.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Put on hold", (dialog, which) -> {
                    String note = noteInput.getText() != null
                            ? noteInput.getText().toString().trim() : "";
                    ApplicationService.getInstance().changeStatus(
                            application.applicationId,
                            AppConstants.STATUS_ON_HOLD,
                            AuthHelper.getCurrentUid(),
                            AppConstants.ROLE_EMPLOYER,
                            note,
                            null,
                            new ApplicationService.StatusChangeCallback() {
                                @Override
                                public void onSuccess() {
                                    Toast.makeText(context, "Applicant placed on hold.", Toast.LENGTH_SHORT).show();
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
                            });
                })
                .show();
    }
}
