package com.example.studentcareerhub.ui.student.actions;

import android.app.DatePickerDialog;
import android.content.Context;
import android.text.TextUtils;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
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
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.offer.OfferUiRefreshHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Student action handler (Track G): submits a resignation for an {@code ACTIVE} hire
 * with an effective date ({@code ACTIVE -> ENDED}).
 */
public class ResignActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Resign";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        return ApplicationStatusRules.canTransition(
                application.status, AppConstants.STATUS_ENDED, role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) return;

        Calendar defaultCalendar = Calendar.getInstance();
        defaultCalendar.add(Calendar.DAY_OF_MONTH, 30);
        defaultCalendar.set(Calendar.HOUR_OF_DAY, 0);
        defaultCalendar.set(Calendar.MINUTE, 0);
        defaultCalendar.set(Calendar.SECOND, 0);
        defaultCalendar.set(Calendar.MILLISECOND, 0);
        Date[] selectedEffectiveDate = new Date[]{defaultCalendar.getTime()};

        int paddingPx = (int) (16 * context.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);

        TextView tvNotice = new TextView(context);
        tvNotice.setText("Labor Code reminder: employees generally give 30 days' advance notice (confirm notice rules with DOLE).");
        tvNotice.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvNotice.setTextSize(13f);
        container.addView(tvNotice);

        MaterialButton btnEffectiveDate = new MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnEffectiveDate.setText("Effective date: " + DateUtil.formatDate(selectedEffectiveDate[0]));
        LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dateParams.topMargin = paddingPx / 2;
        btnEffectiveDate.setLayoutParams(dateParams);
        btnEffectiveDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            cal.setTime(selectedEffectiveDate[0]);
            DatePickerDialog picker = new DatePickerDialog(
                    context,
                    (view, year, month, dayOfMonth) -> {
                        Calendar chosen = Calendar.getInstance();
                        chosen.set(year, month, dayOfMonth, 0, 0, 0);
                        chosen.set(Calendar.MILLISECOND, 0);
                        selectedEffectiveDate[0] = chosen.getTime();
                        btnEffectiveDate.setText("Effective date: " + DateUtil.formatDate(selectedEffectiveDate[0]));
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMinDate(ScheduleTimeUtil.startOfDayMillis(new Date()));
            picker.show();
        });
        container.addView(btnEffectiveDate);

        EditText reasonInput = new EditText(context);
        reasonInput.setHint("Optional note (e.g., School schedule change)");
        reasonInput.setMinLines(2);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = paddingPx / 2;
        reasonInput.setLayoutParams(noteParams);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle("Submit Resignation")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Submit Resignation", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
                    ContextCompat.getColor(context, R.color.error));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Date effectiveDate = selectedEffectiveDate[0];
                if (effectiveDate == null) {
                    Toast.makeText(context, "Select an effective date.", Toast.LENGTH_SHORT).show();
                    return;
                }
                String note = reasonInput.getText() != null
                        ? reasonInput.getText().toString().trim() : "";
                String formattedReason = AppConstants.END_REASON_RESIGNED
                        + " (effective " + DateUtil.formatDate(effectiveDate) + ")"
                        + (note.isEmpty() ? "" : ": " + note);

                Map<String, Object> extraUpdates = new HashMap<>();
                extraUpdates.put("resignationEffectiveDate", effectiveDate);

                dialog.dismiss();
                ApplicationService.getInstance().changeStatus(
                        application.applicationId,
                        AppConstants.STATUS_ENDED,
                        AuthHelper.getCurrentUid(),
                        AppConstants.ROLE_STUDENT,
                        formattedReason,
                        extraUpdates,
                        new ApplicationService.StatusChangeCallback() {
                            @Override
                            public void onSuccess() {
                                Toast.makeText(context, "Resignation submitted.", Toast.LENGTH_SHORT).show();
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
