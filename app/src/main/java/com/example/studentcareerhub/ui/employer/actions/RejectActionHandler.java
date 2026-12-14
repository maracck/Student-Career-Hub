package com.example.studentcareerhub.ui.employer.actions;

import android.app.Activity;
import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track A): rejects an application with a required reason from
 * {@link AppConstants#REJECTION_REASONS} and an optional note, stored on {@link Application#rejectionReason}.
 */
public class RejectActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Reject";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_REJECTED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (application.applicationId == null) return;

        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);

        RadioGroup reasonGroup = new RadioGroup(context);
        for (int i = 0; i < AppConstants.REJECTION_REASONS.size(); i++) {
            RadioButton option = new RadioButton(context);
            option.setId(i + 1);
            option.setText(AppConstants.REJECTION_REASONS.get(i));
            reasonGroup.addView(option);
        }
        if (reasonGroup.getChildCount() > 0) {
            reasonGroup.check(1);
        }
        container.addView(reasonGroup);

        EditText noteInput = new EditText(context);
        noteInput.setHint("Optional additional note");
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = paddingPx / 2;
        noteInput.setLayoutParams(noteParams);
        container.addView(noteInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Reject Applicant")
                .setMessage("Select a reason (stored on the application and shared with the applicant):")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Reject", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int checkedId = reasonGroup.getCheckedRadioButtonId();
                String selectedReason = "";
                if (checkedId > 0) {
                    RadioButton selectedButton = reasonGroup.findViewById(checkedId);
                    if (selectedButton != null && selectedButton.getText() != null) {
                        selectedReason = selectedButton.getText().toString().trim();
                    }
                }
                String note = noteInput.getText() != null
                        ? noteInput.getText().toString().trim() : "";

                String finalReason;
                if ("Other".equalsIgnoreCase(selectedReason)) {
                    finalReason = !note.isEmpty() ? note : "Other";
                } else if (!selectedReason.isEmpty() && !note.isEmpty()) {
                    finalReason = selectedReason + " — " + note;
                } else {
                    finalReason = !selectedReason.isEmpty() ? selectedReason : note;
                }

                if (finalReason.isEmpty()) {
                    Toast.makeText(context, "Please select or enter a rejection reason.", Toast.LENGTH_SHORT).show();
                    return;
                }

                dialog.dismiss();
                ApplicationService.getInstance().changeStatus(
                        application.applicationId,
                        AppConstants.STATUS_REJECTED,
                        AuthHelper.getCurrentUid(),
                        AppConstants.ROLE_EMPLOYER,
                        finalReason,
                        null,
                        new ApplicationService.StatusChangeCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(context, "Applicant rejected.", Toast.LENGTH_SHORT).show();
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
            });
        });

        dialog.show();
    }
}
