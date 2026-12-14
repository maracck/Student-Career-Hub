package com.example.studentcareerhub.ui.student;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java Track B preflight helper for student verification gating, working-age and minor
 * safeguard validation, schedule conflict evaluation, knockout screening checks, and schedule
 * formatting. Free of Android framework dependencies so it can be unit tested directly on the JVM.
 */
public final class ApplyPreflightHelper {

    public static final String AUDIT_RESUME_GENERATED = "RESUME_GENERATED";
    public static final String AUDIT_RESUME_UPLOADED = "RESUME_UPLOADED";
    public static final String AUDIT_RESUME_REMOVED = "RESUME_REMOVED";
    public static final String AUDIT_CONTACT_UPDATED = "CONTACT_UPDATED";
    public static final String AUDIT_PRIVACY_CONSENT_ACCEPTED = "PRIVACY_CONSENT_ACCEPTED";

    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final int NIGHT_START_MINUTES = AppConstants.MINOR_NIGHT_WINDOW_START_HOUR * 60; // 22:00 -> 1320
    private static final int NIGHT_END_MINUTES = AppConstants.MINOR_NIGHT_WINDOW_END_HOUR * 60;     // 06:00 -> 360
    private static final Pattern TIME_PATTERN = Pattern.compile(
            "^\\s*(\\d{1,2}):(\\d{2})(?:\\s*([AaPp][Mm]))?\\s*$");

    private ApplyPreflightHelper() {}

    public enum VerificationState {
        VERIFIED,
        NOT_SUBMITTED,
        PENDING,
        REJECTED
    }

    public static final class VerificationGateResult {
        @NonNull public final VerificationState state;
        public final boolean canApply;
        @NonNull public final String title;
        @NonNull public final String message;
        @NonNull public final String actionLabel;

        public VerificationGateResult(
                @NonNull VerificationState state,
                boolean canApply,
                @NonNull String title,
                @NonNull String message,
                @NonNull String actionLabel) {
            this.state = state;
            this.canApply = canApply;
            this.title = title;
            this.message = message;
            this.actionLabel = actionLabel;
        }
    }

    public static final class AgeEligibilityResult {
        public final boolean allowed;
        public final boolean isMinorApplicant;
        public final int ageOnStartDate;
        @Nullable public final String blockReason;

        public AgeEligibilityResult(
                boolean allowed,
                boolean isMinorApplicant,
                int ageOnStartDate,
                @Nullable String blockReason) {
            this.allowed = allowed;
            this.isMinorApplicant = isMinorApplicant;
            this.ageOnStartDate = ageOnStartDate;
            this.blockReason = blockReason;
        }

        public static AgeEligibilityResult allowed(int ageOnStartDate, boolean isMinorApplicant) {
            return new AgeEligibilityResult(true, isMinorApplicant, ageOnStartDate, null);
        }

        public static AgeEligibilityResult blocked(int ageOnStartDate, @NonNull String reason) {
            return new AgeEligibilityResult(false, false, ageOnStartDate, reason);
        }
    }

    public static final class ConflictReport {
        @NonNull public final List<String> strongBlockingWarnings;
        @NonNull public final List<String> interviewWarnings;
        @NonNull public final List<String> pendingNotices;
        @Nullable public final String hoursWarning;

        public ConflictReport(
                @NonNull List<String> strongBlockingWarnings,
                @NonNull List<String> interviewWarnings,
                @NonNull List<String> pendingNotices,
                @Nullable String hoursWarning) {
            this.strongBlockingWarnings = Collections.unmodifiableList(new ArrayList<>(strongBlockingWarnings));
            this.interviewWarnings = Collections.unmodifiableList(new ArrayList<>(interviewWarnings));
            this.pendingNotices = Collections.unmodifiableList(new ArrayList<>(pendingNotices));
            this.hoursWarning = hoursWarning;
        }

        public boolean hasAnyWarnings() {
            return !strongBlockingWarnings.isEmpty()
                    || !interviewWarnings.isEmpty()
                    || !pendingNotices.isEmpty()
                    || (hoursWarning != null && !hoursWarning.trim().isEmpty());
        }
    }

    /**
     * Evaluates whether the student has completed admin school-ID verification required by
     * both Track B UI gates and {@code firestore.rules}.
     */
    @NonNull
    public static VerificationGateResult evaluateStudentVerification(@Nullable Student student) {
        if (student != null && student.isVerified) {
            return new VerificationGateResult(
                    VerificationState.VERIFIED,
                    true,
                    "Verified Student",
                    "School ID reviewed by the admin.",
                    "Verified");
        }

        String status = student != null && student.verificationStatus != null
                ? student.verificationStatus.trim().toUpperCase(Locale.US)
                : AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED;

        if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) {
            return new VerificationGateResult(
                    VerificationState.PENDING,
                    false,
                    "Verification Under Review",
                    "Your verification is being reviewed. You can keep browsing and saving jobs while an admin reviews your school ID.",
                    "Check Status");
        }

        if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)) {
            String reason = student != null && !isBlank(student.verificationRejectedReason)
                    ? "Reason: " + student.verificationRejectedReason.trim()
                    + "\n\nPlease upload a clear school ID to resubmit for review."
                    : "Your school ID verification was rejected. Please resubmit a clear photo or PDF of your school ID.";
            return new VerificationGateResult(
                    VerificationState.REJECTED,
                    false,
                    "Verification Rejected",
                    reason,
                    "Resubmit School ID");
        }

        return new VerificationGateResult(
                VerificationState.NOT_SUBMITTED,
                false,
                "Verify Your School ID to Apply",
                "Only verified students can submit applications. Verify your school ID to apply — you can continue browsing jobs anytime.",
                "Verify School ID");
    }

    /**
     * Computes completed years of age on {@code targetDate} (for example, a job's start date).
     */
    public static int computeAgeOnDate(@NonNull Date birthDate, @NonNull Date targetDate) {
        Calendar birthCal = Calendar.getInstance();
        birthCal.setTime(birthDate);

        Calendar targetCal = Calendar.getInstance();
        targetCal.setTime(targetDate);

        int age = targetCal.get(Calendar.YEAR) - birthCal.get(Calendar.YEAR);
        int targetMonth = targetCal.get(Calendar.MONTH);
        int birthMonth = birthCal.get(Calendar.MONTH);
        if (targetMonth < birthMonth
                || (targetMonth == birthMonth
                && targetCal.get(Calendar.DAY_OF_MONTH) < birthCal.get(Calendar.DAY_OF_MONTH))) {
            age--;
        }
        return age;
    }

    /**
     * Returns true when the person is strictly under 18 on {@code targetDate}.
     */
    public static boolean isMinorOnDate(@Nullable Date birthDate, @NonNull Date targetDate) {
        if (birthDate == null) return false;
        return computeAgeOnDate(birthDate, targetDate) < AppConstants.MINOR_AGE_THRESHOLD;
    }

    /**
     * Validates working-age eligibility and minor (15-17) safeguards on the job's start date.
     * Blocking rules match Track C and RA 9231 / SPES thresholds from {@link AppConstants}.
     */
    @NonNull
    public static AgeEligibilityResult evaluateAgeAndMinorEligibility(
            @Nullable Student student,
            @Nullable Job job,
            @Nullable Date referenceTime) {
        if (student == null || student.birthDate == null) {
            return AgeEligibilityResult.blocked(
                    0,
                    "Please add your birth date in My Data & Privacy before applying.");
        }

        Date effectiveDate = MinorSafeguardChecker.effectiveAgeDate(
                job != null ? job.startDate : null, referenceTime);
        int ageOnStart = computeAgeOnDate(student.birthDate, effectiveDate);

        if (ageOnStart < AppConstants.MINIMUM_WORKING_AGE) {
            return AgeEligibilityResult.blocked(
                    ageOnStart,
                    "Applicants must be at least " + AppConstants.MINIMUM_WORKING_AGE
                            + " years old to apply for jobs.");
        }

        if (job != null) {
            int requiredMinAge = Math.max(AppConstants.MINIMUM_WORKING_AGE, job.minimumAge);
            if (ageOnStart < requiredMinAge) {
                return AgeEligibilityResult.blocked(
                        ageOnStart,
                        "This job requires applicants to be at least " + requiredMinAge
                                + " years old by the start date.");
            }
            if (job.maximumAge != null && ageOnStart > job.maximumAge) {
                return AgeEligibilityResult.blocked(
                        ageOnStart,
                        "This job has a maximum age limit of " + job.maximumAge
                                + " years old (for example, SPES eligibility is 15 to 30).");
            }

            if (ageOnStart < AppConstants.MINOR_AGE_THRESHOLD) {
                if (job.isHazardous) {
                    return AgeEligibilityResult.blocked(
                            ageOnStart,
                            "Hazardous jobs are restricted to applicants aged 18 and above.");
                }

                Integer startMinutes = parseMinutesOfDay(job.startTime);
                Integer endMinutes = parseMinutesOfDay(job.endTime);

                if (startMinutes != null && endMinutes != null) {
                    if (endMinutes <= startMinutes
                            || startMinutes < NIGHT_END_MINUTES
                            || endMinutes > NIGHT_START_MINUTES) {
                        return AgeEligibilityResult.blocked(
                                ageOnStart,
                                "Workers under 18 cannot work during the night window (10:00 PM to 6:00 AM) under RA 9231 guidelines.");
                    }

                    double shiftDailyHours = (endMinutes - startMinutes) / 60.0;
                    if (shiftDailyHours > AppConstants.MINOR_MAX_HOURS_PER_DAY) {
                        return AgeEligibilityResult.blocked(
                                ageOnStart,
                                "Workers under 18 cannot work more than "
                                        + AppConstants.MINOR_MAX_HOURS_PER_DAY
                                        + " hours per day under RA 9231 guidelines.");
                    }

                    if (job.workDays != null && !job.workDays.isEmpty()) {
                        double derivedWeeklyHours = shiftDailyHours * job.workDays.size();
                        if (derivedWeeklyHours > AppConstants.MINOR_MAX_HOURS_PER_WEEK) {
                            return AgeEligibilityResult.blocked(
                                    ageOnStart,
                                    "Workers under 18 cannot work more than "
                                            + AppConstants.MINOR_MAX_HOURS_PER_WEEK
                                            + " hours per week under RA 9231 guidelines.");
                        }
                    }
                }

                if (job.hoursPerWeek > 0 && job.workDays != null && !job.workDays.isEmpty()) {
                    double avgDailyHours = job.hoursPerWeek / job.workDays.size();
                    if (avgDailyHours > AppConstants.MINOR_MAX_HOURS_PER_DAY) {
                        return AgeEligibilityResult.blocked(
                                ageOnStart,
                                "Workers under 18 cannot work more than "
                                        + AppConstants.MINOR_MAX_HOURS_PER_DAY
                                        + " hours per day under RA 9231 guidelines.");
                    }
                }

                if (job.hoursPerWeek > AppConstants.MINOR_MAX_HOURS_PER_WEEK) {
                    return AgeEligibilityResult.blocked(
                            ageOnStart,
                            "Workers under 18 cannot work more than "
                                    + AppConstants.MINOR_MAX_HOURS_PER_WEEK
                                    + " hours per week under RA 9231 guidelines.");
                }
            }
        }

        boolean isMinor = ageOnStart < AppConstants.MINOR_AGE_THRESHOLD;
        return AgeEligibilityResult.allowed(ageOnStart, isMinor);
    }

    /**
     * Evaluates class-schedule overlaps, existing application overlaps across conflict tiers,
     * and weekly working-hour caps without ever throwing on missing/stubbed Track C fields.
     */
    @NonNull
    public static ConflictReport evaluateScheduleConflicts(
            @Nullable Student student,
            @Nullable Job targetJob,
            @Nullable List<Application> existingApplications,
            @Nullable Date referenceTime) {
        List<String> strongBlocking = new ArrayList<>();
        List<String> interviewWarnings = new ArrayList<>();
        List<String> pendingNotices = new ArrayList<>();

        if (targetJob == null) {
            return new ConflictReport(strongBlocking, interviewWarnings, pendingNotices, null);
        }

        Date now = referenceTime != null ? referenceTime : new Date();
        Set<String> jobDays = normalizeDays(targetJob.workDays);
        Integer jobStartMinutes = parseMinutesOfDay(targetJob.startTime);
        Integer jobEndMinutes = parseMinutesOfDay(targetJob.endTime);

        if (student != null && student.classSchedule != null && !jobDays.isEmpty()
                && jobStartMinutes != null && jobEndMinutes != null) {
            for (Student.ScheduleBlock classBlock : student.classSchedule) {
                if (classBlock == null) continue;
                String classDay = normalizeDay(classBlock.dayOfWeek);
                if (classDay == null || !jobDays.contains(classDay)) continue;

                Integer classStart = parseMinutesOfDay(classBlock.startTime);
                Integer classEnd = parseMinutesOfDay(classBlock.endTime);
                if (classStart == null || classEnd == null) continue;

                if (timeWindowsOverlap(jobStartMinutes, jobEndMinutes, classStart, classEnd)) {
                    String label = !isBlank(classBlock.label) ? classBlock.label.trim() : "Class";
                    strongBlocking.add("Class schedule (" + label + "): " + classDay + " "
                            + formatTimeRange(classBlock.startTime, classBlock.endTime));
                }
            }
        }

        double committedHoursPerWeek = 0.0;
        if (existingApplications != null) {
            for (Application existingApp : existingApplications) {
                if (existingApp == null) continue;
                if (!isBlank(targetJob.jobId) && targetJob.jobId.equals(existingApp.jobId)) {
                    continue;
                }

                String tier = ApplicationStatusRules.getConflictTier(existingApp, now);
                if (AppConstants.CONFLICT_TIER_NONE.equals(tier)) {
                    continue;
                }

                if (AppConstants.CONFLICT_TIER_COMMITTED.equals(tier)) {
                    double appHours = existingApp.offer != null && existingApp.offer.hoursPerWeek > 0
                            ? existingApp.offer.hoursPerWeek
                            : existingApp.hoursPerWeek;
                    if (appHours > 0) {
                        committedHoursPerWeek += appHours;
                    }
                }

                List<String> appDaysList = existingApp.offer != null
                        && existingApp.offer.workDays != null
                        && !existingApp.offer.workDays.isEmpty()
                        ? existingApp.offer.workDays
                        : existingApp.workDays;
                String appStartRaw = existingApp.offer != null && !isBlank(existingApp.offer.startTime)
                        ? existingApp.offer.startTime
                        : existingApp.startTime;
                String appEndRaw = existingApp.offer != null && !isBlank(existingApp.offer.endTime)
                        ? existingApp.offer.endTime
                        : existingApp.endTime;
                Date appStartDate = existingApp.offer != null && existingApp.offer.startDate != null
                        ? existingApp.offer.startDate
                        : existingApp.startDate;
                Date appEndDate = existingApp.endDate;

                if (!datesOverlap(targetJob.startDate, targetJob.endDate, appStartDate, appEndDate)) {
                    continue;
                }

                Set<String> appDays = normalizeDays(appDaysList);
                if (jobDays.isEmpty() || appDays.isEmpty()) {
                    continue;
                }

                Set<String> sharedDays = new LinkedHashSet<>();
                for (String day : jobDays) {
                    if (appDays.contains(day)) {
                        sharedDays.add(day);
                    }
                }
                if (sharedDays.isEmpty()) {
                    continue;
                }

                Integer appStartMinutes = parseMinutesOfDay(appStartRaw);
                Integer appEndMinutes = parseMinutesOfDay(appEndRaw);
                if (jobStartMinutes == null || jobEndMinutes == null
                        || appStartMinutes == null || appEndMinutes == null) {
                    continue;
                }

                if (!timeWindowsOverlap(jobStartMinutes, jobEndMinutes, appStartMinutes, appEndMinutes)) {
                    continue;
                }

                String jobLabel = !isBlank(existingApp.jobTitle)
                        ? existingApp.jobTitle.trim()
                        : "Another job";
                String statusLabel = AppConstants.getStudentStatusLabel(existingApp.status);
                String detail = jobLabel + " (" + statusLabel + "): "
                        + joinDays(sharedDays) + " " + formatTimeRange(appStartRaw, appEndRaw);

                if (AppConstants.CONFLICT_TIER_COMMITTED.equals(tier)
                        || AppConstants.CONFLICT_TIER_OPEN_OFFER.equals(tier)) {
                    strongBlocking.add(detail);
                } else if (AppConstants.CONFLICT_TIER_INTERVIEW_STAGE.equals(tier)) {
                    interviewWarnings.add(detail);
                } else if (AppConstants.CONFLICT_TIER_PENDING.equals(tier)) {
                    pendingNotices.add(detail);
                }
            }
        }

        String hoursWarning = null;
        if (student != null && student.maxHoursPerWeek > 0 && targetJob.hoursPerWeek > 0) {
            double totalHours = committedHoursPerWeek + targetJob.hoursPerWeek;
            if (totalHours > student.maxHoursPerWeek) {
                hoursWarning = String.format(
                        Locale.US,
                        "Combined weekly hours (%.1f hrs/wk across committed jobs and this posting) exceed your preferred maximum of %d hrs/wk.",
                        totalHours,
                        student.maxHoursPerWeek);
            }
        }

        return new ConflictReport(strongBlocking, interviewWarnings, pendingNotices, hoursWarning);
    }

    /**
     * Resolves a stable key for storing and retrieving a {@link Job.ScreeningQuestion} answer.
     */
    @NonNull
    public static String resolveQuestionKey(@NonNull Job.ScreeningQuestion question, int index) {
        if (!isBlank(question.questionId)) {
            return question.questionId.trim();
        }
        if (!isBlank(question.questionText)) {
            return question.questionText.trim();
        }
        return "question_" + index;
    }

    /**
     * Returns true if any screening question has a {@code knockoutExpectedAnswer} that the
     * student's submitted answer failed to match (case-insensitive, trimmed).
     */
    public static boolean hasKnockoutMismatch(
            @Nullable List<Job.ScreeningQuestion> questions,
            @Nullable Map<String, String> answers) {
        if (questions == null || questions.isEmpty()) {
            return false;
        }
        for (int index = 0; index < questions.size(); index++) {
            Job.ScreeningQuestion question = questions.get(index);
            if (question == null || isBlank(question.knockoutExpectedAnswer)) {
                continue;
            }
            String expected = question.knockoutExpectedAnswer.trim();
            String key = resolveQuestionKey(question, index);
            String provided = answers != null ? answers.get(key) : null;
            if (provided == null && !isBlank(question.questionText)) {
                provided = answers != null ? answers.get(question.questionText.trim()) : null;
            }
            if (provided == null || !expected.equalsIgnoreCase(provided.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Formats a concise single-line or multi-detail summary of a job's schedule fields.
     */
    @NonNull
    public static String formatJobScheduleSummary(@Nullable Job job) {
        if (job == null) return "Schedule to be confirmed";
        List<String> parts = new ArrayList<>();
        if (job.workDays != null && !job.workDays.isEmpty()) {
            Set<String> normalized = normalizeDays(job.workDays);
            if (!normalized.isEmpty()) {
                parts.add(joinDays(normalized));
            }
        }
        if (!isBlank(job.startTime) && !isBlank(job.endTime)) {
            parts.add(formatTimeRange(job.startTime, job.endTime));
        }
        if (job.hoursPerWeek > 0) {
            if (Math.abs(job.hoursPerWeek - Math.round(job.hoursPerWeek)) < 0.05) {
                parts.add(Math.round(job.hoursPerWeek) + " hrs/wk");
            } else {
                parts.add(String.format(Locale.US, "%.1f hrs/wk", job.hoursPerWeek));
            }
        }
        if (job.startDate != null || job.endDate != null) {
            SimpleDateFormat dateFormat = new SimpleDateFormat("MMM d, yyyy", Locale.US);
            if (job.startDate != null && job.endDate != null) {
                parts.add(dateFormat.format(job.startDate) + " – " + dateFormat.format(job.endDate));
            } else if (job.startDate != null) {
                parts.add("Starts " + dateFormat.format(job.startDate));
            } else {
                parts.add("Until " + dateFormat.format(job.endDate));
            }
        }
        if (!parts.isEmpty()) {
            return joinWithBullet(parts);
        }
        if (!isBlank(job.scheduleText)) {
            return job.scheduleText.trim();
        }
        return "Schedule flexible / to be discussed";
    }

    @Nullable
    public static Integer parseMinutesOfDay(@Nullable String rawTime) {
        if (isBlank(rawTime)) return null;
        Matcher matcher = TIME_PATTERN.matcher(rawTime);
        if (!matcher.matches()) return null;

        int hours = Integer.parseInt(matcher.group(1));
        int minutes = Integer.parseInt(matcher.group(2));
        String amPm = matcher.group(3);

        if (minutes < 0 || minutes >= 60) return null;

        if (amPm != null) {
            if (hours < 1 || hours > 12) return null;
            boolean isPm = "PM".equalsIgnoreCase(amPm);
            if (hours == 12) {
                hours = isPm ? 12 : 0;
            } else if (isPm) {
                hours += 12;
            }
        } else {
            if (hours < 0 || hours > 23) return null;
        }
        return (hours * 60) + minutes;
    }

    static boolean timeWindowsOverlap(int startA, int endA, int startB, int endB) {
        List<int[]> segmentsA = splitOvernightSegments(startA, endA);
        List<int[]> segmentsB = splitOvernightSegments(startB, endB);
        for (int[] segA : segmentsA) {
            for (int[] segB : segmentsB) {
                if (segA[0] < segB[1] && segB[0] < segA[1]) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<int[]> splitOvernightSegments(int startMinutes, int endMinutes) {
        List<int[]> segments = new ArrayList<>(2);
        if (endMinutes > startMinutes) {
            segments.add(new int[]{startMinutes, endMinutes});
        } else {
            segments.add(new int[]{startMinutes, MINUTES_PER_DAY});
            if (endMinutes > 0) {
                segments.add(new int[]{0, endMinutes});
            }
        }
        return segments;
    }

    static boolean datesOverlap(
            @Nullable Date startA,
            @Nullable Date endA,
            @Nullable Date startB,
            @Nullable Date endB) {
        if (startA == null && endA == null) return true;
        if (startB == null && endB == null) return true;

        long aStart = startA != null ? truncateToStartOfDay(startA) : Long.MIN_VALUE;
        long aEnd = endA != null ? truncateToEndOfDay(endA) : Long.MAX_VALUE;
        long bStart = startB != null ? truncateToStartOfDay(startB) : Long.MIN_VALUE;
        long bEnd = endB != null ? truncateToEndOfDay(endB) : Long.MAX_VALUE;

        return aStart <= bEnd && bStart <= aEnd;
    }

    private static long truncateToStartOfDay(@NonNull Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static long truncateToEndOfDay(@NonNull Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        cal.set(Calendar.MILLISECOND, 999);
        return cal.getTimeInMillis();
    }

    @NonNull
    public static Set<String> normalizeDays(@Nullable List<String> rawDays) {
        Set<String> normalized = new LinkedHashSet<>();
        if (rawDays == null) return normalized;
        for (String raw : rawDays) {
            String day = normalizeDay(raw);
            if (day != null) {
                normalized.add(day);
            }
        }
        return normalized;
    }

    @Nullable
    public static String normalizeDay(@Nullable String rawDay) {
        if (isBlank(rawDay)) return null;
        String token = rawDay.trim().toUpperCase(Locale.US);
        if (token.startsWith("MON")) return "MON";
        if (token.startsWith("TUE")) return "TUE";
        if (token.startsWith("WED")) return "WED";
        if (token.startsWith("THU")) return "THU";
        if (token.startsWith("FRI")) return "FRI";
        if (token.startsWith("SAT")) return "SAT";
        if (token.startsWith("SUN")) return "SUN";
        return token;
    }

    @NonNull
    private static String formatTimeRange(@Nullable String startTime, @Nullable String endTime) {
        String start = startTime != null ? startTime.trim() : "";
        String end = endTime != null ? endTime.trim() : "";
        if (!start.isEmpty() && !end.isEmpty()) {
            return start + "–" + end;
        }
        return !start.isEmpty() ? start : end;
    }

    @NonNull
    private static String joinDays(@NonNull Set<String> days) {
        StringBuilder builder = new StringBuilder();
        for (String day : days) {
            if (builder.length() > 0) builder.append("/");
            builder.append(day);
        }
        return builder.toString();
    }

    @NonNull
    private static String joinWithBullet(@NonNull List<String> items) {
        StringBuilder builder = new StringBuilder();
        for (String item : items) {
            if (builder.length() > 0) builder.append(" · ");
            builder.append(item);
        }
        return builder.toString();
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
