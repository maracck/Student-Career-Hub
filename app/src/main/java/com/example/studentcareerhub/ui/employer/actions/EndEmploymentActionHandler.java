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
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Employer action handler (Track G): ends an {@code ACTIVE} employment placement
 * (terminated with required reason, abandoned work, or contract completed).
 * Termination and abandonment allow the employer to subsequently use {@link ReopenSlotActionHandler}.
 */
public class EndEmploymentActionHandler implements ApplicationActionHandler {

    private static final int OPTION_TERMINATED = 1;
    private static final int OPTION_ABANDONED = 2;
    private static final int OPTION_COMPLETED = 3;

    @NonNull
    @Override
    public String label() {
        return "End employment";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_ENDED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;

        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);

        RadioGroup reasonGroup = new RadioGroup(context);

        RadioButton terminatedBtn = new RadioButton(context);
        terminatedBtn.setId(OPTION_TERMINATED);
        terminatedBtn.setText("Terminated (reason required)");
        reasonGroup.addView(terminatedBtn);

        RadioButton abandonedBtn = new RadioButton(context);
        abandonedBtn.setId(OPTION_ABANDONED);
        abandonedBtn.setText("Abandoned work");
        reasonGroup.addView(abandonedBtn);

        RadioButton completedBtn = new RadioButton(context);
        completedBtn.setId(OPTION_COMPLETED);
        completedBtn.setText("Contract completed (slot not reopened)");
        reasonGroup.addView(completedBtn);

        reasonGroup.check(OPTION_TERMINATED);
        container.addView(reasonGroup);

        EditText noteInput = new EditText(context);
        noteInput.setHint("Reason / details");
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = paddingPx / 2;
        noteInput.setLayoutParams(noteParams);
        container.addView(noteInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("End Employment")
                .setMessage("Choose how this employment is ending. After termination or abandonment, you may reopen the slot if needed.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("End Employment", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int checkedId = reasonGroup.getCheckedRadioButtonId();
                String note = noteInput.getText() != null ? noteInput.getText().toString().trim() : "";

                String reasonCode;
                if (checkedId == OPTION_TERMINATED) {
                    if (note.isEmpty()) {
                        Toast.makeText(context, "Please enter a termination reason.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    reasonCode = AppConstants.END_REASON_TERMINATED;
                } else if (checkedId == OPTION_ABANDONED) {
                    reasonCode = AppConstants.END_REASON_ABANDONED_WORK;
                } else {
                    reasonCode = AppConstants.END_REASON_CONTRACT_COMPLETED;
                }

                String finalReason = note.isEmpty() ? reasonCode : reasonCode + ": " + note;
                dialog.dismiss();

                ApplicationService.getInstance().changeStatus(
                        application.applicationId,
                        AppConstants.STATUS_ENDED,
                        AuthHelper.getCurrentUid(),
                        AppConstants.ROLE_EMPLOYER,
                        finalReason,
                        null,
                        new ApplicationService.StatusChangeCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(context, "Employment marked as ended.", Toast.LENGTH_SHORT).show();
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
