package com.example.studentcareerhub.ui.employer;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.databinding.ActivityCreateJobBinding;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shared UI controller for {@link CreateJobActivity} and {@link EditJobActivity}.
 * Manages job type branching (paid vs OJT vs SPES), minor/hazardous age locking via
 * {@link MinorSafeguardChecker}, regional minimum wage warnings, SPES working-day checks,
 * date/time pickers, and optional screening questions.
 */
public final class JobFormController {

    private static final String[] DAY_LABELS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    private final AppCompatActivity activity;
    private final ActivityCreateJobBinding binding;

    private String selectedJobType = AppConstants.JOB_TYPE_PART_TIME;
    private String selectedPayType = AppConstants.PAY_TYPE_DAILY;
    private String selectedRegion = AppConstants.DEFAULT_REGION;
    private String startTimeStorage = "";
    private String endTimeStorage = "";
    @Nullable private Date deadlineDate;
    @Nullable private Date startDate;
    @Nullable private Date endDate;
    private double selectedLatitude = AppConstants.DEFAULT_LAT;
    private double selectedLongitude = AppConstants.DEFAULT_LNG;

    private boolean isPopulating = false;
    private boolean isUpdatingHoursAuto = false;
    private boolean wasAdultLocked = false;
    private String preLockMinimumAgeText = String.valueOf(AppConstants.MINIMUM_WORKING_AGE);

    public JobFormController(
            @NonNull AppCompatActivity activity,
            @NonNull ActivityCreateJobBinding binding) {
        this.activity = activity;
        this.binding = binding;
    }

    public void initialize(@NonNull Runnable onPickLocationClick) {
        setupDropdowns();
        setupWorkDayChips();
        setupPickers(onPickLocationClick);
        setupReactiveListeners();
        applyDefaults();
        updateJobTypeSections();
        recalculateSafeguardsAndWarnings();
    }

    private void setupDropdowns() {
        ArrayAdapter<String> jobTypeAdapter = new ArrayAdapter<>(
                activity, android.R.layout.simple_dropdown_item_1line, JobPostingRules.JOB_TYPE_LABELS);
        binding.actvJobType.setAdapter(jobTypeAdapter);

        ArrayAdapter<String> categoryAdapter = new ArrayAdapter<>(
                activity, android.R.layout.simple_dropdown_item_1line, AppConstants.JOB_CATEGORIES);
        binding.actvCategory.setAdapter(categoryAdapter);

        ArrayAdapter<String> payTypeAdapter = new ArrayAdapter<>(
                activity, android.R.layout.simple_dropdown_item_1line, JobPostingRules.PAY_TYPE_LABELS);
        binding.actvPayType.setAdapter(payTypeAdapter);

        ArrayAdapter<String> regionAdapter = new ArrayAdapter<>(
                activity, android.R.layout.simple_dropdown_item_1line, AppConstants.PH_REGIONS);
        binding.actvRegion.setAdapter(regionAdapter);
    }

    private void setupWorkDayChips() {
        binding.cgWorkDays.removeAllViews();
        List<String> dayCodes = ScheduleTimeUtil.DAY_CODES;
        for (int index = 0; index < dayCodes.size(); index++) {
            String dayCode = dayCodes.get(index);
            String dayLabel = DAY_LABELS[index];
            Chip dayChip = new Chip(activity);
            dayChip.setTag(dayCode);
            dayChip.setText(dayLabel);
            dayChip.setCheckable(true);
            dayChip.setCheckedIconVisible(true);
            dayChip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!isPopulating) {
                    autoUpdateHoursPerWeek();
                    recalculateSafeguardsAndWarnings();
                }
            });
            binding.cgWorkDays.addView(dayChip);
        }
    }

    private void setupPickers(@NonNull Runnable onPickLocationClick) {
        binding.etStartTime.setOnClickListener(view -> showTimePicker(true));
        binding.etEndTime.setOnClickListener(view -> showTimePicker(false));

        binding.etDeadline.setOnClickListener(view -> showDatePicker(DateField.DEADLINE));
        binding.btnClearDeadline.setOnClickListener(view -> setDeadlineDate(null));

        binding.etStartDate.setOnClickListener(view -> showDatePicker(DateField.START));
        binding.btnClearStartDate.setOnClickListener(view -> setStartDate(null));

        binding.etEndDate.setOnClickListener(view -> showDatePicker(DateField.END));
        binding.btnClearEndDate.setOnClickListener(view -> setEndDate(null));

        binding.btnPickLocation.setOnClickListener(view -> onPickLocationClick.run());
        binding.btnAddScreeningQuestion.setOnClickListener(view -> addScreeningQuestionRow(null));
    }

    private void setupReactiveListeners() {
        binding.actvJobType.setOnItemClickListener((parent, view, position, id) -> {
            String chosenLabel = (String) parent.getItemAtPosition(position);
            selectedJobType = JobPostingRules.labelToJobType(chosenLabel);
            binding.tilJobType.setError(null);
            if (JobPostingRules.isSpesJobType(selectedJobType)
                    && TextUtils.isEmpty(getTrimmedText(binding.etMaximumAge.getText()))) {
                binding.etMaximumAge.setText(String.valueOf(AppConstants.SPES_MAXIMUM_AGE));
            }
            updateJobTypeSections();
            recalculateSafeguardsAndWarnings();
        });

        binding.actvPayType.setOnItemClickListener((parent, view, position, id) -> {
            String chosenLabel = (String) parent.getItemAtPosition(position);
            selectedPayType = JobPostingRules.labelToPayType(chosenLabel);
            binding.tilPayType.setError(null);
            recalculateSafeguardsAndWarnings();
        });

        binding.actvRegion.setOnItemClickListener((parent, view, position, id) -> {
            selectedRegion = (String) parent.getItemAtPosition(position);
            binding.tilRegion.setError(null);
            recalculateSafeguardsAndWarnings();
        });

        binding.cbIsHazardous.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!isPopulating) {
                recalculateSafeguardsAndWarnings();
            }
        });

        TextWatcher wageWatcher = new SimpleAfterTextWatcher(() -> {
            if (!isPopulating) {
                recalculateSafeguardsAndWarnings();
            }
        });
        binding.etPayAmount.addTextChangedListener(wageWatcher);

        TextWatcher hoursWatcher = new SimpleAfterTextWatcher(() -> {
            if (!isPopulating && !isUpdatingHoursAuto) {
                recalculateSafeguardsAndWarnings();
            }
        });
        binding.etHoursPerWeek.addTextChangedListener(hoursWatcher);
    }

    private void applyDefaults() {
        isPopulating = true;
        selectedJobType = AppConstants.JOB_TYPE_PART_TIME;
        selectedPayType = AppConstants.PAY_TYPE_DAILY;
        selectedRegion = AppConstants.DEFAULT_REGION;
        binding.actvJobType.setText(JobPostingRules.jobTypeToLabel(selectedJobType), false);
        binding.actvPayType.setText(JobPostingRules.payTypeToLabel(selectedPayType), false);
        binding.actvRegion.setText(selectedRegion, false);
        binding.etSlotsNeeded.setText("1");
        binding.etMinimumAge.setText(String.valueOf(AppConstants.MINIMUM_WORKING_AGE));
        binding.tvSpesNotice.setText(MinorSafeguardChecker.SPES_OTHER_CONDITIONS_NOTICE);
        isPopulating = false;
    }

    public void populateFromJob(@NonNull Job job) {
        isPopulating = true;

        binding.etJobTitle.setText(job.title != null ? job.title : "");
        selectedJobType = !TextUtils.isEmpty(job.jobType) ? job.jobType : AppConstants.JOB_TYPE_PART_TIME;
        binding.actvJobType.setText(JobPostingRules.jobTypeToLabel(selectedJobType), false);

        if (!TextUtils.isEmpty(job.category)) {
            binding.actvCategory.setText(job.category, false);
        }

        int slots = job.slotsNeeded > 0 ? job.slotsNeeded : 1;
        binding.etSlotsNeeded.setText(String.valueOf(slots));

        selectedPayType = !TextUtils.isEmpty(job.payType) ? job.payType : AppConstants.PAY_TYPE_DAILY;
        binding.actvPayType.setText(JobPostingRules.payTypeToLabel(selectedPayType), false);

        double effectivePay = job.payAmount > 0 ? job.payAmount : job.salary;
        if (effectivePay > 0) {
            if (effectivePay == Math.floor(effectivePay)) {
                binding.etPayAmount.setText(String.format(Locale.US, "%.0f", effectivePay));
            } else {
                binding.etPayAmount.setText(String.valueOf(effectivePay));
            }
        } else {
            binding.etPayAmount.setText("");
        }

        selectedRegion = !TextUtils.isEmpty(job.region) ? job.region : AppConstants.DEFAULT_REGION;
        binding.actvRegion.setText(selectedRegion, false);

        binding.cbSchoolEndorsement.setChecked(job.schoolEndorsementRequired);

        binding.etDescription.setText(job.description != null ? job.description : "");
        binding.etResponsibilities.setText(job.responsibilities != null ? job.responsibilities : "");
        binding.etQualifications.setText(job.qualifications != null ? job.qualifications : "");

        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(job.workDays);
        for (int index = 0; index < binding.cgWorkDays.getChildCount(); index++) {
            View child = binding.cgWorkDays.getChildAt(index);
            if (child instanceof Chip) {
                Chip dayChip = (Chip) child;
                String code = String.valueOf(dayChip.getTag());
                dayChip.setChecked(normalizedDays.contains(code));
            }
        }

        setTimeValue(true, job.startTime);
        setTimeValue(false, job.endTime);

        if (job.hoursPerWeek > 0) {
            binding.etHoursPerWeek.setText(formatNumber(job.hoursPerWeek));
        } else {
            binding.etHoursPerWeek.setText("");
        }

        setDeadlineDate(job.applicationDeadline);
        setStartDate(job.startDate);
        setEndDate(job.endDate);

        binding.cbIsHazardous.setChecked(job.isHazardous);
        int minAge = job.minimumAge >= AppConstants.MINIMUM_WORKING_AGE
                ? job.minimumAge
                : AppConstants.MINIMUM_WORKING_AGE;
        preLockMinimumAgeText = String.valueOf(minAge);
        binding.etMinimumAge.setText(preLockMinimumAgeText);

        if (job.maximumAge != null && job.maximumAge > 0) {
            binding.etMaximumAge.setText(String.valueOf(job.maximumAge));
        } else if (JobPostingRules.isSpesJobType(selectedJobType)) {
            binding.etMaximumAge.setText(String.valueOf(AppConstants.SPES_MAXIMUM_AGE));
        } else {
            binding.etMaximumAge.setText("");
        }

        binding.etLocation.setText(job.location != null ? job.location : "");
        if (job.latitude != 0.0 || job.longitude != 0.0) {
            selectedLatitude = job.latitude;
            selectedLongitude = job.longitude;
        }

        binding.layoutScreeningQuestions.removeAllViews();
        if (job.screeningQuestions != null) {
            for (Job.ScreeningQuestion question : job.screeningQuestions) {
                addScreeningQuestionRow(question);
            }
        }

        isPopulating = false;
        updateJobTypeSections();
        recalculateSafeguardsAndWarnings();
    }

    public void onMapLocationSelected(double latitude, double longitude, @Nullable String address) {
        selectedLatitude = latitude;
        selectedLongitude = longitude;
        if (!TextUtils.isEmpty(address)) {
            binding.etLocation.setText(address);
            binding.tilLocation.setError(null);
        }
    }

    public double getSelectedLatitude() {
        return selectedLatitude;
    }

    public double getSelectedLongitude() {
        return selectedLongitude;
    }

    @NonNull
    public JobPostingRules.JobFormInput collectInput() {
        JobPostingRules.JobFormInput input = new JobPostingRules.JobFormInput();
        input.title = getTrimmedText(binding.etJobTitle.getText());
        input.category = getTrimmedText(binding.actvCategory.getText());
        input.jobType = selectedJobType;
        input.payType = selectedPayType;
        input.payAmount = parseDoubleOrNull(getTrimmedText(binding.etPayAmount.getText()));
        input.region = selectedRegion;
        input.schoolEndorsementRequired = binding.cbSchoolEndorsement.isChecked();
        input.description = getTrimmedText(binding.etDescription.getText());
        input.responsibilities = getTrimmedText(binding.etResponsibilities.getText());
        input.qualifications = getTrimmedText(binding.etQualifications.getText());
        input.workDays = getSelectedWorkDays();
        input.startTime = startTimeStorage;
        input.endTime = endTimeStorage;
        input.hoursPerWeek = parseDoubleOrNull(getTrimmedText(binding.etHoursPerWeek.getText()));
        input.applicationDeadline = deadlineDate;
        input.startDate = startDate;
        input.endDate = endDate;
        input.isHazardous = binding.cbIsHazardous.isChecked();
        input.minimumAge = parseIntOrNull(getTrimmedText(binding.etMinimumAge.getText()));
        input.maximumAge = JobPostingRules.isSpesJobType(selectedJobType)
                ? parseIntOrNull(getTrimmedText(binding.etMaximumAge.getText()))
                : null;
        input.location = getTrimmedText(binding.etLocation.getText());
        input.latitude = selectedLatitude;
        input.longitude = selectedLongitude;
        input.slotsNeeded = parseIntOrNull(getTrimmedText(binding.etSlotsNeeded.getText()));
        input.screeningQuestions = collectScreeningQuestions();
        return input;
    }

    public void applyInputToJob(
            @NonNull Job job,
            @NonNull JobPostingRules.JobFormInput input,
            boolean belowMinWageWarning) {
        boolean isOjt = JobPostingRules.isOjtJobType(input.jobType);
        boolean isSpes = JobPostingRules.isSpesJobType(input.jobType);

        job.title = input.title;
        job.category = input.category;
        job.jobType = input.jobType;
        job.payType = isOjt ? null : input.payType;
        job.payAmount = (!isOjt && input.payAmount != null) ? input.payAmount : 0.0;
        job.salary = job.payAmount;
        job.region = !TextUtils.isEmpty(input.region) ? input.region : AppConstants.DEFAULT_REGION;
        job.schoolEndorsementRequired = isOjt && input.schoolEndorsementRequired;

        job.description = input.description;
        job.responsibilities = input.responsibilities;
        job.qualifications = input.qualifications;

        job.workDays = new ArrayList<>(ScheduleTimeUtil.normalizeDays(input.workDays));
        job.startTime = input.startTime;
        job.endTime = input.endTime;
        job.hoursPerWeek = input.hoursPerWeek != null ? input.hoursPerWeek : 0.0;
        job.scheduleText = JobPostingRules.buildScheduleText(job.workDays, job.startTime, job.endTime);

        job.applicationDeadline = input.applicationDeadline;
        job.startDate = input.startDate;
        job.endDate = input.endDate;

        job.isHazardous = input.isHazardous;
        JobPostingRules.AgeLockResult ageLockResult = JobPostingRules.evaluateAdultLock(
                job.isHazardous, job.workDays, job.startTime, job.endTime, job.hoursPerWeek);
        job.minimumAge = ageLockResult.lockedToAdult
                ? AppConstants.MINOR_AGE_THRESHOLD
                : (input.minimumAge != null
                ? Math.max(AppConstants.MINIMUM_WORKING_AGE, input.minimumAge)
                : AppConstants.MINIMUM_WORKING_AGE);
        job.maximumAge = isSpes ? input.maximumAge : null;

        job.location = input.location;
        job.latitude = input.latitude;
        job.longitude = input.longitude;
        job.slotsNeeded = input.slotsNeeded != null ? input.slotsNeeded : 1;
        job.belowMinimumWageWarning = !isOjt && belowMinWageWarning;
        job.screeningQuestions = JobPostingRules.sanitizeScreeningQuestions(input.screeningQuestions);
    }

    public void clearAllErrors() {
        binding.tilJobTitle.setError(null);
        binding.tilJobType.setError(null);
        binding.tilCategory.setError(null);
        binding.tilSlotsNeeded.setError(null);
        binding.tilPayType.setError(null);
        binding.tilPayAmount.setError(null);
        binding.tilRegion.setError(null);
        binding.tilDescription.setError(null);
        binding.tilResponsibilities.setError(null);
        binding.tilQualifications.setError(null);
        binding.tilStartTime.setError(null);
        binding.tilEndTime.setError(null);
        binding.tilHoursPerWeek.setError(null);
        binding.tilDeadline.setError(null);
        binding.tilStartDate.setError(null);
        binding.tilEndDate.setError(null);
        binding.tilMinimumAge.setError(null);
        binding.tilMaximumAge.setError(null);
        binding.tilLocation.setError(null);
    }

    public void applyValidationErrors(@NonNull JobPostingRules.ValidationOutcome outcome) {
        clearAllErrors();
        for (Map.Entry<String, String> entry : outcome.fieldErrors.entrySet()) {
            TextInputLayout layout = mapFieldToLayout(entry.getKey());
            if (layout != null) {
                layout.setError(entry.getValue());
            }
        }
        String snackbarError = outcome.firstErrorMessage();
        if (!TextUtils.isEmpty(snackbarError)) {
            SnackbarHelper.showLong(binding.getRoot(), snackbarError);
        }
    }

    public void setFormEditable(boolean editable) {
        binding.etJobTitle.setEnabled(editable);
        binding.actvJobType.setEnabled(editable);
        binding.actvCategory.setEnabled(editable);
        binding.etSlotsNeeded.setEnabled(editable);
        binding.actvPayType.setEnabled(editable);
        binding.etPayAmount.setEnabled(editable);
        binding.actvRegion.setEnabled(editable);
        binding.cbSchoolEndorsement.setEnabled(editable);
        binding.etDescription.setEnabled(editable);
        binding.etResponsibilities.setEnabled(editable);
        binding.etQualifications.setEnabled(editable);
        for (int index = 0; index < binding.cgWorkDays.getChildCount(); index++) {
            binding.cgWorkDays.getChildAt(index).setEnabled(editable);
        }
        binding.etStartTime.setEnabled(editable);
        binding.etEndTime.setEnabled(editable);
        binding.etHoursPerWeek.setEnabled(editable);
        binding.etDeadline.setEnabled(editable);
        binding.btnClearDeadline.setEnabled(editable);
        binding.etStartDate.setEnabled(editable);
        binding.btnClearStartDate.setEnabled(editable);
        binding.etEndDate.setEnabled(editable);
        binding.btnClearEndDate.setEnabled(editable);
        binding.cbIsHazardous.setEnabled(editable);
        if (!editable) {
            binding.etMinimumAge.setEnabled(false);
        } else {
            recalculateSafeguardsAndWarnings();
        }
        binding.etMaximumAge.setEnabled(editable);
        binding.etLocation.setEnabled(editable);
        binding.btnPickLocation.setEnabled(editable);
        binding.btnAddScreeningQuestion.setEnabled(editable);
        for (int index = 0; index < binding.layoutScreeningQuestions.getChildCount(); index++) {
            View row = binding.layoutScreeningQuestions.getChildAt(index);
            row.findViewById(R.id.etQuestionText).setEnabled(editable);
            row.findViewById(R.id.etKnockoutAnswer).setEnabled(editable);
            row.findViewById(R.id.cbQuestionRequired).setEnabled(editable);
            row.findViewById(R.id.btnRemoveQuestion).setEnabled(editable);
        }
    }

    @Nullable
    private TextInputLayout mapFieldToLayout(@NonNull String fieldKey) {
        switch (fieldKey) {
            case JobPostingRules.FIELD_TITLE:            return binding.tilJobTitle;
            case JobPostingRules.FIELD_JOB_TYPE:         return binding.tilJobType;
            case JobPostingRules.FIELD_CATEGORY:         return binding.tilCategory;
            case JobPostingRules.FIELD_SLOTS_NEEDED:     return binding.tilSlotsNeeded;
            case JobPostingRules.FIELD_PAY_TYPE:         return binding.tilPayType;
            case JobPostingRules.FIELD_PAY_AMOUNT:       return binding.tilPayAmount;
            case JobPostingRules.FIELD_REGION:           return binding.tilRegion;
            case JobPostingRules.FIELD_DESCRIPTION:      return binding.tilDescription;
            case JobPostingRules.FIELD_RESPONSIBILITIES: return binding.tilResponsibilities;
            case JobPostingRules.FIELD_QUALIFICATIONS:   return binding.tilQualifications;
            case JobPostingRules.FIELD_START_TIME:       return binding.tilStartTime;
            case JobPostingRules.FIELD_END_TIME:         return binding.tilEndTime;
            case JobPostingRules.FIELD_HOURS_PER_WEEK:   return binding.tilHoursPerWeek;
            case JobPostingRules.FIELD_START_DATE:       return binding.tilStartDate;
            case JobPostingRules.FIELD_END_DATE:         return binding.tilEndDate;
            case JobPostingRules.FIELD_MINIMUM_AGE:      return binding.tilMinimumAge;
            case JobPostingRules.FIELD_MAXIMUM_AGE:      return binding.tilMaximumAge;
            case JobPostingRules.FIELD_LOCATION:         return binding.tilLocation;
            default:                                     return null;
        }
    }

    private void updateJobTypeSections() {
        boolean isOjt = JobPostingRules.isOjtJobType(selectedJobType);
        boolean isSpes = JobPostingRules.isSpesJobType(selectedJobType);
        binding.layoutCompensationPaid.setVisibility(isOjt ? View.GONE : View.VISIBLE);
        binding.layoutOjtEndorsement.setVisibility(isOjt ? View.VISIBLE : View.GONE);
        binding.layoutSpesAgeSection.setVisibility(isSpes ? View.VISIBLE : View.GONE);
        binding.tvSpesNotice.setText(MinorSafeguardChecker.SPES_OTHER_CONDITIONS_NOTICE);
    }

    private void autoUpdateHoursPerWeek() {
        double computedHours = JobPostingRules.calculateWeeklyHours(
                getSelectedWorkDays(), startTimeStorage, endTimeStorage);
        if (computedHours > 0) {
            isUpdatingHoursAuto = true;
            binding.etHoursPerWeek.setText(formatNumber(computedHours));
            binding.tilHoursPerWeek.setError(null);
            isUpdatingHoursAuto = false;
        }
    }

    public void recalculateSafeguardsAndWarnings() {
        List<String> workDays = getSelectedWorkDays();
        Double hoursValue = parseDoubleOrNull(getTrimmedText(binding.etHoursPerWeek.getText()));
        double hoursPerWeek = hoursValue != null ? hoursValue : 0.0;

        JobPostingRules.AgeLockResult ageLockResult = JobPostingRules.evaluateAdultLock(
                binding.cbIsHazardous.isChecked(),
                workDays,
                startTimeStorage,
                endTimeStorage,
                hoursPerWeek);

        if (ageLockResult.lockedToAdult) {
            if (!wasAdultLocked) {
                String currentAgeText = getTrimmedText(binding.etMinimumAge.getText());
                if (!TextUtils.isEmpty(currentAgeText)) {
                    preLockMinimumAgeText = currentAgeText;
                }
            }
            wasAdultLocked = true;
            binding.etMinimumAge.setText(String.valueOf(AppConstants.MINOR_AGE_THRESHOLD));
            binding.etMinimumAge.setEnabled(false);
            binding.tilMinimumAge.setEnabled(false);
            binding.tilMinimumAge.setError(null);
            binding.cardMinorAgeLock.setVisibility(View.VISIBLE);
            binding.tvMinorAgeLockReason.setText(
                    "Minimum age locked to 18:\n" + ageLockResult.explanation);
        } else {
            if (wasAdultLocked) {
                wasAdultLocked = false;
                binding.etMinimumAge.setText(preLockMinimumAgeText);
            }
            binding.etMinimumAge.setEnabled(true);
            binding.tilMinimumAge.setEnabled(true);
            binding.cardMinorAgeLock.setVisibility(View.GONE);
        }

        Double payValue = parseDoubleOrNull(getTrimmedText(binding.etPayAmount.getText()));
        JobPostingRules.WageCheckResult wageCheckResult = JobPostingRules.checkMinimumWage(
                selectedJobType,
                selectedPayType,
                payValue != null ? payValue : 0.0,
                selectedRegion,
                workDays,
                startTimeStorage,
                endTimeStorage,
                hoursPerWeek);

        if (wageCheckResult.belowMinimum) {
            binding.cardMinWageWarning.setVisibility(View.VISIBLE);
            binding.tvMinWageWarning.setText(wageCheckResult.warningMessage);
        } else {
            binding.cardMinWageWarning.setVisibility(View.GONE);
        }

        updateSpesWorkingDaysBanner(workDays);
    }

    private void updateSpesWorkingDaysBanner(@NonNull List<String> workDays) {
        if (!JobPostingRules.isSpesJobType(selectedJobType)) {
            binding.tvSpesWorkingDays.setVisibility(View.GONE);
            return;
        }
        int workingDays = ScheduleTimeUtil.countWorkingDays(startDate, endDate, workDays);
        if (workingDays < 0) {
            binding.tvSpesWorkingDays.setVisibility(View.VISIBLE);
            binding.tvSpesWorkingDays.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
            binding.tvSpesWorkingDays.setText(String.format(Locale.US,
                    "SPES requires %d to %d working days between start and end dates.",
                    AppConstants.SPES_MIN_WORKING_DAYS, AppConstants.SPES_MAX_WORKING_DAYS));
            return;
        }
        boolean outOfRange = workingDays < AppConstants.SPES_MIN_WORKING_DAYS
                || workingDays > AppConstants.SPES_MAX_WORKING_DAYS;
        binding.tvSpesWorkingDays.setVisibility(View.VISIBLE);
        binding.tvSpesWorkingDays.setTextColor(ContextCompat.getColor(
                activity, outOfRange ? R.color.error : R.color.secondary_dark));
        binding.tvSpesWorkingDays.setText(String.format(Locale.US,
                "SPES working days: %d (allowed: %d–%d)",
                workingDays, AppConstants.SPES_MIN_WORKING_DAYS, AppConstants.SPES_MAX_WORKING_DAYS));
    }

    private void showTimePicker(boolean isStart) {
        String existingStorage = isStart ? startTimeStorage : endTimeStorage;
        Integer parsedMinutes = ScheduleTimeUtil.parseMinutesOfDay(existingStorage);
        int defaultHour = parsedMinutes != null ? parsedMinutes / 60 : (isStart ? 8 : 17);
        int defaultMinute = parsedMinutes != null ? parsedMinutes % 60 : 0;

        new TimePickerDialog(activity, (view, hourOfDay, minute) -> {
            int minutesOfDay = hourOfDay * 60 + minute;
            setTimeValue(isStart, ScheduleTimeUtil.formatStorageTime(minutesOfDay));
            autoUpdateHoursPerWeek();
            recalculateSafeguardsAndWarnings();
        }, defaultHour, defaultMinute, false).show();
    }

    private void setTimeValue(boolean isStart, @Nullable String storageTime) {
        Integer minutesOfDay = ScheduleTimeUtil.parseMinutesOfDay(storageTime);
        String normalizedStorage = minutesOfDay != null ? ScheduleTimeUtil.formatStorageTime(minutesOfDay) : "";
        String displayText = minutesOfDay != null ? ScheduleTimeUtil.formatDisplayTime(minutesOfDay) : "";
        if (isStart) {
            startTimeStorage = normalizedStorage;
            binding.etStartTime.setText(displayText);
            binding.tilStartTime.setError(null);
        } else {
            endTimeStorage = normalizedStorage;
            binding.etEndTime.setText(displayText);
            binding.tilEndTime.setError(null);
        }
    }

    private enum DateField { DEADLINE, START, END }

    private void showDatePicker(@NonNull DateField dateField) {
        Calendar initial = Calendar.getInstance();
        Date existingDate = dateField == DateField.DEADLINE
                ? deadlineDate
                : (dateField == DateField.START ? startDate : endDate);
        if (existingDate != null) {
            initial.setTime(existingDate);
        }

        DatePickerDialog dialog = new DatePickerDialog(
                activity,
                (view, year, month, dayOfMonth) -> {
                    Calendar picked = Calendar.getInstance();
                    picked.set(Calendar.YEAR, year);
                    picked.set(Calendar.MONTH, month);
                    picked.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    if (dateField == DateField.DEADLINE) {
                        picked.set(Calendar.HOUR_OF_DAY, 23);
                        picked.set(Calendar.MINUTE, 59);
                        picked.set(Calendar.SECOND, 59);
                        setDeadlineDate(picked.getTime());
                    } else {
                        picked.set(Calendar.HOUR_OF_DAY, 0);
                        picked.set(Calendar.MINUTE, 0);
                        picked.set(Calendar.SECOND, 0);
                        if (dateField == DateField.START) {
                            setStartDate(picked.getTime());
                        } else {
                            setEndDate(picked.getTime());
                        }
                    }
                    recalculateSafeguardsAndWarnings();
                },
                initial.get(Calendar.YEAR),
                initial.get(Calendar.MONTH),
                initial.get(Calendar.DAY_OF_MONTH));
        dialog.show();
    }

    private void setDeadlineDate(@Nullable Date date) {
        deadlineDate = date;
        binding.etDeadline.setText(date != null ? DateUtil.formatDate(date) : "");
        binding.btnClearDeadline.setVisibility(date != null ? View.VISIBLE : View.GONE);
        binding.tilDeadline.setError(null);
    }

    private void setStartDate(@Nullable Date date) {
        startDate = date;
        binding.etStartDate.setText(date != null ? DateUtil.formatDate(date) : "");
        binding.btnClearStartDate.setVisibility(date != null ? View.VISIBLE : View.GONE);
        binding.tilStartDate.setError(null);
    }

    private void setEndDate(@Nullable Date date) {
        endDate = date;
        binding.etEndDate.setText(date != null ? DateUtil.formatDate(date) : "");
        binding.btnClearEndDate.setVisibility(date != null ? View.VISIBLE : View.GONE);
        binding.tilEndDate.setError(null);
    }

    private void addScreeningQuestionRow(@Nullable Job.ScreeningQuestion existingQuestion) {
        View rowView = LayoutInflater.from(activity).inflate(
                R.layout.item_screening_question_editor, binding.layoutScreeningQuestions, false);
        TextInputEditText etQuestionText = rowView.findViewById(R.id.etQuestionText);
        TextInputEditText etKnockoutAnswer = rowView.findViewById(R.id.etKnockoutAnswer);
        CheckBox cbRequired = rowView.findViewById(R.id.cbQuestionRequired);
        MaterialButton btnRemove = rowView.findViewById(R.id.btnRemoveQuestion);

        String questionId = (existingQuestion != null && !TextUtils.isEmpty(existingQuestion.questionId))
                ? existingQuestion.questionId
                : UUID.randomUUID().toString();
        rowView.setTag(questionId);

        if (existingQuestion != null) {
            etQuestionText.setText(existingQuestion.questionText != null ? existingQuestion.questionText : "");
            etKnockoutAnswer.setText(existingQuestion.knockoutExpectedAnswer != null
                    ? existingQuestion.knockoutExpectedAnswer : "");
            cbRequired.setChecked(existingQuestion.required);
        }

        btnRemove.setOnClickListener(view -> binding.layoutScreeningQuestions.removeView(rowView));
        binding.layoutScreeningQuestions.addView(rowView);
    }

    @NonNull
    private List<Job.ScreeningQuestion> collectScreeningQuestions() {
        List<Job.ScreeningQuestion> questions = new ArrayList<>();
        for (int index = 0; index < binding.layoutScreeningQuestions.getChildCount(); index++) {
            View rowView = binding.layoutScreeningQuestions.getChildAt(index);
            TextInputEditText etQuestionText = rowView.findViewById(R.id.etQuestionText);
            TextInputEditText etKnockoutAnswer = rowView.findViewById(R.id.etKnockoutAnswer);
            CheckBox cbRequired = rowView.findViewById(R.id.cbQuestionRequired);

            String questionText = getTrimmedText(etQuestionText.getText());
            if (questionText.isEmpty()) continue;

            Job.ScreeningQuestion screeningQuestion = new Job.ScreeningQuestion();
            Object tag = rowView.getTag();
            screeningQuestion.questionId = tag != null ? tag.toString() : UUID.randomUUID().toString();
            screeningQuestion.questionText = questionText;
            screeningQuestion.required = cbRequired.isChecked();
            String knockoutAnswer = getTrimmedText(etKnockoutAnswer.getText());
            screeningQuestion.knockoutExpectedAnswer = knockoutAnswer.isEmpty() ? null : knockoutAnswer;
            questions.add(screeningQuestion);
        }
        return questions;
    }

    @NonNull
    public List<String> getSelectedWorkDays() {
        List<String> selectedDays = new ArrayList<>();
        for (int index = 0; index < binding.cgWorkDays.getChildCount(); index++) {
            View child = binding.cgWorkDays.getChildAt(index);
            if (child instanceof Chip) {
                Chip dayChip = (Chip) child;
                if (dayChip.isChecked() && dayChip.getTag() != null) {
                    selectedDays.add(dayChip.getTag().toString());
                }
            }
        }
        return selectedDays;
    }

    @NonNull
    private static String getTrimmedText(@Nullable CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    @Nullable
    private static Double parseDoubleOrNull(@NonNull String rawValue) {
        if (rawValue.isEmpty()) return null;
        try {
            return Double.parseDouble(rawValue);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    @Nullable
    private static Integer parseIntOrNull(@NonNull String rawValue) {
        if (rawValue.isEmpty()) return null;
        try {
            return Integer.parseInt(rawValue);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    @NonNull
    private static String formatNumber(double value) {
        if (Math.abs(value - Math.round(value)) < 0.05) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.US, "%.1f", value);
    }

    private static final class SimpleAfterTextWatcher implements TextWatcher {
        private final Runnable afterChanged;

        SimpleAfterTextWatcher(@NonNull Runnable afterChanged) {
            this.afterChanged = afterChanged;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
        @Override public void afterTextChanged(Editable s) {
            afterChanged.run();
        }
    }
}
