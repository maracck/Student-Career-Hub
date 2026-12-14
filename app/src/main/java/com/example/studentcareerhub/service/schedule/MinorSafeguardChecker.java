package com.example.studentcareerhub.service.schedule;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Track C working-age, minor (RA 9231) and SPES safeguards. One place for the rules so that
 * apply (Track B), job posting (Track D), offer send and offer accept (Track G) never recompute
 * age or hour limits on their own.
 *
 * <p>Limits come from {@link AppConstants} and must still be confirmed with DOLE / PESO.
 * Results carry two kinds of text: student-facing reasons (may mention the student's age) and
 * employer-safe reasons (rule-focused, never the birth date, age or schedule).</p>
 */
public final class MinorSafeguardChecker {

    private static final int NIGHT_WINDOW_START_MINUTE = AppConstants.MINOR_NIGHT_WINDOW_START_HOUR * 60;
    private static final int NIGHT_WINDOW_END_MINUTE = AppConstants.MINOR_NIGHT_WINDOW_END_HOUR * 60;

    public static final String SPES_OTHER_CONDITIONS_NOTICE =
            "SPES eligibility also depends on other conditions (for example enrollment status and family income) checked by PESO. The age range is only a partial check.";

    public static final String MINOR_APPLICANT_NOTICE = String.format(Locale.US,
            "You are under 18 on the job's start date. Under RA 9231 safeguards you can only work between %s and %s, up to %d hours a day and %d hours a week, and never in hazardous work. No DOLE work permit is asked for applicants aged 15 to 17.",
            ScheduleTimeUtil.formatDisplayTime(NIGHT_WINDOW_END_MINUTE),
            ScheduleTimeUtil.formatDisplayTime(NIGHT_WINDOW_START_MINUTE),
            AppConstants.MINOR_MAX_HOURS_PER_DAY,
            AppConstants.MINOR_MAX_HOURS_PER_WEEK);

    private MinorSafeguardChecker() {}

    /** Outcome of a safeguard check. */
    public static final class SafeguardResult {
        public final boolean allowed;
        public final boolean birthDateMissing;
        public final boolean isMinorOnEffectiveDate;
        @Nullable public final Integer ageOnEffectiveDate;
        /** Student-facing reasons that block the action. */
        @NonNull public final List<String> blockReasons;
        /** Rule-focused reasons safe to show an employer (no age, birth date or schedule). */
        @NonNull public final List<String> employerSafeReasons;
        /** Student-facing notices that do not block. */
        @NonNull public final List<String> notices;

        SafeguardResult(
                boolean birthDateMissing,
                boolean isMinorOnEffectiveDate,
                @Nullable Integer ageOnEffectiveDate,
                @NonNull List<String> blockReasons,
                @NonNull List<String> employerSafeReasons,
                @NonNull List<String> notices) {
            this.allowed = blockReasons.isEmpty();
            this.birthDateMissing = birthDateMissing;
            this.isMinorOnEffectiveDate = isMinorOnEffectiveDate;
            this.ageOnEffectiveDate = ageOnEffectiveDate;
            this.blockReasons = Collections.unmodifiableList(new ArrayList<>(blockReasons));
            this.employerSafeReasons = Collections.unmodifiableList(new ArrayList<>(employerSafeReasons));
            this.notices = Collections.unmodifiableList(new ArrayList<>(notices));
        }

        @Nullable
        public String firstBlockReason() {
            return blockReasons.isEmpty() ? null : blockReasons.get(0);
        }

        /** One message an employer may see when sending is blocked. */
        @NonNull
        public String employerSafeSummary() {
            StringBuilder summary = new StringBuilder(
                    "These offer terms can't be sent to this applicant because they break working-age safeguards (RA 9231 / SPES rules). Adjust the terms and try again:");
            for (String employerSafeReason : employerSafeReasons) {
                summary.append("\n• ").append(employerSafeReason);
            }
            return summary.toString();
        }
    }

    // ── Age helpers (exposed so other tracks never recompute age) ──

    /** Completed years of age on {@code targetDate}. */
    public static int ageOnDate(@NonNull Date birthDate, @NonNull Date targetDate) {
        Calendar birthCalendar = Calendar.getInstance();
        birthCalendar.setTime(birthDate);
        Calendar targetCalendar = Calendar.getInstance();
        targetCalendar.setTime(targetDate);
        int completedYears = targetCalendar.get(Calendar.YEAR) - birthCalendar.get(Calendar.YEAR);
        int targetMonth = targetCalendar.get(Calendar.MONTH);
        int birthMonth = birthCalendar.get(Calendar.MONTH);
        if (targetMonth < birthMonth
                || (targetMonth == birthMonth
                && targetCalendar.get(Calendar.DAY_OF_MONTH) < birthCalendar.get(Calendar.DAY_OF_MONTH))) {
            completedYears--;
        }
        return completedYears;
    }

    /** Student's age on {@code targetDate}, or null when the birth date is missing. */
    @Nullable
    public static Integer ageOnDate(@Nullable Student student, @NonNull Date targetDate) {
        if (student == null || student.birthDate == null) return null;
        return ageOnDate(student.birthDate, targetDate);
    }

    /** True when the student is under 18 today. False when the birth date is missing. */
    public static boolean isMinor(@Nullable Student student) {
        return isMinorOnDate(student, new Date());
    }

    /** True when the student is under 18 on {@code targetDate}. False when the birth date is missing. */
    public static boolean isMinorOnDate(@Nullable Student student, @NonNull Date targetDate) {
        Integer age = ageOnDate(student, targetDate);
        return age != null && age < AppConstants.MINOR_AGE_THRESHOLD;
    }

    /**
     * Date on which age is evaluated: the work start date, but never earlier than today, so a
     * student who turns 18 before the job starts is not restricted wrongly, and a job that
     * already started is judged by the student's age now.
     */
    @NonNull
    public static Date effectiveAgeDate(@Nullable Date workStartDate, @Nullable Date now) {
        Date today = now != null ? now : new Date();
        if (workStartDate == null || workStartDate.before(today)) return today;
        return workStartDate;
    }

    // ── Hour limit rules (also used by Track D when a job is posted) ──

    /**
     * Returns the under-18 hour violations of a schedule: night window, daily and weekly limits.
     * Empty when the schedule is within the limits or too incomplete to judge.
     */
    @NonNull
    public static List<String> minorHourViolations(
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime,
            double hoursPerWeek) {
        List<String> violations = new ArrayList<>();
        Set<String> workDayCodes = ScheduleTimeUtil.normalizeDays(workDays);
        Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(startTime);
        Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(endTime);
        double dailyHours = -1;

        if (startMinute != null && endMinute != null) {
            boolean runsOvernight = endMinute <= startMinute;
            boolean startsBeforeMorning = startMinute < NIGHT_WINDOW_END_MINUTE;
            boolean endsAfterNightStarts = endMinute > NIGHT_WINDOW_START_MINUTE;
            if (runsOvernight || startsBeforeMorning || endsAfterNightStarts) {
                violations.add(String.format(Locale.US,
                        "Work between %s and %s is not allowed for workers under 18.",
                        ScheduleTimeUtil.formatDisplayTime(NIGHT_WINDOW_START_MINUTE),
                        ScheduleTimeUtil.formatDisplayTime(NIGHT_WINDOW_END_MINUTE)));
            }
            dailyHours = ScheduleTimeUtil.shiftLengthMinutes(startMinute, endMinute) / 60.0;
        } else if (hoursPerWeek > 0 && !workDayCodes.isEmpty()) {
            dailyHours = hoursPerWeek / workDayCodes.size();
        }

        if (dailyHours > AppConstants.MINOR_MAX_HOURS_PER_DAY) {
            violations.add(String.format(Locale.US,
                    "Shifts longer than %d hours a day are not allowed for workers under 18 (this schedule is %s hours).",
                    AppConstants.MINOR_MAX_HOURS_PER_DAY, formatHours(dailyHours)));
        }

        double weeklyHours = hoursPerWeek;
        if (dailyHours > 0 && !workDayCodes.isEmpty()) {
            weeklyHours = Math.max(weeklyHours, dailyHours * workDayCodes.size());
        }
        if (weeklyHours > AppConstants.MINOR_MAX_HOURS_PER_WEEK) {
            violations.add(String.format(Locale.US,
                    "More than %d hours a week is not allowed for workers under 18 (this schedule is %s hours).",
                    AppConstants.MINOR_MAX_HOURS_PER_WEEK, formatHours(weeklyHours)));
        }
        return violations;
    }

    @NonNull
    public static List<String> minorHourViolations(@Nullable Job job) {
        if (job == null) return new ArrayList<>();
        return minorHourViolations(job.workDays, job.startTime, job.endTime, job.hoursPerWeek);
    }

    /**
     * True when the job must be 18+ (hazardous or hours outside the minor limits). Track D uses
     * this to force and lock {@code minimumAge = 18} on the job form.
     */
    public static boolean jobRequiresAdult(@Nullable Job job) {
        return job != null && (job.isHazardous || !minorHourViolations(job).isEmpty());
    }

    // ── SPES duration ──

    /**
     * Returns a violation message when a SPES job's working days fall outside
     * {@link AppConstants#SPES_MIN_WORKING_DAYS}..{@link AppConstants#SPES_MAX_WORKING_DAYS},
     * or null when it is within limits, not SPES, or the dates are incomplete.
     */
    @Nullable
    public static String spesDurationViolation(
            @Nullable String jobType,
            @Nullable Date startDate,
            @Nullable Date endDate,
            @Nullable List<String> workDays) {
        if (!AppConstants.JOB_TYPE_SPES.equals(jobType)) return null;
        int workingDayCount = ScheduleTimeUtil.countWorkingDays(startDate, endDate, workDays);
        if (workingDayCount < 0) return null;
        if (workingDayCount < AppConstants.SPES_MIN_WORKING_DAYS
                || workingDayCount > AppConstants.SPES_MAX_WORKING_DAYS) {
            return String.format(Locale.US,
                    "SPES employment must run %d to %d working days; these dates give %d working days.",
                    AppConstants.SPES_MIN_WORKING_DAYS, AppConstants.SPES_MAX_WORKING_DAYS, workingDayCount);
        }
        return null;
    }

    // ── Touchpoint checks ──

    /**
     * Apply-time check. Blocks below the minimum working age, below the job's minimum age, above
     * the job's maximum age, and for under-18 applicants when the job is hazardous or its hours
     * break the minor limits. SPES duration problems are a notice here (the job form blocks them).
     */
    @NonNull
    public static SafeguardResult checkApplyEligibility(
            @Nullable Student student,
            @Nullable Job job,
            @Nullable Date now) {
        List<String> blockReasons = new ArrayList<>();
        List<String> employerSafeReasons = new ArrayList<>();
        List<String> notices = new ArrayList<>();

        if (student == null || student.birthDate == null) {
            blockReasons.add("Please add your birth date in My Data before applying, so working-age rules can be checked.");
            return new SafeguardResult(true, false, null, blockReasons, employerSafeReasons, notices);
        }

        Date ageDate = effectiveAgeDate(job != null ? job.startDate : null, now);
        int age = ageOnDate(student.birthDate, ageDate);
        boolean isMinorApplicant = age < AppConstants.MINOR_AGE_THRESHOLD;

        addAgeRangeBlocks(job, age, blockReasons, employerSafeReasons);

        if (job != null && isMinorApplicant && blockReasons.isEmpty()) {
            addMinorTermBlocks(job.isHazardous, minorHourViolations(job), blockReasons, employerSafeReasons);
        }

        if (isMinorApplicant && blockReasons.isEmpty()) {
            notices.add(MINOR_APPLICANT_NOTICE);
        }
        if (job != null && AppConstants.JOB_TYPE_SPES.equals(job.jobType)) {
            notices.add(SPES_OTHER_CONDITIONS_NOTICE);
            String spesViolation = spesDurationViolation(job.jobType, job.startDate, job.endDate, job.workDays);
            if (spesViolation != null) {
                notices.add(spesViolation + " Check with the employer or PESO before relying on this as SPES work.");
            }
        }
        return new SafeguardResult(false, isMinorApplicant, age, blockReasons, employerSafeReasons, notices);
    }

    /**
     * Offer-time check used both when the employer sends an offer and when the student accepts it.
     * Offer terms override the job's schedule where they are filled in. A violation blocks.
     */
    @NonNull
    public static SafeguardResult checkOfferTerms(
            @Nullable Student student,
            @Nullable Job job,
            @Nullable Application.Offer offerTerms,
            @Nullable Date now) {
        List<String> blockReasons = new ArrayList<>();
        List<String> employerSafeReasons = new ArrayList<>();
        List<String> notices = new ArrayList<>();

        List<String> offerWorkDays = offerTerms != null && offerTerms.workDays != null && !offerTerms.workDays.isEmpty()
                ? offerTerms.workDays
                : (job != null ? job.workDays : null);
        String offerStartTime = offerTerms != null && !ScheduleTimeUtil.isBlank(offerTerms.startTime)
                ? offerTerms.startTime
                : (job != null ? job.startTime : null);
        String offerEndTime = offerTerms != null && !ScheduleTimeUtil.isBlank(offerTerms.endTime)
                ? offerTerms.endTime
                : (job != null ? job.endTime : null);
        double offerHoursPerWeek = offerTerms != null && offerTerms.hoursPerWeek > 0
                ? offerTerms.hoursPerWeek
                : (job != null ? job.hoursPerWeek : 0);
        Date offerStartDate = offerTerms != null && offerTerms.startDate != null
                ? offerTerms.startDate
                : (job != null ? job.startDate : null);

        String spesViolation = spesDurationViolation(
                job != null ? job.jobType : null, offerStartDate, job != null ? job.endDate : null, offerWorkDays);
        if (spesViolation != null) {
            blockReasons.add(spesViolation);
            employerSafeReasons.add(spesViolation);
        }

        if (student == null || student.birthDate == null) {
            notices.add("The applicant's birth date is missing, so working-age rules could not be checked.");
            return new SafeguardResult(true, false, null, blockReasons, employerSafeReasons, notices);
        }

        int age = ageOnDate(student.birthDate, effectiveAgeDate(offerStartDate, now));
        boolean isMinorApplicant = age < AppConstants.MINOR_AGE_THRESHOLD;

        addAgeRangeBlocks(job, age, blockReasons, employerSafeReasons);
        if (isMinorApplicant) {
            addMinorTermBlocks(
                    job != null && job.isHazardous,
                    minorHourViolations(offerWorkDays, offerStartTime, offerEndTime, offerHoursPerWeek),
                    blockReasons,
                    employerSafeReasons);
            if (blockReasons.isEmpty()) notices.add(MINOR_APPLICANT_NOTICE);
        }
        return new SafeguardResult(false, isMinorApplicant, age, blockReasons, employerSafeReasons, notices);
    }

    private static void addAgeRangeBlocks(
            @Nullable Job job,
            int age,
            @NonNull List<String> blockReasons,
            @NonNull List<String> employerSafeReasons) {
        if (age < AppConstants.MINIMUM_WORKING_AGE) {
            blockReasons.add(String.format(Locale.US,
                    "You must be at least %d years old to work (you will be %d on the start date).",
                    AppConstants.MINIMUM_WORKING_AGE, age));
            employerSafeReasons.add(String.format(Locale.US,
                    "The applicant does not meet the minimum working age of %d.", AppConstants.MINIMUM_WORKING_AGE));
            return;
        }
        if (job == null) return;
        int requiredMinimumAge = Math.max(AppConstants.MINIMUM_WORKING_AGE, job.minimumAge);
        if (age < requiredMinimumAge) {
            blockReasons.add(String.format(Locale.US,
                    "This job is open to applicants aged %d and above by the start date (you will be %d).",
                    requiredMinimumAge, age));
            employerSafeReasons.add(String.format(Locale.US,
                    "The applicant does not meet this job's minimum age of %d.", requiredMinimumAge));
        }
        if (job.maximumAge != null && job.maximumAge > 0 && age > job.maximumAge) {
            String spesHint = AppConstants.JOB_TYPE_SPES.equals(job.jobType)
                    ? " (SPES covers ages " + AppConstants.MINIMUM_WORKING_AGE + " to " + AppConstants.SPES_MAXIMUM_AGE + ")"
                    : "";
            blockReasons.add(String.format(Locale.US,
                    "This job has a maximum age of %d%s; you will be %d on the start date.",
                    job.maximumAge, spesHint, age));
            employerSafeReasons.add(String.format(Locale.US,
                    "The applicant is above this job's maximum age of %d.", job.maximumAge));
        }
    }

    private static void addMinorTermBlocks(
            boolean isHazardous,
            @NonNull List<String> hourViolations,
            @NonNull List<String> blockReasons,
            @NonNull List<String> employerSafeReasons) {
        if (isHazardous) {
            blockReasons.add("Hazardous work is closed to workers under 18 (RA 9231).");
            employerSafeReasons.add("Hazardous work is not allowed for this applicant (RA 9231).");
        }
        for (String hourViolation : hourViolations) {
            blockReasons.add(hourViolation);
            employerSafeReasons.add(hourViolation.replace("workers under 18", "this applicant"));
        }
    }

    @NonNull
    static String formatHours(double hours) {
        if (Math.abs(hours - Math.round(hours)) < 0.05) return String.valueOf(Math.round(hours));
        return String.format(Locale.US, "%.1f", hours);
    }
}
