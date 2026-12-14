package com.example.studentcareerhub.ui.employer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Java validation, compensation calculation, safeguard coordination, and formatting rules
 * for Track D job posting and editing. Free of Android framework dependencies so every rule can
 * be unit tested directly on the JVM.
 */
public final class JobPostingRules {

    public static final String FIELD_TITLE = "title";
    public static final String FIELD_CATEGORY = "category";
    public static final String FIELD_JOB_TYPE = "jobType";
    public static final String FIELD_PAY_TYPE = "payType";
    public static final String FIELD_PAY_AMOUNT = "payAmount";
    public static final String FIELD_REGION = "region";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_RESPONSIBILITIES = "responsibilities";
    public static final String FIELD_QUALIFICATIONS = "qualifications";
    public static final String FIELD_WORK_DAYS = "workDays";
    public static final String FIELD_START_TIME = "startTime";
    public static final String FIELD_END_TIME = "endTime";
    public static final String FIELD_HOURS_PER_WEEK = "hoursPerWeek";
    public static final String FIELD_START_DATE = "startDate";
    public static final String FIELD_END_DATE = "endDate";
    public static final String FIELD_LOCATION = "location";
    public static final String FIELD_SLOTS_NEEDED = "slotsNeeded";
    public static final String FIELD_MINIMUM_AGE = "minimumAge";
    public static final String FIELD_MAXIMUM_AGE = "maximumAge";

    public static final List<String> JOB_TYPE_LABELS;
    public static final List<String> PAY_TYPE_LABELS;

    private static final Map<String, String> JOB_TYPE_TO_LABEL;
    private static final Map<String, String> LABEL_TO_JOB_TYPE;
    private static final Map<String, String> PAY_TYPE_TO_LABEL;
    private static final Map<String, String> LABEL_TO_PAY_TYPE;

    static {
        Map<String, String> jobTypeLabels = new LinkedHashMap<>();
        jobTypeLabels.put(AppConstants.JOB_TYPE_PART_TIME, "Part-Time");
        jobTypeLabels.put(AppConstants.JOB_TYPE_OJT, "OJT / Internship");
        jobTypeLabels.put(AppConstants.JOB_TYPE_SPES, "SPES");
        jobTypeLabels.put(AppConstants.JOB_TYPE_PROJECT_BASED, "Project-Based");
        JOB_TYPE_TO_LABEL = Collections.unmodifiableMap(jobTypeLabels);

        Map<String, String> reverseJobTypes = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : jobTypeLabels.entrySet()) {
            reverseJobTypes.put(entry.getValue(), entry.getKey());
        }
        LABEL_TO_JOB_TYPE = Collections.unmodifiableMap(reverseJobTypes);
        JOB_TYPE_LABELS = Collections.unmodifiableList(new ArrayList<>(jobTypeLabels.values()));

        Map<String, String> payTypeLabels = new LinkedHashMap<>();
        payTypeLabels.put(AppConstants.PAY_TYPE_HOURLY, "Hourly");
        payTypeLabels.put(AppConstants.PAY_TYPE_DAILY, "Daily");
        payTypeLabels.put(AppConstants.PAY_TYPE_MONTHLY, "Monthly");
        PAY_TYPE_TO_LABEL = Collections.unmodifiableMap(payTypeLabels);

        Map<String, String> reversePayTypes = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : payTypeLabels.entrySet()) {
            reversePayTypes.put(entry.getValue(), entry.getKey());
        }
        LABEL_TO_PAY_TYPE = Collections.unmodifiableMap(reversePayTypes);
        PAY_TYPE_LABELS = Collections.unmodifiableList(new ArrayList<>(payTypeLabels.values()));
    }

    private JobPostingRules() {}

    /** Form data collected from CreateJobActivity / EditJobActivity. */
    public static final class JobFormInput {
        public String title = "";
        public String category = "";
        public String jobType = AppConstants.JOB_TYPE_PART_TIME;
        public String payType = AppConstants.PAY_TYPE_DAILY;
        public Double payAmount;
        public String region = AppConstants.DEFAULT_REGION;
        public boolean schoolEndorsementRequired = true;
        public String description = "";
        public String responsibilities = "";
        public String qualifications = "";
        public List<String> workDays = new ArrayList<>();
        public String startTime = "";
        public String endTime = "";
        public Double hoursPerWeek;
        @Nullable public Date applicationDeadline;
        @Nullable public Date startDate;
        @Nullable public Date endDate;
        public boolean isHazardous = false;
        public Integer minimumAge;
        public Integer maximumAge;
        public String location = "";
        public double latitude = AppConstants.DEFAULT_LAT;
        public double longitude = AppConstants.DEFAULT_LNG;
        public Integer slotsNeeded;
        public List<Job.ScreeningQuestion> screeningQuestions = new ArrayList<>();
    }

    /** Outcome of evaluating minor-hour and hazardous-work 18+ age lock via Track C. */
    public static final class AgeLockResult {
        public final boolean lockedToAdult;
        public final int enforcedMinimumAge;
        @NonNull public final List<String> reasons;
        @NonNull public final String explanation;

        AgeLockResult(boolean lockedToAdult, int enforcedMinimumAge, @NonNull List<String> reasons) {
            this.lockedToAdult = lockedToAdult;
            this.enforcedMinimumAge = enforcedMinimumAge;
            this.reasons = Collections.unmodifiableList(new ArrayList<>(reasons));
            StringBuilder summary = new StringBuilder();
            for (String reason : reasons) {
                if (summary.length() > 0) summary.append("\n");
                summary.append("• ").append(reason);
            }
            this.explanation = summary.toString();
        }
    }

    /** Result of comparing an estimated daily pay rate against the regional minimum wage. */
    public static final class WageCheckResult {
        public final boolean belowMinimum;
        public final double estimatedDailyRate;
        public final double regionalMinimumDailyWage;
        @NonNull public final String region;
        @NonNull public final String warningMessage;

        WageCheckResult(
                boolean belowMinimum,
                double estimatedDailyRate,
                double regionalMinimumDailyWage,
                @NonNull String region,
                @NonNull String warningMessage) {
            this.belowMinimum = belowMinimum;
            this.estimatedDailyRate = estimatedDailyRate;
            this.regionalMinimumDailyWage = regionalMinimumDailyWage;
            this.region = region;
            this.warningMessage = warningMessage;
        }
    }

    /** Validation outcome containing per-field errors and form-level error messages. */
    public static final class ValidationOutcome {
        public final boolean valid;
        @NonNull public final Map<String, String> fieldErrors;
        @NonNull public final List<String> generalErrors;
        @NonNull public final AgeLockResult ageLockResult;
        @NonNull public final WageCheckResult wageCheckResult;

        ValidationOutcome(
                @NonNull Map<String, String> fieldErrors,
                @NonNull List<String> generalErrors,
                @NonNull AgeLockResult ageLockResult,
                @NonNull WageCheckResult wageCheckResult) {
            this.valid = fieldErrors.isEmpty() && generalErrors.isEmpty();
            this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
            this.generalErrors = Collections.unmodifiableList(new ArrayList<>(generalErrors));
            this.ageLockResult = ageLockResult;
            this.wageCheckResult = wageCheckResult;
        }

        @Nullable
        public String firstErrorMessage() {
            if (!fieldErrors.isEmpty()) {
                return fieldErrors.values().iterator().next();
            }
            return generalErrors.isEmpty() ? null : generalErrors.get(0);
        }
    }

    // ── Label & State Helpers ──

    @NonNull
    public static String jobTypeToLabel(@Nullable String jobType) {
        if (jobType == null) return "Part-Time";
        String label = JOB_TYPE_TO_LABEL.get(jobType);
        return label != null ? label : jobType;
    }

    @NonNull
    public static String labelToJobType(@Nullable String label) {
        if (label == null) return "";
        String trimmed = label.trim();
        String code = LABEL_TO_JOB_TYPE.get(trimmed);
        if (code != null) return code;
        return AppConstants.JOB_TYPES.contains(trimmed) ? trimmed : "";
    }

    @NonNull
    public static String payTypeToLabel(@Nullable String payType) {
        if (payType == null) return "Daily";
        String label = PAY_TYPE_TO_LABEL.get(payType);
        return label != null ? label : payType;
    }

    @NonNull
    public static String labelToPayType(@Nullable String label) {
        if (label == null) return "";
        String trimmed = label.trim();
        String code = LABEL_TO_PAY_TYPE.get(trimmed);
        if (code != null) return code;
        return AppConstants.PAY_TYPES.contains(trimmed) ? trimmed : "";
    }

    @NonNull
    public static String jobStateToLabel(@Nullable String jobState) {
        if (jobState == null) return "Active";
        switch (jobState) {
            case AppConstants.JOB_STATE_DRAFT:            return "Draft";
            case AppConstants.JOB_STATE_PENDING_REVIEW:   return "Pending Review";
            case AppConstants.JOB_STATE_ACTIVE:           return "Active";
            case AppConstants.JOB_STATE_PAUSED:           return "Paused";
            case AppConstants.JOB_STATE_FILLED:           return "Filled";
            case AppConstants.JOB_STATE_CLOSED:           return "Closed";
            case AppConstants.JOB_STATE_REJECTED:         return "Rejected";
            case AppConstants.JOB_STATE_REMOVED_BY_ADMIN: return "Removed";
            default:                                      return jobState;
        }
    }

    @NonNull
    public static String resolveJobState(@Nullable Job job) {
        if (job == null) return AppConstants.JOB_STATE_ACTIVE;
        if (!ScheduleTimeUtil.isBlank(job.jobState)) {
            return job.jobState.trim();
        }
        if (AppConstants.JOB_CLOSED.equals(job.status)) {
            return AppConstants.JOB_STATE_CLOSED;
        }
        return AppConstants.JOB_STATE_ACTIVE;
    }

    public static boolean isOjtJobType(@Nullable String jobType) {
        return AppConstants.JOB_TYPE_OJT.equals(jobType);
    }

    public static boolean isSpesJobType(@Nullable String jobType) {
        return AppConstants.JOB_TYPE_SPES.equals(jobType);
    }

    // ── Schedule, Compensation & Safeguard Calculations ──

    /**
     * Computes weekly hours from {@code workDays}, {@code startTime}, and {@code endTime}.
     * Returns 0.0 when inputs are incomplete or invalid.
     */
    public static double calculateWeeklyHours(
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime) {
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(workDays);
        Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(startTime);
        Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(endTime);
        if (normalizedDays.isEmpty() || startMinute == null || endMinute == null) {
            return 0.0;
        }
        int shiftMinutes = ScheduleTimeUtil.shiftLengthMinutes(startMinute, endMinute);
        double weeklyHours = (shiftMinutes / 60.0) * normalizedDays.size();
        return Math.round(weeklyHours * 10.0) / 10.0;
    }

    /**
     * Evaluates whether the posting must force and lock {@code minimumAge = 18}, delegating
     * directly to Track C's {@link MinorSafeguardChecker}.
     */
    @NonNull
    public static AgeLockResult evaluateAdultLock(
            boolean isHazardous,
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime,
            double hoursPerWeek) {
        Job probeJob = new Job();
        probeJob.isHazardous = isHazardous;
        probeJob.workDays = workDays != null ? new ArrayList<>(workDays) : new ArrayList<>();
        probeJob.startTime = startTime;
        probeJob.endTime = endTime;
        probeJob.hoursPerWeek = hoursPerWeek;

        boolean requiresAdult = MinorSafeguardChecker.jobRequiresAdult(probeJob);
        List<String> lockReasons = new ArrayList<>();
        if (isHazardous) {
            lockReasons.add("Hazardous or minor-unsuitable work requires minimum age 18 (RA 9231).");
        }
        lockReasons.addAll(MinorSafeguardChecker.minorHourViolations(probeJob));
        int enforcedMinAge = requiresAdult
                ? AppConstants.MINOR_AGE_THRESHOLD
                : AppConstants.MINIMUM_WORKING_AGE;
        return new AgeLockResult(requiresAdult, enforcedMinAge, lockReasons);
    }

    /**
     * Converts {@code payAmount} into an approximate daily rate for regional minimum wage comparison.
     */
    public static double estimateDailyRate(
            @Nullable String jobType,
            @Nullable String payType,
            double payAmount,
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime,
            double hoursPerWeek) {
        if (isOjtJobType(jobType) || payAmount <= 0) {
            return 0.0;
        }
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(workDays);
        int daysPerWeek = !normalizedDays.isEmpty() ? normalizedDays.size() : 5;

        if (AppConstants.PAY_TYPE_DAILY.equals(payType)) {
            return payAmount;
        }
        if (AppConstants.PAY_TYPE_HOURLY.equals(payType)) {
            double dailyHours;
            if (hoursPerWeek > 0 && daysPerWeek > 0) {
                dailyHours = hoursPerWeek / daysPerWeek;
            } else {
                Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(startTime);
                Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(endTime);
                if (startMinute != null && endMinute != null) {
                    dailyHours = ScheduleTimeUtil.shiftLengthMinutes(startMinute, endMinute) / 60.0;
                } else {
                    dailyHours = 8.0;
                }
            }
            return payAmount * dailyHours;
        }
        if (AppConstants.PAY_TYPE_MONTHLY.equals(payType)) {
            double workingDaysPerMonth = daysPerWeek * (52.0 / 12.0);
            return workingDaysPerMonth > 0 ? payAmount / workingDaysPerMonth : payAmount;
        }
        return payAmount;
    }

    /**
     * Compares an approximate daily rate against the regional minimum wage in {@link AppConstants}.
     * Produces a non-blocking soft warning if below the regional minimum.
     */
    @NonNull
    public static WageCheckResult checkMinimumWage(
            @Nullable String jobType,
            @Nullable String payType,
            double payAmount,
            @Nullable String region,
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime,
            double hoursPerWeek) {
        String resolvedRegion = !ScheduleTimeUtil.isBlank(region) ? region.trim() : AppConstants.DEFAULT_REGION;
        Double regionalMin = AppConstants.REGIONAL_DAILY_MINIMUM_WAGE.get(resolvedRegion);
        if (isOjtJobType(jobType) || payAmount <= 0 || regionalMin == null) {
            return new WageCheckResult(false, 0.0, regionalMin != null ? regionalMin : 0.0, resolvedRegion, "");
        }
        double estimatedDaily = estimateDailyRate(
                jobType, payType, payAmount, workDays, startTime, endTime, hoursPerWeek);
        boolean belowMinimum = estimatedDaily + 0.01 < regionalMin;
        if (!belowMinimum) {
            return new WageCheckResult(false, estimatedDaily, regionalMin, resolvedRegion, "");
        }
        NumberFormat currencyFormat = NumberFormat.getNumberInstance(new Locale("en", "PH"));
        currencyFormat.setMaximumFractionDigits(0);
        String warning = String.format(Locale.US,
                "Estimated daily rate (₱%s/day) is below the regional minimum wage for %s (₱%s/day). "
                        + "You may still submit, and this posting will be flagged for admin review.",
                currencyFormat.format(Math.round(estimatedDaily)),
                resolvedRegion,
                currencyFormat.format(Math.round(regionalMin)));
        return new WageCheckResult(true, estimatedDaily, regionalMin, resolvedRegion, warning);
    }

    /**
     * Counts applications that occupy a hiring slot and therefore form the floor for
     * {@code slotsNeeded} on live jobs.
     */
    public static int countCommittedHires(@Nullable List<Application> jobApplications) {
        if (jobApplications == null) return 0;
        int committedHireCount = 0;
        for (Application application : jobApplications) {
            if (application == null || application.status == null) continue;
            if (AppConstants.STATUS_OFFER_ACCEPTED.equals(application.status)
                    || AppConstants.STATUS_HIRED.equals(application.status)
                    || AppConstants.STATUS_ACTIVE.equals(application.status)) {
                committedHireCount++;
            }
        }
        return committedHireCount;
    }

    // ── Full Submission Validation ──

    @NonNull
    public static ValidationOutcome validateForReview(
            @NonNull JobFormInput input,
            int minimumAllowedSlots) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        List<String> generalErrors = new ArrayList<>();

        if (ScheduleTimeUtil.isBlank(input.title)) {
            fieldErrors.put(FIELD_TITLE, "Job title is required");
        }
        if (ScheduleTimeUtil.isBlank(input.category)) {
            fieldErrors.put(FIELD_CATEGORY, "Please select a category");
        }
        if (ScheduleTimeUtil.isBlank(input.jobType) || !AppConstants.JOB_TYPES.contains(input.jobType)) {
            fieldErrors.put(FIELD_JOB_TYPE, "Please select a valid job type");
        }

        boolean isOjt = isOjtJobType(input.jobType);
        boolean isSpes = isSpesJobType(input.jobType);

        if (!isOjt) {
            if (ScheduleTimeUtil.isBlank(input.payType) || !AppConstants.PAY_TYPES.contains(input.payType)) {
                fieldErrors.put(FIELD_PAY_TYPE, "Please select a pay type");
            }
            if (input.payAmount == null) {
                fieldErrors.put(FIELD_PAY_AMOUNT, "Compensation amount is required");
            } else if (input.payAmount <= 0) {
                fieldErrors.put(FIELD_PAY_AMOUNT, "Compensation must be greater than ₱0");
            } else if (input.payAmount > 1_000_000) {
                fieldErrors.put(FIELD_PAY_AMOUNT, "Compensation cannot exceed ₱1,000,000");
            }
            if (ScheduleTimeUtil.isBlank(input.region)
                    || !AppConstants.REGIONAL_DAILY_MINIMUM_WAGE.containsKey(input.region)) {
                fieldErrors.put(FIELD_REGION, "Please select a region");
            }
        }

        if (ScheduleTimeUtil.isBlank(input.description)) {
            fieldErrors.put(FIELD_DESCRIPTION, "Overview is required");
        }
        if (ScheduleTimeUtil.isBlank(input.responsibilities)) {
            fieldErrors.put(FIELD_RESPONSIBILITIES, "Responsibilities are required");
        }
        if (ScheduleTimeUtil.isBlank(input.qualifications)) {
            fieldErrors.put(FIELD_QUALIFICATIONS, "Requirements / qualifications are required");
        }

        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(input.workDays);
        if (normalizedDays.isEmpty()) {
            fieldErrors.put(FIELD_WORK_DAYS, "Select at least one working day");
            generalErrors.add("Select at least one working day");
        }

        Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(input.startTime);
        if (startMinute == null) {
            fieldErrors.put(FIELD_START_TIME, "Start time is required");
        }
        Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(input.endTime);
        if (endMinute == null) {
            fieldErrors.put(FIELD_END_TIME, "End time is required");
        }

        double hoursPerWeek = input.hoursPerWeek != null ? input.hoursPerWeek : 0.0;
        if (input.hoursPerWeek == null || hoursPerWeek <= 0 || hoursPerWeek > 168) {
            fieldErrors.put(FIELD_HOURS_PER_WEEK, "Enter valid weekly hours (1 to 168)");
        }

        if (input.startDate != null && input.endDate != null
                && ScheduleTimeUtil.startOfDayMillis(input.endDate)
                < ScheduleTimeUtil.startOfDayMillis(input.startDate)) {
            fieldErrors.put(FIELD_END_DATE, "End date cannot be before start date");
        }

        if (isSpes) {
            if (input.startDate == null) {
                fieldErrors.put(FIELD_START_DATE, "Start date is required for SPES jobs");
            }
            if (input.endDate == null) {
                fieldErrors.put(FIELD_END_DATE, "End date is required for SPES jobs");
            }
            if (input.startDate != null && input.endDate != null && !normalizedDays.isEmpty()) {
                String spesError = MinorSafeguardChecker.spesDurationViolation(
                        input.jobType, input.startDate, input.endDate, new ArrayList<>(normalizedDays));
                if (spesError != null) {
                    fieldErrors.put(FIELD_END_DATE, spesError);
                    generalErrors.add(spesError);
                }
            }
        }

        if (ScheduleTimeUtil.isBlank(input.location)) {
            fieldErrors.put(FIELD_LOCATION, "Location is required");
        }

        int slotFloor = Math.max(1, minimumAllowedSlots);
        if (input.slotsNeeded == null || input.slotsNeeded < 1) {
            fieldErrors.put(FIELD_SLOTS_NEEDED, "At least 1 slot is required");
        } else if (input.slotsNeeded < slotFloor) {
            fieldErrors.put(FIELD_SLOTS_NEEDED,
                    "Slots cannot be lower than " + slotFloor
                            + " (current accepted, hired, or active applicants)");
        } else if (input.slotsNeeded > 500) {
            fieldErrors.put(FIELD_SLOTS_NEEDED, "Slots cannot exceed 500");
        }

        AgeLockResult ageLockResult = evaluateAdultLock(
                input.isHazardous,
                new ArrayList<>(normalizedDays),
                input.startTime,
                input.endTime,
                hoursPerWeek);

        int effectiveMinAge;
        if (ageLockResult.lockedToAdult) {
            effectiveMinAge = AppConstants.MINOR_AGE_THRESHOLD;
            if (input.minimumAge != null && input.minimumAge < AppConstants.MINOR_AGE_THRESHOLD) {
                fieldErrors.put(FIELD_MINIMUM_AGE,
                        "Minimum age is locked to 18 due to minor/hazardous safeguards");
            }
        } else {
            if (input.minimumAge == null) {
                fieldErrors.put(FIELD_MINIMUM_AGE, "Minimum age is required");
                effectiveMinAge = AppConstants.MINIMUM_WORKING_AGE;
            } else if (input.minimumAge < AppConstants.MINIMUM_WORKING_AGE) {
                fieldErrors.put(FIELD_MINIMUM_AGE,
                        "Minimum working age cannot be below " + AppConstants.MINIMUM_WORKING_AGE);
                effectiveMinAge = AppConstants.MINIMUM_WORKING_AGE;
            } else if (input.minimumAge > 65) {
                fieldErrors.put(FIELD_MINIMUM_AGE, "Minimum age cannot exceed 65");
                effectiveMinAge = input.minimumAge;
            } else {
                effectiveMinAge = input.minimumAge;
            }
        }

        if (isSpes && input.maximumAge != null) {
            if (input.maximumAge < effectiveMinAge) {
                fieldErrors.put(FIELD_MAXIMUM_AGE,
                        "Maximum age cannot be below minimum age (" + effectiveMinAge + ")");
            } else if (input.maximumAge > 65) {
                fieldErrors.put(FIELD_MAXIMUM_AGE, "Maximum age cannot exceed 65");
            }
        }

        double payValue = (!isOjt && input.payAmount != null) ? input.payAmount : 0.0;
        WageCheckResult wageCheckResult = checkMinimumWage(
                input.jobType,
                input.payType,
                payValue,
                input.region,
                new ArrayList<>(normalizedDays),
                input.startTime,
                input.endTime,
                hoursPerWeek);

        return new ValidationOutcome(fieldErrors, generalErrors, ageLockResult, wageCheckResult);
    }

    // ── Display & Serialization Helpers ──

    @NonNull
    public static String formatCompensation(@NonNull Job job) {
        if (isOjtJobType(job.jobType)) {
            return job.schoolEndorsementRequired
                    ? "OJT / Internship (School endorsement)"
                    : "OJT / Internship";
        }
        double amount = job.payAmount > 0 ? job.payAmount : job.salary;
        if (amount <= 0) {
            return "Unpaid";
        }
        NumberFormat currencyFormat = NumberFormat.getInstance(new Locale("en", "PH"));
        String unit = "/day";
        if (AppConstants.PAY_TYPE_HOURLY.equals(job.payType)) {
            unit = "/hr";
        } else if (AppConstants.PAY_TYPE_MONTHLY.equals(job.payType)) {
            unit = "/mo";
        }
        return "₱" + currencyFormat.format(amount) + unit;
    }

    @NonNull
    public static String buildScheduleText(
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime) {
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(workDays);
        List<String> parts = new ArrayList<>();
        if (!normalizedDays.isEmpty()) {
            parts.add(ScheduleTimeUtil.joinDays(normalizedDays));
        }
        String range = ScheduleTimeUtil.formatDisplayRange(startTime, endTime);
        if (!ScheduleTimeUtil.isBlank(range)) {
            parts.add(range);
        }
        StringBuilder joined = new StringBuilder();
        for (String part : parts) {
            if (joined.length() > 0) joined.append(",");
            joined.append(part);
        }
        return joined.toString();
    }

    @NonNull
    public static String buildStructuredAddress(
            @Nullable String street,
            @Nullable String barangay,
            @Nullable String city,
            @Nullable String province) {
        StringBuilder addressBuilder = new StringBuilder();
        appendAddressPart(addressBuilder, street);
        appendAddressPart(addressBuilder, barangay);
        appendAddressPart(addressBuilder, city);
        appendAddressPart(addressBuilder, province);
        return addressBuilder.toString();
    }

    private static void appendAddressPart(@NonNull StringBuilder builder, @Nullable String part) {
        if (part != null && !part.trim().isEmpty()) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(part.trim());
        }
    }

    @NonNull
    public static List<Job.ScreeningQuestion> sanitizeScreeningQuestions(
            @Nullable List<Job.ScreeningQuestion> rawQuestions) {
        List<Job.ScreeningQuestion> cleaned = new ArrayList<>();
        if (rawQuestions == null) return cleaned;
        for (Job.ScreeningQuestion question : rawQuestions) {
            if (question == null || ScheduleTimeUtil.isBlank(question.questionText)) continue;
            Job.ScreeningQuestion sanitized = new Job.ScreeningQuestion();
            sanitized.questionId = !ScheduleTimeUtil.isBlank(question.questionId)
                    ? question.questionId.trim()
                    : UUID.randomUUID().toString();
            sanitized.questionText = question.questionText.trim();
            sanitized.required = question.required;
            sanitized.knockoutExpectedAnswer = !ScheduleTimeUtil.isBlank(question.knockoutExpectedAnswer)
                    ? question.knockoutExpectedAnswer.trim()
                    : null;
            cleaned.add(sanitized);
        }
        return cleaned;
    }

    @NonNull
    public static Map<String, Object> buildPendingEditMap(
            @NonNull JobFormInput input,
            boolean belowMinWageWarning) {
        boolean isOjt = isOjtJobType(input.jobType);
        boolean isSpes = isSpesJobType(input.jobType);
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(input.workDays);
        List<String> workDayList = new ArrayList<>(normalizedDays);

        AgeLockResult ageLockResult = evaluateAdultLock(
                input.isHazardous,
                workDayList,
                input.startTime,
                input.endTime,
                input.hoursPerWeek != null ? input.hoursPerWeek : 0.0);

        int effectiveMinAge = ageLockResult.lockedToAdult
                ? AppConstants.MINOR_AGE_THRESHOLD
                : (input.minimumAge != null
                ? Math.max(AppConstants.MINIMUM_WORKING_AGE, input.minimumAge)
                : AppConstants.MINIMUM_WORKING_AGE);

        double payAmount = (!isOjt && input.payAmount != null) ? input.payAmount : 0.0;
        String payType = isOjt ? null : input.payType;
        String region = !ScheduleTimeUtil.isBlank(input.region)
                ? input.region.trim()
                : AppConstants.DEFAULT_REGION;
        double hoursPerWeek = input.hoursPerWeek != null ? input.hoursPerWeek : 0.0;

        Map<String, Object> pendingEdit = new HashMap<>();
        pendingEdit.put("title", input.title.trim());
        pendingEdit.put("category", input.category.trim());
        pendingEdit.put("jobType", input.jobType);
        pendingEdit.put("payType", payType);
        pendingEdit.put("payAmount", payAmount);
        pendingEdit.put("salary", payAmount);
        pendingEdit.put("region", region);
        pendingEdit.put("schoolEndorsementRequired", isOjt && input.schoolEndorsementRequired);
        pendingEdit.put("description", input.description.trim());
        pendingEdit.put("responsibilities", input.responsibilities.trim());
        pendingEdit.put("qualifications", input.qualifications.trim());
        pendingEdit.put("applicationDeadline", input.applicationDeadline);
        pendingEdit.put("startDate", input.startDate);
        pendingEdit.put("endDate", input.endDate);
        pendingEdit.put("workDays", workDayList);
        pendingEdit.put("startTime", input.startTime);
        pendingEdit.put("endTime", input.endTime);
        pendingEdit.put("hoursPerWeek", hoursPerWeek);
        pendingEdit.put("scheduleText", buildScheduleText(workDayList, input.startTime, input.endTime));
        pendingEdit.put("location", input.location.trim());
        pendingEdit.put("latitude", input.latitude);
        pendingEdit.put("longitude", input.longitude);
        pendingEdit.put("slotsNeeded", input.slotsNeeded != null ? input.slotsNeeded : 1);
        pendingEdit.put("minimumAge", effectiveMinAge);
        pendingEdit.put("maximumAge", isSpes ? input.maximumAge : null);
        pendingEdit.put("isHazardous", input.isHazardous);
        pendingEdit.put("belowMinimumWageWarning", !isOjt && belowMinWageWarning);

        List<Map<String, Object>> serializedQuestions = new ArrayList<>();
        for (Job.ScreeningQuestion question : sanitizeScreeningQuestions(input.screeningQuestions)) {
            Map<String, Object> questionMap = new HashMap<>();
            questionMap.put("questionId", question.questionId);
            questionMap.put("questionText", question.questionText);
            questionMap.put("required", question.required);
            questionMap.put("knockoutExpectedAnswer", question.knockoutExpectedAnswer);
            serializedQuestions.add(questionMap);
        }
        pendingEdit.put("screeningQuestions", serializedQuestions);
        return pendingEdit;
    }
}
