package com.example.studentcareerhub.ui.admin;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.util.DateUtil;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure compliance, diffing, and eligibility helper for Track E2 Admin Job Review & Edit Approval.
 */
public final class AdminJobComplianceHelper {

    private static final List<String> DEFAULT_WEEKDAYS = Arrays.asList("MON", "TUE", "WED", "THU", "FRI");

    private static final List<String> FEE_KEYWORDS = Arrays.asList(
            "processing fee",
            "placement fee",
            "registration fee",
            "training fee",
            "security deposit",
            "deposit required",
            "pay to apply",
            "upfront payment",
            "gcash fee",
            "application fee"
    );

    private static final List<String> MISLEADING_KEYWORDS = Arrays.asList(
            "guaranteed income",
            "easy money",
            "no work required",
            "get rich quick",
            "pyramid",
            "unlimited income",
            "networking invite"
    );

    private static final Map<String, String> EDITABLE_FIELD_LABELS = new LinkedHashMap<>();
    static {
        EDITABLE_FIELD_LABELS.put("title", "Job Title");
        EDITABLE_FIELD_LABELS.put("description", "Description");
        EDITABLE_FIELD_LABELS.put("category", "Category");
        EDITABLE_FIELD_LABELS.put("jobType", "Job Type");
        EDITABLE_FIELD_LABELS.put("payType", "Pay Type");
        EDITABLE_FIELD_LABELS.put("payAmount", "Pay Amount");
        EDITABLE_FIELD_LABELS.put("qualifications", "Qualifications");
        EDITABLE_FIELD_LABELS.put("responsibilities", "Responsibilities");
        EDITABLE_FIELD_LABELS.put("schoolEndorsementRequired", "School Endorsement Required");
        EDITABLE_FIELD_LABELS.put("applicationDeadline", "Application Deadline");
        EDITABLE_FIELD_LABELS.put("startDate", "Start Date");
        EDITABLE_FIELD_LABELS.put("endDate", "End Date");
        EDITABLE_FIELD_LABELS.put("workDays", "Work Days");
        EDITABLE_FIELD_LABELS.put("startTime", "Start Time");
        EDITABLE_FIELD_LABELS.put("endTime", "End Time");
        EDITABLE_FIELD_LABELS.put("hoursPerWeek", "Hours Per Week");
        EDITABLE_FIELD_LABELS.put("scheduleText", "Schedule Summary");
        EDITABLE_FIELD_LABELS.put("minimumAge", "Minimum Age");
        EDITABLE_FIELD_LABELS.put("maximumAge", "Maximum Age");
        EDITABLE_FIELD_LABELS.put("isHazardous", "Hazardous Work (18+)");
        EDITABLE_FIELD_LABELS.put("region", "Region");
        EDITABLE_FIELD_LABELS.put("location", "Location");
        EDITABLE_FIELD_LABELS.put("slotsNeeded", "Slots Needed");
    }

    private AdminJobComplianceHelper() {}

    public static final class ComplianceReport {
        public final List<String> missingRequiredFields = new ArrayList<>();
        public boolean hasCompensationOrOjtAllowance;
        public double estimatedDailyWage;
        public double regionalMinimumWage;
        public boolean belowMinimumWageWarning;
        public final List<String> feeOrDepositFlags = new ArrayList<>();
        public final List<String> misleadingWordingFlags = new ArrayList<>();
        public boolean scheduleRealistic = true;
        @Nullable public String scheduleIssue;
        public boolean minorSafeguardViolation;
        public final List<String> minorIssues = new ArrayList<>();
        public boolean spesDurationViolation;
        @Nullable public String spesIssue;
        public int spesWorkingDays = -1;

        public boolean hasBlockingViolations() {
            return !missingRequiredFields.isEmpty()
                    || !scheduleRealistic
                    || minorSafeguardViolation
                    || spesDurationViolation;
        }
    }

    public static final class FieldDiff {
        public final String fieldKey;
        public final String displayLabel;
        public final String oldValueDisplay;
        public final String newValueDisplay;

        public FieldDiff(
                @NonNull String fieldKey,
                @NonNull String displayLabel,
                @NonNull String oldValueDisplay,
                @NonNull String newValueDisplay) {
            this.fieldKey = fieldKey;
            this.displayLabel = displayLabel;
            this.oldValueDisplay = oldValueDisplay;
            this.newValueDisplay = newValueDisplay;
        }
    }

    public static final class EligibilityResult {
        public final boolean eligible;
        @Nullable public final String reason;

        private EligibilityResult(boolean eligible, @Nullable String reason) {
            this.eligible = eligible;
            this.reason = reason;
        }

        public static EligibilityResult ok() {
            return new EligibilityResult(true, null);
        }

        public static EligibilityResult ineligible(@NonNull String reason) {
            return new EligibilityResult(false, reason);
        }
    }

    public static int calculateAgeYears(@Nullable Date birthDate, @Nullable Date referenceDate) {
        if (birthDate == null) return -1;
        Date ref = referenceDate != null ? referenceDate : new Date();
        Calendar birthCal = Calendar.getInstance();
        birthCal.setTime(birthDate);
        Calendar refCal = Calendar.getInstance();
        refCal.setTime(ref);

        int age = refCal.get(Calendar.YEAR) - birthCal.get(Calendar.YEAR);
        int refMonth = refCal.get(Calendar.MONTH);
        int birthMonth = birthCal.get(Calendar.MONTH);
        if (refMonth < birthMonth
                || (refMonth == birthMonth && refCal.get(Calendar.DAY_OF_MONTH) < birthCal.get(Calendar.DAY_OF_MONTH))) {
            age--;
        }
        return age;
    }

    public static int parseTimeMinutes(@Nullable String timeHhMm) {
        if (timeHhMm == null) return -1;
        String trimmed = timeHhMm.trim();
        String[] parts = trimmed.split(":");
        if (parts.length != 2) return -1;
        try {
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return -1;
            return hour * 60 + minute;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static double calculateDailyHours(@Nullable String startTime, @Nullable String endTime) {
        int startMin = parseTimeMinutes(startTime);
        int endMin = parseTimeMinutes(endTime);
        if (startMin < 0 || endMin < 0 || startMin == endMin) return -1;
        int diff = endMin - startMin;
        if (diff < 0) diff += 24 * 60;
        return diff / 60.0;
    }

    public static boolean overlapsMinorNightWindow(@Nullable String startTime, @Nullable String endTime) {
        int startMin = parseTimeMinutes(startTime);
        int endMin = parseTimeMinutes(endTime);
        if (startMin < 0 || endMin < 0 || startMin == endMin) return false;
        if (endMin < startMin) {
            // Overnight shift always crosses midnight within 22:00-06:00
            return true;
        }
        int nightEnd = AppConstants.MINOR_NIGHT_WINDOW_END_HOUR * 60;     // 06:00 -> 360
        int nightStart = AppConstants.MINOR_NIGHT_WINDOW_START_HOUR * 60; // 22:00 -> 1320
        return startMin < nightEnd || endMin > nightStart;
    }

    public static int countWorkingDays(
            @Nullable Date startDate,
            @Nullable Date endDate,
            @Nullable List<String> workDays) {
        if (startDate == null || endDate == null) return -1;
        Calendar startCal = toMidnightCalendar(startDate);
        Calendar endCal = toMidnightCalendar(endDate);
        if (endCal.before(startCal)) return -1;

        Set<String> activeDays = new HashSet<>();
        if (workDays != null && !workDays.isEmpty()) {
            for (String day : workDays) {
                if (day != null && !day.trim().isEmpty()) {
                    activeDays.add(day.trim().toUpperCase(Locale.US));
                }
            }
        }
        if (activeDays.isEmpty()) {
            activeDays.addAll(DEFAULT_WEEKDAYS);
        }

        int count = 0;
        Calendar cursor = (Calendar) startCal.clone();
        while (!cursor.after(endCal)) {
            if (activeDays.contains(dayCode(cursor.get(Calendar.DAY_OF_WEEK)))) {
                count++;
            }
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }
        return count;
    }

    public static double estimateDailyWage(@Nullable String payType, double payAmount, double dailyHours) {
        if (payAmount <= 0) return 0.0;
        if (AppConstants.PAY_TYPE_HOURLY.equals(payType)) {
            double effectiveHours = dailyHours > 0 ? dailyHours : 8.0;
            return payAmount * effectiveHours;
        }
        if (AppConstants.PAY_TYPE_MONTHLY.equals(payType)) {
            return payAmount / 26.0;
        }
        return payAmount;
    }

    @NonNull
    public static ComplianceReport evaluateJobCompliance(@NonNull Job job) {
        ComplianceReport report = new ComplianceReport();

        boolean isOjt = AppConstants.JOB_TYPE_OJT.equals(job.jobType);
        if (isBlank(job.title)) report.missingRequiredFields.add("Job title");
        if (isBlank(job.description)) report.missingRequiredFields.add("Job description");
        if (isBlank(job.category)) report.missingRequiredFields.add("Category");
        if (isBlank(job.jobType)) report.missingRequiredFields.add("Job type");
        if (!isOjt && isBlank(job.payType)) report.missingRequiredFields.add("Pay type");
        if (isBlank(job.location)) report.missingRequiredFields.add("Location");
        if (isBlank(job.qualifications)) report.missingRequiredFields.add("Qualifications");
        if (isBlank(job.responsibilities)) report.missingRequiredFields.add("Responsibilities");
        if (!isOjt && isBlank(job.region)) report.missingRequiredFields.add("Region");
        if (job.workDays == null || job.workDays.isEmpty()) report.missingRequiredFields.add("Work days");
        if (parseTimeMinutes(job.startTime) < 0) report.missingRequiredFields.add("Valid start time");
        if (parseTimeMinutes(job.endTime) < 0) report.missingRequiredFields.add("Valid end time");
        if (job.hoursPerWeek <= 0) report.missingRequiredFields.add("Hours per week");
        if (job.slotsNeeded < 1) report.missingRequiredFields.add("Slots needed");
        if (job.applicationDeadline == null) report.missingRequiredFields.add("Application deadline");
        if (job.startDate == null) report.missingRequiredFields.add("Start date");

        double effectivePay = job.payAmount > 0 ? job.payAmount : job.salary;
        if (!isOjt && effectivePay <= 0) {
            report.missingRequiredFields.add("Compensation amount");
        }
        report.hasCompensationOrOjtAllowance = effectivePay > 0 || isOjt;

        double dailyHours = calculateDailyHours(job.startTime, job.endTime);
        report.estimatedDailyWage = estimateDailyWage(job.payType, effectivePay, dailyHours);
        String regionKey = !isBlank(job.region) ? job.region : AppConstants.DEFAULT_REGION;
        Double minWage = AppConstants.REGIONAL_DAILY_MINIMUM_WAGE.get(regionKey);
        if (minWage == null) {
            minWage = AppConstants.REGIONAL_DAILY_MINIMUM_WAGE.get(AppConstants.DEFAULT_REGION);
        }
        report.regionalMinimumWage = minWage != null ? minWage : 395.0;
        report.belowMinimumWageWarning = !isOjt && report.estimatedDailyWage < report.regionalMinimumWage;

        String combinedText = buildLowerText(job.title, job.description, job.qualifications, job.responsibilities);
        for (String feeKeyword : FEE_KEYWORDS) {
            if (combinedText.contains(feeKeyword)) {
                report.feeOrDepositFlags.add(feeKeyword);
            }
        }
        for (String misleadingKeyword : MISLEADING_KEYWORDS) {
            if (combinedText.contains(misleadingKeyword)) {
                report.misleadingWordingFlags.add(misleadingKeyword);
            }
        }

        if (dailyHours <= 0 || dailyHours > 16.0) {
            report.scheduleRealistic = false;
            report.scheduleIssue = "Daily shift length must be between 0 and 16 hours.";
        } else if (job.hoursPerWeek <= 0 || job.hoursPerWeek > 60.0) {
            report.scheduleRealistic = false;
            report.scheduleIssue = "Weekly hours must be between 1 and 60 hours.";
        } else if (job.startDate != null && job.endDate != null
                && toMidnightCalendar(job.endDate).before(toMidnightCalendar(job.startDate))) {
            report.scheduleRealistic = false;
            report.scheduleIssue = "End date cannot be earlier than start date.";
        }

        if (job.minimumAge < AppConstants.MINIMUM_WORKING_AGE) {
            report.minorSafeguardViolation = true;
            report.minorIssues.add("Minimum age (" + job.minimumAge + ") is below legal working age "
                    + AppConstants.MINIMUM_WORKING_AGE + ".");
        }
        if (job.isHazardous && job.minimumAge < AppConstants.MINOR_AGE_THRESHOLD) {
            report.minorSafeguardViolation = true;
            report.minorIssues.add("Hazardous work requires minimumAge >= "
                    + AppConstants.MINOR_AGE_THRESHOLD + " (18+).");
        }
        if (job.minimumAge < AppConstants.MINOR_AGE_THRESHOLD) {
            if (dailyHours > AppConstants.MINOR_MAX_HOURS_PER_DAY) {
                report.minorSafeguardViolation = true;
                report.minorIssues.add(String.format(Locale.US,
                        "Daily shift (%.1fh) exceeds minor limit (%dh/day).",
                        dailyHours, AppConstants.MINOR_MAX_HOURS_PER_DAY));
            }
            if (job.hoursPerWeek > AppConstants.MINOR_MAX_HOURS_PER_WEEK) {
                report.minorSafeguardViolation = true;
                report.minorIssues.add(String.format(Locale.US,
                        "Weekly hours (%.1fh) exceed minor limit (%dh/week).",
                        job.hoursPerWeek, AppConstants.MINOR_MAX_HOURS_PER_WEEK));
            }
            if (overlapsMinorNightWindow(job.startTime, job.endTime)) {
                report.minorSafeguardViolation = true;
                report.minorIssues.add("Schedule overlaps minor no-work night window (22:00–06:00).");
            }
        }

        if (AppConstants.JOB_TYPE_SPES.equals(job.jobType)) {
            int workingDays = countWorkingDays(job.startDate, job.endDate, job.workDays);
            report.spesWorkingDays = workingDays;
            if (job.startDate == null || job.endDate == null || workingDays < 0) {
                report.spesDurationViolation = true;
                report.spesIssue = "SPES jobs require valid start and end dates.";
            } else if (workingDays < AppConstants.SPES_MIN_WORKING_DAYS
                    || workingDays > AppConstants.SPES_MAX_WORKING_DAYS) {
                report.spesDurationViolation = true;
                report.spesIssue = "SPES duration (" + workingDays + " working days) must be between "
                        + AppConstants.SPES_MIN_WORKING_DAYS + " and "
                        + AppConstants.SPES_MAX_WORKING_DAYS + " days.";
            } else if (job.maximumAge != null && job.maximumAge > AppConstants.SPES_MAXIMUM_AGE) {
                report.spesDurationViolation = true;
                report.spesIssue = "SPES maximum age (" + job.maximumAge + ") exceeds "
                        + AppConstants.SPES_MAXIMUM_AGE + ".";
            }
        }

        return report;
    }

    @NonNull
    public static Job applyPendingEditToCopy(
            @NonNull Job originalJob,
            @Nullable Map<String, Object> pendingEdit) {
        Job copy = copyJob(originalJob);
        if (pendingEdit == null || pendingEdit.isEmpty()) {
            return copy;
        }
        for (Map.Entry<String, Object> entry : pendingEdit.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (key == null) continue;
            switch (key) {
                case "title":
                    copy.title = coerceString(val);
                    break;
                case "description":
                    copy.description = coerceString(val);
                    break;
                case "category":
                    copy.category = coerceString(val);
                    break;
                case "jobType":
                    copy.jobType = coerceString(val);
                    break;
                case "payType":
                    copy.payType = coerceString(val);
                    break;
                case "payAmount":
                    copy.payAmount = coerceDouble(val, copy.payAmount);
                    copy.salary = copy.payAmount;
                    break;
                case "salary":
                    copy.salary = coerceDouble(val, copy.salary);
                    break;
                case "qualifications":
                    copy.qualifications = coerceString(val);
                    break;
                case "responsibilities":
                    copy.responsibilities = coerceString(val);
                    break;
                case "schoolEndorsementRequired":
                    copy.schoolEndorsementRequired = coerceBoolean(val, copy.schoolEndorsementRequired);
                    break;
                case "applicationDeadline":
                    copy.applicationDeadline = coerceDate(val);
                    break;
                case "startDate":
                    copy.startDate = coerceDate(val);
                    break;
                case "endDate":
                    copy.endDate = coerceDate(val);
                    break;
                case "workDays":
                    copy.workDays = coerceStringList(val);
                    break;
                case "startTime":
                    copy.startTime = coerceString(val);
                    break;
                case "endTime":
                    copy.endTime = coerceString(val);
                    break;
                case "hoursPerWeek":
                    copy.hoursPerWeek = coerceDouble(val, copy.hoursPerWeek);
                    break;
                case "scheduleText":
                    copy.scheduleText = coerceString(val);
                    break;
                case "minimumAge":
                    copy.minimumAge = coerceInt(val, copy.minimumAge);
                    break;
                case "maximumAge":
                    copy.maximumAge = val == null ? null : coerceInt(val, AppConstants.SPES_MAXIMUM_AGE);
                    break;
                case "isHazardous":
                    copy.isHazardous = coerceBoolean(val, copy.isHazardous);
                    break;
                case "region":
                    copy.region = coerceString(val);
                    break;
                case "location":
                    copy.location = coerceString(val);
                    break;
                case "slotsNeeded":
                    copy.slotsNeeded = coerceInt(val, copy.slotsNeeded);
                    break;
                default:
                    break;
            }
        }
        return copy;
    }

    @NonNull
    public static List<FieldDiff> computeEditDiffs(
            @NonNull Job originalJob,
            @Nullable Map<String, Object> pendingEdit) {
        List<FieldDiff> diffs = new ArrayList<>();
        if (pendingEdit == null || pendingEdit.isEmpty()) {
            return diffs;
        }
        Job updatedJob = applyPendingEditToCopy(originalJob, pendingEdit);
        for (Map.Entry<String, String> entry : EDITABLE_FIELD_LABELS.entrySet()) {
            String key = entry.getKey();
            if (!pendingEdit.containsKey(key)) continue;
            String oldVal = formatFieldValue(originalJob, key);
            String newVal = formatFieldValue(updatedJob, key);
            if (!Objects.equals(oldVal, newVal)) {
                diffs.add(new FieldDiff(key, entry.getValue(), oldVal, newVal));
            }
        }
        // Include any extra keys in pendingEdit not in the standard map
        for (String key : pendingEdit.keySet()) {
            if (key == null || EDITABLE_FIELD_LABELS.containsKey(key)) continue;
            String oldVal = formatFieldValue(originalJob, key);
            String newVal = String.valueOf(pendingEdit.get(key));
            if (!Objects.equals(oldVal, newVal)) {
                diffs.add(new FieldDiff(key, key, oldVal, newVal));
            }
        }
        return diffs;
    }

    @NonNull
    public static EligibilityResult evaluateApplicantEligibility(
            @Nullable Student student,
            @NonNull Job updatedJob,
            @Nullable Date referenceDate) {
        if (student == null) {
            return EligibilityResult.ok();
        }
        if (student.birthDate != null) {
            Date ageDate = MinorSafeguardChecker.effectiveAgeDate(updatedJob.startDate, referenceDate);
            int age = calculateAgeYears(student.birthDate, ageDate);
            int requiredMinimumAge = Math.max(AppConstants.MINIMUM_WORKING_AGE, updatedJob.minimumAge);
            if (age < requiredMinimumAge) {
                return EligibilityResult.ineligible("Applicant age (" + age
                        + ") is below updated minimum age (" + requiredMinimumAge + ").");
            }
            if (updatedJob.maximumAge != null && updatedJob.maximumAge > 0 && age > updatedJob.maximumAge) {
                return EligibilityResult.ineligible("Applicant age (" + age
                        + ") exceeds updated maximum age (" + updatedJob.maximumAge + ").");
            }
            if (updatedJob.isHazardous && age < AppConstants.MINOR_AGE_THRESHOLD) {
                return EligibilityResult.ineligible("Updated job is marked hazardous (18+ only).");
            }
            if (age < AppConstants.MINOR_AGE_THRESHOLD) {
                List<String> minorHourViolations = MinorSafeguardChecker.minorHourViolations(updatedJob);
                if (!minorHourViolations.isEmpty()) {
                    return EligibilityResult.ineligible(minorHourViolations.get(0));
                }
            }
        }
        if (student.maxHoursPerWeek > 0 && updatedJob.hoursPerWeek > student.maxHoursPerWeek) {
            return EligibilityResult.ineligible("Updated hours (" + updatedJob.hoursPerWeek
                    + "h/wk) exceed student's max hours (" + student.maxHoursPerWeek + "h/wk).");
        }
        return EligibilityResult.ok();
    }

    @NonNull
    private static Job copyJob(@NonNull Job src) {
        Job copy = new Job();
        copy.jobId = src.jobId;
        copy.title = src.title;
        copy.description = src.description;
        copy.salary = src.salary;
        copy.scheduleText = src.scheduleText;
        copy.location = src.location;
        copy.latitude = src.latitude;
        copy.longitude = src.longitude;
        copy.category = src.category;
        copy.employerId = src.employerId;
        copy.employerName = src.employerName;
        copy.isVerified = src.isVerified;
        copy.status = src.status;
        copy.createdAt = src.createdAt;
        copy.jobType = src.jobType;
        copy.payType = src.payType;
        copy.payAmount = src.payAmount;
        copy.qualifications = src.qualifications;
        copy.responsibilities = src.responsibilities;
        copy.schoolEndorsementRequired = src.schoolEndorsementRequired;
        copy.applicationDeadline = src.applicationDeadline;
        copy.startDate = src.startDate;
        copy.endDate = src.endDate;
        copy.workDays = src.workDays != null ? new ArrayList<>(src.workDays) : new ArrayList<>();
        copy.startTime = src.startTime;
        copy.endTime = src.endTime;
        copy.hoursPerWeek = src.hoursPerWeek;
        copy.minimumAge = src.minimumAge;
        copy.maximumAge = src.maximumAge;
        copy.isHazardous = src.isHazardous;
        copy.region = src.region;
        copy.slotsNeeded = src.slotsNeeded;
        copy.slotsFilled = src.slotsFilled;
        copy.jobState = src.jobState;
        copy.screeningQuestions = src.screeningQuestions;
        copy.removedReason = src.removedReason;
        copy.rejectionReason = src.rejectionReason;
        copy.belowMinimumWageWarning = src.belowMinimumWageWarning;
        return copy;
    }

    @NonNull
    private static String formatFieldValue(@NonNull Job job, @NonNull String key) {
        switch (key) {
            case "title": return nonNullText(job.title);
            case "description": return nonNullText(job.description);
            case "category": return nonNullText(job.category);
            case "jobType": return nonNullText(job.jobType);
            case "payType": return nonNullText(job.payType);
            case "payAmount": return String.format(Locale.US, "₱%.2f", job.payAmount);
            case "qualifications": return nonNullText(job.qualifications);
            case "responsibilities": return nonNullText(job.responsibilities);
            case "schoolEndorsementRequired": return job.schoolEndorsementRequired ? "Yes" : "No";
            case "applicationDeadline": return job.applicationDeadline != null ? DateUtil.formatDate(job.applicationDeadline) : "—";
            case "startDate": return job.startDate != null ? DateUtil.formatDate(job.startDate) : "—";
            case "endDate": return job.endDate != null ? DateUtil.formatDate(job.endDate) : "—";
            case "workDays": return formatWorkDays(job.workDays);
            case "startTime": return nonNullText(job.startTime);
            case "endTime": return nonNullText(job.endTime);
            case "hoursPerWeek": return String.format(Locale.US, "%.1f hrs/wk", job.hoursPerWeek);
            case "scheduleText": return nonNullText(job.scheduleText);
            case "minimumAge": return String.valueOf(job.minimumAge);
            case "maximumAge": return job.maximumAge != null ? String.valueOf(job.maximumAge) : "None";
            case "isHazardous": return job.isHazardous ? "Yes (18+)" : "No";
            case "region": return nonNullText(job.region);
            case "location": return nonNullText(job.location);
            case "slotsNeeded": return String.valueOf(job.slotsNeeded);
            default: return "—";
        }
    }

    @NonNull
    public static String formatWorkDays(@Nullable List<String> workDays) {
        if (workDays == null || workDays.isEmpty()) {
            return "—";
        }
        StringBuilder sb = new StringBuilder();
        for (String day : workDays) {
            if (day == null || day.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(day.trim());
        }
        return sb.length() > 0 ? sb.toString() : "—";
    }

    @NonNull
    private static String nonNullText(@Nullable String val) {
        return (val == null || val.trim().isEmpty()) ? "—" : val.trim();
    }

    @Nullable
    private static String coerceString(@Nullable Object val) {
        return val != null ? String.valueOf(val) : null;
    }

    private static double coerceDouble(@Nullable Object val, double fallback) {
        if (val instanceof Number) return ((Number) val).doubleValue();
        if (val instanceof String) {
            try {
                return Double.parseDouble(((String) val).trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private static int coerceInt(@Nullable Object val, int fallback) {
        if (val instanceof Number) return ((Number) val).intValue();
        if (val instanceof String) {
            try {
                return Integer.parseInt(((String) val).trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private static boolean coerceBoolean(@Nullable Object val, boolean fallback) {
        if (val instanceof Boolean) return (Boolean) val;
        if (val instanceof String) return Boolean.parseBoolean(((String) val).trim());
        return fallback;
    }

    @Nullable
    public static Date coerceDate(@Nullable Object val) {
        if (val instanceof Date) return (Date) val;
        if (val instanceof Timestamp) return ((Timestamp) val).toDate();
        if (val instanceof Number) return new Date(((Number) val).longValue());
        return null;
    }

    @NonNull
    private static List<String> coerceStringList(@Nullable Object val) {
        List<String> list = new ArrayList<>();
        if (val instanceof List<?>) {
            for (Object item : (List<?>) val) {
                if (item != null) list.add(String.valueOf(item));
            }
        }
        return list;
    }

    @NonNull
    private static Calendar toMidnightCalendar(@NonNull Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    @NonNull
    private static String dayCode(int dayOfWeek) {
        switch (dayOfWeek) {
            case Calendar.SUNDAY: return "SUN";
            case Calendar.MONDAY: return "MON";
            case Calendar.TUESDAY: return "TUE";
            case Calendar.WEDNESDAY: return "WED";
            case Calendar.THURSDAY: return "THU";
            case Calendar.FRIDAY: return "FRI";
            case Calendar.SATURDAY: return "SAT";
            default: return "";
        }
    }

    @NonNull
    private static String buildLowerText(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part != null && !part.isEmpty()) {
                sb.append(' ').append(part.toLowerCase(Locale.US));
            }
        }
        return sb.toString();
    }

    private static boolean isBlank(@Nullable String val) {
        return val == null || val.trim().isEmpty();
    }
}
