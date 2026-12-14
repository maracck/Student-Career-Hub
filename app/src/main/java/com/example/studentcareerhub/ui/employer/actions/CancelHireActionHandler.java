package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;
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
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track G): cancels a {@code HIRED} placement before/at start
 * with a required reason from {@link AppConstants#HIRE_CANCEL_REASONS}, decrements
 * {@code slotsFilled}, and reopens a {@code FILLED} job if its deadline has not passed.
 */
public class CancelHireActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Cancel hire";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_HIRE_CANCELLED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId) || TextUtils.isEmpty(application.jobId)) return;

        String employerUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(employerUid)) {
            Toast.makeText(context, "Please sign in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);

        RadioGroup reasonGroup = new RadioGroup(context);
        for (int i = 0; i < AppConstants.HIRE_CANCEL_REASONS.size(); i++) {
            RadioButton option = new RadioButton(context);
            option.setId(i + 1);
            option.setText(AppConstants.HIRE_CANCEL_REASONS.get(i));
            reasonGroup.addView(option);
        }
        if (reasonGroup.getChildCount() > 0) {
            reasonGroup.check(1);
        }
        container.addView(reasonGroup);

        EditText noteInput = new EditText(context);
        noteInput.setHint("Additional details (required if 'Other')");
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = paddingPx / 2;
        noteInput.setLayoutParams(noteParams);
        container.addView(noteInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Cancel Hire")
                .setMessage("Cancelling this hire frees the reserved slot and reopens the job if it was Filled and still before its deadline.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Cancel Hire", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int checkedId = reasonGroup.getCheckedRadioButtonId();
                String selectedReason = "";
                if (checkedId > 0) {
                    RadioButton selected = reasonGroup.findViewById(checkedId);
                    if (selected != null && selected.getText() != null) {
                        selectedReason = selected.getText().toString().trim();
                    }
                }
                String note = noteInput.getText() != null ? noteInput.getText().toString().trim() : "";
                String finalReason;
                if ("Other".equalsIgnoreCase(selectedReason)) {
                    if (note.isEmpty()) {
                        Toast.makeText(context, "Please enter a reason when 'Other' is selected.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    finalReason = note;
                } else if (!selectedReason.isEmpty() && !note.isEmpty()) {
                    finalReason = selectedReason + " — " + note;
                } else {
                    finalReason = selectedReason;
                }

                if (finalReason.isEmpty()) {
                    Toast.makeText(context, "Please select a cancellation reason.", Toast.LENGTH_SHORT).show();
                    return;
                }

                dialog.dismiss();
                OfferHiringService.cancelHire(
                        application,
                        employerUid,
                        finalReason,
                        new OfferHiringService.SlotActionCallback() {
                            @Override
                            public void onSuccess(int updatedSlotsFilled, @NonNull String updatedJobState) {
                                Toast.makeText(context,
                                        "Hire cancelled and slot freed.", Toast.LENGTH_SHORT).show();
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
