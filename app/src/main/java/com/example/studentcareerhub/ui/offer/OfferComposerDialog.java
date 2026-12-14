package com.example.studentcareerhub.ui.offer;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.DialogOfferComposerBinding;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dialog for employers to create or revise a written job offer.
 * Enforces required fields, expiry bounds (1..14 days, default 3), slot cap, and minor safeguards.
 */
public final class OfferComposerDialog {

    private static final Map<String, String> PAY_TYPE_LABELS = new LinkedHashMap<>();
    static {
        PAY_TYPE_LABELS.put("Hourly", AppConstants.PAY_TYPE_HOURLY);
        PAY_TYPE_LABELS.put("Daily", AppConstants.PAY_TYPE_DAILY);
        PAY_TYPE_LABELS.put("Monthly", AppConstants.PAY_TYPE_MONTHLY);
    }

    private OfferComposerDialog() {}

    public static void show(
            @NonNull Context context,
            @NonNull Application application,
            @Nullable Runnable onOfferSaved) {
        DialogOfferComposerBinding binding = DialogOfferComposerBinding.inflate(LayoutInflater.from(context));

        String[] selectedStartTime = new String[1];
        String[] selectedEndTime = new String[1];
        Date[] selectedStartDate = new Date[1];
        String[] selectedPayType = new String[]{AppConstants.PAY_TYPE_DAILY};

        List<String> payLabels = new ArrayList<>(PAY_TYPE_LABELS.keySet());
        ArrayAdapter<String> payAdapter = new ArrayAdapter<>(
                context, android.R.layout.simple_dropdown_item_1line, payLabels);
        binding.actvOfferPayType.setAdapter(payAdapter);
        binding.actvOfferPayType.setOnItemClickListener((parent, view, position, id) -> {
            String label = payLabels.get(position);
            String mapped = PAY_TYPE_LABELS.get(label);
            if (mapped != null) selectedPayType[0] = mapped;
        });

        List<Chip> dayChips = new ArrayList<>();
        for (int i = 0; i < binding.cgOfferWorkDays.getChildCount(); i++) {
            View child = binding.cgOfferWorkDays.getChildAt(i);
            if (child instanceof Chip) {
                dayChips.add((Chip) child);
            }
        }

        Runnable recalculateHours = () -> {
            List<String> days = collectSelectedDays(dayChips);
            double computed = OfferHiringPolicy.computeWeeklyHours(days, selectedStartTime[0], selectedEndTime[0]);
            if (computed > 0) {
                binding.etOfferHoursPerWeek.setText(formatNumber(computed));
            }
        };

        for (Chip chip : dayChips) {
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> recalculateHours.run());
        }

        binding.btnOfferStartTime.setOnClickListener(v -> openTimePicker(
                context,
                selectedStartTime[0],
                formatted -> {
                    selectedStartTime[0] = formatted;
                    updateTimeButton(binding.btnOfferStartTime, "Start", formatted);
                    recalculateHours.run();
                }));

        binding.btnOfferEndTime.setOnClickListener(v -> openTimePicker(
                context,
                selectedEndTime[0],
                formatted -> {
                    selectedEndTime[0] = formatted;
                    updateTimeButton(binding.btnOfferEndTime, "End", formatted);
                    recalculateHours.run();
                }));

        binding.btnOfferStartDate.setOnClickListener(v -> openDatePicker(
                context,
                selectedStartDate[0],
                pickedDate -> {
                    selectedStartDate[0] = pickedDate;
                    binding.btnOfferStartDate.setText("Start: " + DateUtil.formatDate(pickedDate));
                }));

        binding.etOfferExpiryDays.setText(String.valueOf(AppConstants.OFFER_DEFAULT_EXPIRY_DAYS));
        updateExpiryPreview(binding, AppConstants.OFFER_DEFAULT_EXPIRY_DAYS);
        binding.etOfferExpiryDays.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                int days = parseIntOrZero(s != null ? s.toString() : "");
                updateExpiryPreview(binding, days);
            }
        });

        boolean isRevision = AppConstants.STATUS_OFFERED.equals(application.status)
                && !application.isOfferExpired(new Date())
                && application.offer != null;

        if (isRevision && !TextUtils.isEmpty(application.offer.changeRequestNote)) {
            binding.cardChangeRequestBanner.setVisibility(View.VISIBLE);
            binding.tvChangeRequestNote.setText(application.offer.changeRequestNote.trim());
        }

        if (isRevision) {
            populateFromOffer(binding, application.offer, dayChips, selectedStartTime,
                    selectedEndTime, selectedStartDate, selectedPayType);
        } else {
            populateFromApplicationFallback(binding, application, dayChips, selectedStartTime,
                    selectedEndTime, selectedStartDate, selectedPayType);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(isRevision ? "Revise Written Offer" : "Send Written Offer")
                .setView(binding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(isRevision ? "Save & Resend" : "Send Offer", null)
                .create();

        if (!isRevision && !TextUtils.isEmpty(application.jobId)) {
            binding.progressOffer.setVisibility(View.VISIBLE);
            FirestoreHelper.getInstance().jobDoc(application.jobId).get()
                    .addOnSuccessListener(jobDoc -> {
                        if (isHostFinishing(context) || !dialog.isShowing()) return;
                        binding.progressOffer.setVisibility(View.GONE);
                        Job job = FirestoreHelper.safeToObject(jobDoc, Job.class);
                        if (job != null) {
                            populateFromJob(binding, job, dayChips, selectedStartTime,
                                    selectedEndTime, selectedStartDate, selectedPayType);
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (isHostFinishing(context) || !dialog.isShowing()) return;
                        binding.progressOffer.setVisibility(View.GONE);
                    });
        }

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String employerUid = AuthHelper.getCurrentUid();
            if (TextUtils.isEmpty(employerUid)) {
                Toast.makeText(context, "Please sign in again.", Toast.LENGTH_SHORT).show();
                return;
            }

            Application.Offer candidateOffer = new Application.Offer();
            candidateOffer.position = textOf(binding.etOfferPosition);
            candidateOffer.payType = selectedPayType[0];
            candidateOffer.payRate = parseDoubleOrZero(textOf(binding.etOfferPayRate));
            candidateOffer.workDays = collectSelectedDays(dayChips);
            candidateOffer.startTime = selectedStartTime[0];
            candidateOffer.endTime = selectedEndTime[0];
            candidateOffer.hoursPerWeek = parseDoubleOrZero(textOf(binding.etOfferHoursPerWeek));
            candidateOffer.responsibilities = textOf(binding.etOfferResponsibilities);
            candidateOffer.workplaceAddress = textOf(binding.etOfferAddress);
            candidateOffer.startDate = selectedStartDate[0];

            int expiryDays = parseIntOrZero(textOf(binding.etOfferExpiryDays));
            OfferHiringPolicy.ValidationOutcome validation =
                    OfferHiringPolicy.validateOfferDraft(candidateOffer, expiryDays);
            if (!validation.valid) {
                Toast.makeText(context, validation.errorMessage, Toast.LENGTH_LONG).show();
                return;
            }

            candidateOffer.expiresAt = OfferHiringPolicy.computeExpiryDate(new Date(), expiryDays);

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            binding.progressOffer.setVisibility(View.VISIBLE);

            OfferHiringService.sendOrReviseOffer(
                    application,
                    candidateOffer,
                    employerUid,
                    new OfferHiringService.OfferActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (isHostFinishing(context)) return;
                            binding.progressOffer.setVisibility(View.GONE);
                            if (dialog.isShowing()) {
                                dialog.dismiss();
                            }
                            Toast.makeText(context,
                                    isRevision ? "Offer updated and sent." : "Written offer sent.",
                                    Toast.LENGTH_SHORT).show();
                            if (onOfferSaved != null) {
                                onOfferSaved.run();
                            }
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            if (isHostFinishing(context)) return;
                            binding.progressOffer.setVisibility(View.GONE);
                            if (dialog.isShowing()) {
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            }
                            String message = exception.getMessage() != null
                                    ? exception.getMessage()
                                    : context.getString(R.string.error_generic);
                            new MaterialAlertDialogBuilder(context)
                                    .setTitle("Cannot Send Offer")
                                    .setMessage(message)
                                    .setPositiveButton(android.R.string.ok, null)
                                    .show();
                        }
                    });
        }));

        dialog.show();
    }

    private static void populateFromOffer(
            @NonNull DialogOfferComposerBinding binding,
            @NonNull Application.Offer offer,
            @NonNull List<Chip> dayChips,
            @NonNull String[] selectedStartTime,
            @NonNull String[] selectedEndTime,
            @NonNull Date[] selectedStartDate,
            @NonNull String[] selectedPayType) {
        if (!TextUtils.isEmpty(offer.position)) {
            binding.etOfferPosition.setText(offer.position);
        }
        applyPayType(binding, offer.payType, selectedPayType);
        if (offer.payRate > 0) {
            binding.etOfferPayRate.setText(formatNumber(offer.payRate));
        }
        applyWorkDays(dayChips, offer.workDays);
        selectedStartTime[0] = offer.startTime;
        selectedEndTime[0] = offer.endTime;
        updateTimeButton(binding.btnOfferStartTime, "Start", offer.startTime);
        updateTimeButton(binding.btnOfferEndTime, "End", offer.endTime);
        if (offer.hoursPerWeek > 0) {
            binding.etOfferHoursPerWeek.setText(formatNumber(offer.hoursPerWeek));
        }
        if (offer.startDate != null) {
            selectedStartDate[0] = offer.startDate;
            binding.btnOfferStartDate.setText("Start: " + DateUtil.formatDate(offer.startDate));
        }
        if (!TextUtils.isEmpty(offer.workplaceAddress)) {
            binding.etOfferAddress.setText(offer.workplaceAddress);
        }
        if (!TextUtils.isEmpty(offer.responsibilities)) {
            binding.etOfferResponsibilities.setText(offer.responsibilities);
        }
        if (offer.expiresAt != null) {
            long remainingDays = Math.round((offer.expiresAt.getTime() - System.currentTimeMillis()) / (24.0 * 60 * 60 * 1000));
            int clampedDays = (int) Math.max(1, Math.min(AppConstants.OFFER_MAX_EXPIRY_DAYS, remainingDays));
            binding.etOfferExpiryDays.setText(String.valueOf(clampedDays));
            updateExpiryPreview(binding, clampedDays);
        }
    }

    private static void populateFromApplicationFallback(
            @NonNull DialogOfferComposerBinding binding,
            @NonNull Application application,
            @NonNull List<Chip> dayChips,
            @NonNull String[] selectedStartTime,
            @NonNull String[] selectedEndTime,
            @NonNull Date[] selectedStartDate,
            @NonNull String[] selectedPayType) {
        if (!TextUtils.isEmpty(application.jobTitle)) {
            binding.etOfferPosition.setText(application.jobTitle);
        }
        applyPayType(binding, AppConstants.PAY_TYPE_DAILY, selectedPayType);
        applyWorkDays(dayChips, application.workDays);
        selectedStartTime[0] = application.startTime;
        selectedEndTime[0] = application.endTime;
        updateTimeButton(binding.btnOfferStartTime, "Start", application.startTime);
        updateTimeButton(binding.btnOfferEndTime, "End", application.endTime);
        if (application.hoursPerWeek > 0) {
            binding.etOfferHoursPerWeek.setText(formatNumber(application.hoursPerWeek));
        }
        if (application.startDate != null) {
            selectedStartDate[0] = application.startDate;
            binding.btnOfferStartDate.setText("Start: " + DateUtil.formatDate(application.startDate));
        }
    }

    private static void populateFromJob(
            @NonNull DialogOfferComposerBinding binding,
            @NonNull Job job,
            @NonNull List<Chip> dayChips,
            @NonNull String[] selectedStartTime,
            @NonNull String[] selectedEndTime,
            @NonNull Date[] selectedStartDate,
            @NonNull String[] selectedPayType) {
        if (!TextUtils.isEmpty(job.title)) {
            binding.etOfferPosition.setText(job.title);
        }
        applyPayType(binding, job.payType, selectedPayType);
        double payAmount = job.payAmount > 0 ? job.payAmount : job.salary;
        if (payAmount > 0) {
            binding.etOfferPayRate.setText(formatNumber(payAmount));
        }
        if (job.workDays != null && !job.workDays.isEmpty()) {
            applyWorkDays(dayChips, job.workDays);
        }
        if (!TextUtils.isEmpty(job.startTime)) {
            selectedStartTime[0] = job.startTime;
            updateTimeButton(binding.btnOfferStartTime, "Start", job.startTime);
        }
        if (!TextUtils.isEmpty(job.endTime)) {
            selectedEndTime[0] = job.endTime;
            updateTimeButton(binding.btnOfferEndTime, "End", job.endTime);
        }
        double weeklyHours = job.hoursPerWeek > 0
                ? job.hoursPerWeek
                : OfferHiringPolicy.computeWeeklyHours(job.workDays, job.startTime, job.endTime);
        if (weeklyHours > 0) {
            binding.etOfferHoursPerWeek.setText(formatNumber(weeklyHours));
        }
        if (job.startDate != null) {
            selectedStartDate[0] = job.startDate;
            binding.btnOfferStartDate.setText("Start: " + DateUtil.formatDate(job.startDate));
        }
        if (!TextUtils.isEmpty(job.location)) {
            binding.etOfferAddress.setText(job.location);
        }
        String responsibilitiesText = !TextUtils.isEmpty(job.responsibilities)
                ? job.responsibilities
                : job.description;
        if (!TextUtils.isEmpty(responsibilitiesText)) {
            binding.etOfferResponsibilities.setText(responsibilitiesText);
        }
    }

    private static void applyPayType(
            @NonNull DialogOfferComposerBinding binding,
            @Nullable String payType,
            @NonNull String[] selectedPayType) {
        String resolved = (payType != null && AppConstants.PAY_TYPES.contains(payType))
                ? payType
                : AppConstants.PAY_TYPE_DAILY;
        selectedPayType[0] = resolved;
        for (Map.Entry<String, String> entry : PAY_TYPE_LABELS.entrySet()) {
            if (resolved.equals(entry.getValue())) {
                binding.actvOfferPayType.setText(entry.getKey(), false);
                return;
            }
        }
    }

    private static void applyWorkDays(@NonNull List<Chip> dayChips, @Nullable List<String> rawDays) {
        Set<String> normalized = ScheduleTimeUtil.normalizeDays(rawDays);
        for (Chip chip : dayChips) {
            Object tag = chip.getTag();
            chip.setChecked(tag instanceof String && normalized.contains(tag));
        }
    }

    @NonNull
    private static List<String> collectSelectedDays(@NonNull List<Chip> dayChips) {
        List<String> days = new ArrayList<>();
        for (Chip chip : dayChips) {
            if (chip.isChecked() && chip.getTag() instanceof String) {
                days.add((String) chip.getTag());
            }
        }
        return days;
    }

    private interface TimePickedCallback {
        void onPicked(@NonNull String formattedStorageTime);
    }

    private static void openTimePicker(
            @NonNull Context context,
            @Nullable String currentStorageTime,
            @NonNull TimePickedCallback callback) {
        Integer currentMinutes = ScheduleTimeUtil.parseMinutesOfDay(currentStorageTime);
        int initialHour = currentMinutes != null ? currentMinutes / 60 : 8;
        int initialMinute = currentMinutes != null ? currentMinutes % 60 : 0;

        new TimePickerDialog(context, (view, hourOfDay, minute) -> {
            int minutesOfDay = hourOfDay * 60 + minute;
            callback.onPicked(ScheduleTimeUtil.formatStorageTime(minutesOfDay));
        }, initialHour, initialMinute, false).show();
    }

    private interface DatePickedCallback {
        void onPicked(@NonNull Date pickedDate);
    }

    private static void openDatePicker(
            @NonNull Context context,
            @Nullable Date currentDate,
            @NonNull DatePickedCallback callback) {
        Calendar calendar = Calendar.getInstance();
        if (currentDate != null) {
            calendar.setTime(currentDate);
        } else {
            calendar.add(Calendar.DAY_OF_MONTH, 7);
        }
        DatePickerDialog picker = new DatePickerDialog(
                context,
                (view, year, month, dayOfMonth) -> {
                    Calendar chosen = Calendar.getInstance();
                    chosen.set(year, month, dayOfMonth, 0, 0, 0);
                    chosen.set(Calendar.MILLISECOND, 0);
                    callback.onPicked(chosen.getTime());
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMinDate(ScheduleTimeUtil.startOfDayMillis(new Date()));
        picker.show();
    }

    private static void updateTimeButton(
            @NonNull com.google.android.material.button.MaterialButton button,
            @NonNull String prefix,
            @Nullable String storageTime) {
        Integer minutes = ScheduleTimeUtil.parseMinutesOfDay(storageTime);
        if (minutes != null) {
            button.setText(prefix + ": " + ScheduleTimeUtil.formatDisplayTime(minutes));
        } else {
            button.setText(prefix + " time");
        }
    }

    private static void updateExpiryPreview(@NonNull DialogOfferComposerBinding binding, int days) {
        if (!OfferHiringPolicy.isValidExpiryDays(days)) {
            binding.tvOfferExpiryPreview.setText(String.format(Locale.US,
                    "Enter between 1 and %d days.", AppConstants.OFFER_MAX_EXPIRY_DAYS));
            return;
        }
        Date expiryDate = OfferHiringPolicy.computeExpiryDate(new Date(), days);
        binding.tvOfferExpiryPreview.setText("Expires on " + DateUtil.formatDate(expiryDate)
                + " at " + DateUtil.getShortTime(expiryDate));
    }

    @NonNull
    private static String textOf(@Nullable com.google.android.material.textfield.TextInputEditText editText) {
        return editText != null && editText.getText() != null
                ? editText.getText().toString().trim()
                : "";
    }

    private static int parseIntOrZero(@NonNull String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static double parseDoubleOrZero(@NonNull String raw) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    @NonNull
    private static String formatNumber(double value) {
        if (Math.abs(value - Math.round(value)) < 0.05) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }

    private static boolean isHostFinishing(@NonNull Context context) {
        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            return activity.isFinishing() || activity.isDestroyed();
        }
        return false;
    }
}
