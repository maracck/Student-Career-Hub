package com.example.studentcareerhub.ui.student.actions;

import android.app.Activity;
import android.content.Context;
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
import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Student action handler (Track A): withdraws an application at any stage before {@code HIRED}
 * via {@link ApplicationService} (preserving history and allowing reapplication later).
 */
public class WithdrawActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Withdraw";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        // Pre-start back-out from HIRED is handled by Track G's BackOutBeforeStartActionHandler
        if (AppConstants.STATUS_HIRED.equals(application.status)) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_WITHDRAWN, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        perform(context, application, null);
    }

    public void perform(
            @NonNull Context context,
            @NonNull Application application,
            @Nullable Runnable onWithdrawn) {
        if (application.applicationId == null) return;

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Optional reason (e.g., Schedule conflict)");
        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(context);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.withdraw)
                .setMessage(R.string.withdraw_confirm)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (d, which) -> {
                    String reason = reasonInput.getText() != null
                            ? reasonInput.getText().toString().trim() : "";
                    ApplicationService.getInstance().changeStatus(
                            application.applicationId,
                            AppConstants.STATUS_WITHDRAWN,
                            AuthHelper.getCurrentUid(),
                            AppConstants.ROLE_STUDENT,
                            reason,
                            null,
                            new ApplicationService.StatusChangeCallback() {
                                @Override
                                public void onSuccess() {
                                    Toast.makeText(context, R.string.application_withdrawn, Toast.LENGTH_SHORT).show();
                                    if (onWithdrawn != null) {
                                        onWithdrawn.run();
                                    } else if (context instanceof ApplicationDetailActivity) {
                                        ((ApplicationDetailActivity) context).refreshApplication();
                                    } else if (context instanceof Activity) {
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
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(context, R.color.error)));
        dialog.show();
    }
}
