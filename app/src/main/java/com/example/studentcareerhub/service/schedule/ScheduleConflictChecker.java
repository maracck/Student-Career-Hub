package com.example.studentcareerhub.service.schedule;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.ApplicationStatusRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Track C shared schedule conflict checker (student-side only; employers never see its output).
 *
 * <p>Firestore cannot query time overlaps, so callers fetch the student's own applications
 * (see {@link StudentScheduleLoader}) and this class compares them in the app using the schedule
 * snapshot stored on each application, so no extra job reads are needed.</p>
 *
 * <p>The four tiers come from {@link ApplicationStatusRules#getConflictTier(Application, Date)}:
 * committed, open offer (an {@code OFFERED} application past {@code expiresAt} is ignored even
 * before {@code OFFER_EXPIRED} is written), interview stage and pending. How each tier is treated
 * depends on the {@link CheckPoint}:</p>
 * <ul>
 *   <li>{@link CheckPoint#OFFER_ACCEPT}: class hours, committed jobs and open offers
 *       {@link Severity#BLOCK}; interview-stage and pending applications are notices.</li>
 *   <li>{@link CheckPoint#APPLY}: class hours, committed jobs and open offers are a
 *       {@link Severity#STRONG_WARNING} (acceptance will be blocked later); interview stage is a
 *       warning; pending is a notice.</li>
 *   <li>{@link CheckPoint#INTERVIEW_PICK}: the chosen slot against class hours, committed jobs and
 *       open offers is a strong warning; against another interview it is a warning.</li>
 * </ul>
 * Date ranges are respected (a short job never conflicts with a later one), a rest buffer between
 * class and work is checked, and weekly hours are compared with {@code maxHoursPerWeek}.
 */
public final class ScheduleConflictChecker {

    /** Minimum free time wanted between a class and a work shift on the same day. */
    public static final int CLASS_REST_BUFFER_MINUTES = 30;
    /** Interview length assumed when a slot has no end time. */
    public static final int DEFAULT_INTERVIEW_MINUTES = 60;

    public static final String WORKING_STUDENT_HOURS_NOTICE =
            "Working while studying: keep your combined class and work hours manageable. Official hour limits for adult working students are still being confirmed with DOLE / PESO.";

    private ScheduleConflictChecker() {}

    public enum CheckPoint { APPLY, INTERVIEW_PICK, OFFER_ACCEPT }

    public enum Severity { BLOCK, STRONG_WARNING, WARNING, NOTICE }

    public enum ConflictSource {
        CLASS_SCHEDULE,
        COMMITTED_JOB,
        OPEN_OFFER,
        INTERVIEW_STAGE,
        PENDING_APPLICATION,
        OTHER_INTERVIEW,
        REST_BUFFER
    }

    /** A recurring weekly work window with an optional date range. */
    public static final class WorkWindow {
        @NonNull public final Set<String> workDays;
        @Nullable public final Integer startMinute;
        @Nullable public final Integer endMinute;
        @Nullable public final Date startDate;
        @Nullable public final Date endDate;
        public final double hoursPerWeek;

        public WorkWindow(
                @Nullable List<String> workDays,
                @Nullable String startTime,
                @Nullable String endTime,
                @Nullable Date startDate,
                @Nullable Date endDate,
                double hoursPerWeek) {
            this.workDays = ScheduleTimeUtil.normalizeDays(workDays);
            this.startMinute = ScheduleTimeUtil.parseMinutesOfDay(startTime);
            this.endMinute = ScheduleTimeUtil.parseMinutesOfDay(endTime);
            this.startDate = startDate;
            this.endDate = endDate;
            this.hoursPerWeek = hoursPerWeek;
        }

        @NonNull
        public static WorkWindow fromJob(@NonNull Job job) {
            return new WorkWindow(job.workDays, job.startTime, job.endTime,
                    job.startDate, job.endDate, job.hoursPerWeek);
        }

        /**
         * Window of an existing application: offer terms (when an offer exists) override the
         * schedule snapshot copied from the job at apply time.
         */
        @NonNull
        public static WorkWindow fromApplication(@NonNull Application application) {
            Application.Offer offerTerms = application.offer;
            List<String> workDays = offerTerms != null && offerTerms.workDays != null && !offerTerms.workDays.isEmpty()
                    ? offerTerms.workDays : application.workDays;
            String startTime = offerTerms != null && !ScheduleTimeUtil.isBlank(offerTerms.startTime)
                    ? offerTerms.startTime : application.startTime;
            String endTime = offerTerms != null && !ScheduleTimeUtil.isBlank(offerTerms.endTime)
                    ? offerTerms.endTime : application.endTime;
            Date startDate = offerTerms != null && offerTerms.startDate != null
                    ? offerTerms.startDate : application.startDate;
            double hoursPerWeek = offerTerms != null && offerTerms.hoursPerWeek > 0
                    ? offerTerms.hoursPerWeek : application.hoursPerWeek;
            return new WorkWindow(workDays, startTime, endTime, startDate, application.endDate, hoursPerWeek);
        }

        public boolean isComplete() {
            return !workDays.isEmpty() && startMinute != null && endMinute != null;
        }

        /** Weekly hours, derived from the shift when {@code hoursPerWeek} is not set. */
        public double effectiveHoursPerWeek() {
            if (hoursPerWeek > 0) return hoursPerWeek;
            if (!isComplete()) return 0;
            return ScheduleTimeUtil.shiftLengthMinutes(startMinute, endMinute) / 60.0 * workDays.size();
        }
    }

    /** An interview time already booked for another application. */
    public static final class InterviewSlot {
        @Nullable public final String applicationId;
        @Nullable public final String jobTitle;
        @NonNull public final Date slotStart;
        public final int durationMinutes;

        public InterviewSlot(@Nullable String applicationId, @Nullable String jobTitle,
                             @NonNull Date slotStart, int durationMinutes) {
            this.applicationId = applicationId;
            this.jobTitle = jobTitle;
            this.slotStart = slotStart;
            this.durationMinutes = durationMinutes > 0 ? durationMinutes : DEFAULT_INTERVIEW_MINUTES;
        }
    }

    /** One finding of the checker. */
    public static final class Conflict {
        @NonNull public final ConflictSource source;
        @NonNull public final String conflictTier;
        @NonNull public final Severity severity;
        @Nullable public final String otherApplicationId;
        @Nullable public final String otherJobTitle;
        @NonNull public final String message;

        Conflict(@NonNull ConflictSource source, @NonNull String conflictTier, @NonNull Severity severity,
                 @Nullable String otherApplicationId, @Nullable String otherJobTitle, @NonNull String message) {
            this.source = source;
            this.conflictTier = conflictTier;
            this.severity = severity;
            this.otherApplicationId = otherApplicationId;
            this.otherJobTitle = otherJobTitle;
            this.message = message;
        }
    }

    /** All findings of one check. */
    public static final class Result {
        @NonNull public final CheckPoint checkPoint;
        @NonNull public final List<Conflict> conflicts;
        @Nullable public final String weeklyHoursWarning;
        @Nullable public final String workingStudentNotice;
        @Nullable public final String incompleteScheduleNotice;

        Result(@NonNull CheckPoint checkPoint, @NonNull List<Conflict> conflicts,
               @Nullable String weeklyHoursWarning, @Nullable String workingStudentNotice,
               @Nullable String incompleteScheduleNotice) {
            this.checkPoint = checkPoint;
            this.conflicts = Collections.unmodifiableList(new ArrayList<>(conflicts));
            this.weeklyHoursWarning = weeklyHoursWarning;
            this.workingStudentNotice = workingStudentNotice;
            this.incompleteScheduleNotice = incompleteScheduleNotice;
        }

        /** True when accepting an offer must be blocked. */
        public boolean isAcceptanceBlocked() {
            return !withSeverity(Severity.BLOCK).isEmpty();
        }

        /** True at apply / interview time when acceptance would later be blocked. */
        public boolean hasStrongWarnings() {
            return !withSeverity(Severity.STRONG_WARNING).isEmpty();
        }

        @NonNull
        public List<Conflict> withSeverity(@NonNull Severity severity) {
            List<Conflict> matchingConflicts = new ArrayList<>();
            for (Conflict conflict : conflicts) {
                if (conflict.severity == severity) matchingConflicts.add(conflict);
            }
            return matchingConflicts;
        }

        public boolean hasSource(@NonNull ConflictSource source) {
            for (Conflict conflict : conflicts) {
                if (conflict.source == source && conflict.severity != Severity.NOTICE
                        && conflict.severity != Severity.WARNING) return true;
            }
            return false;
        }

        /** True when class hours overlap (blocking or strong warning). */
        public boolean hasClassConflict() {
            return hasSource(ConflictSource.CLASS_SCHEDULE);
        }

        /** Application ids of other open offers that block or strongly conflict with this one. */
        @NonNull
        public List<String> conflictingOpenOfferApplicationIds() {
            Set<String> applicationIds = new LinkedHashSet<>();
            for (Conflict conflict : conflicts) {
                if (conflict.source == ConflictSource.OPEN_OFFER && conflict.otherApplicationId != null) {
                    applicationIds.add(conflict.otherApplicationId);
                }
            }
            return new ArrayList<>(applicationIds);
        }

        public boolean hasAnyFindings() {
            return !conflicts.isEmpty() || weeklyHoursWarning != null || incompleteScheduleNotice != null;
        }

        /** Multi-line summary for dialogs, strongest findings first. */
        @NonNull
        public String describe() {
            StringBuilder description = new StringBuilder();
            appendGroup(description, Severity.BLOCK, "Blocks accepting:");
            appendGroup(description, Severity.STRONG_WARNING,
                    "You will not be able to accept an offer for this job unless the schedule changes or the other side is cleared:");
            appendGroup(description, Severity.WARNING, "Warnings:");
            appendGroup(description, Severity.NOTICE, "For your information:");
            if (weeklyHoursWarning != null) appendParagraph(description, weeklyHoursWarning);
            if (incompleteScheduleNotice != null) appendParagraph(description, incompleteScheduleNotice);
            return description.toString().trim();
        }

        private void appendGroup(@NonNull StringBuilder description, @NonNull Severity severity, @NonNull String heading) {
            List<Conflict> groupConflicts = withSeverity(severity);
            if (groupConflicts.isEmpty()) return;
            if (description.length() > 0) description.append("\n\n");
            description.append(heading);
            for (Conflict conflict : groupConflicts) {
                description.append("\n• ").append(conflict.message);
            }
        }

        private static void appendParagraph(@NonNull StringBuilder description, @NonNull String paragraph) {
            if (description.length() > 0) description.append("\n\n");
            description.append(paragraph);
        }
    }

    // ── Public entry points ──

    /** Apply-time check of a job against the student's classes and other applications. */
    @NonNull
    public static Result checkJobForApply(
            @Nullable Student student,
            @NonNull Job targetJob,
            @Nullable List<Application> existingApplications,
            @Nullable Date now) {
        return checkWindow(student, WorkWindow.fromJob(targetJob), null, targetJob.jobId,
                existingApplications, CheckPoint.APPLY, now);
    }

    /**
     * Accept-time check of an offered application, using its offer terms (falling back to the
     * schedule snapshot). Blocks on class hours, committed jobs and other open offers.
     */
    @NonNull
    public static Result checkOfferAcceptance(
            @Nullable Student student,
            @NonNull Application offeredApplication,
            @Nullable List<Application> existingApplications,
            @Nullable Date now) {
        return checkWindow(student, WorkWindow.fromApplication(offeredApplication),
                offeredApplication.applicationId, offeredApplication.jobId,
                existingApplications, CheckPoint.OFFER_ACCEPT, now);
    }

    /** General check of any work window at any check point. */
    @NonNull
    public static Result checkWindow(
            @Nullable Student student,
            @NonNull WorkWindow targetWindow,
            @Nullable String targetApplicationId,
            @Nullable String targetJobId,
            @Nullable List<Application> existingApplications,
            @NonNull CheckPoint checkPoint,
            @Nullable Date now) {
        Date referenceTime = now != null ? now : new Date();
        List<Conflict> conflicts = new ArrayList<>();
        String incompleteNotice = null;

        if (!targetWindow.isComplete()) {
            incompleteNotice = "This job's work days or hours are incomplete, so schedule conflicts could not be fully checked.";
        } else {
            addClassConflicts(student, targetWindow, checkPoint, conflicts);
            addApplicationConflicts(targetWindow, targetApplicationId, targetJobId,
                    existingApplications, checkPoint, referenceTime, conflicts);
        }

        String weeklyHoursWarning = buildWeeklyHoursWarning(student, targetWindow, targetApplicationId,
                targetJobId, existingApplications, referenceTime);
        String workingStudentNotice = checkPoint == CheckPoint.INTERVIEW_PICK ? null : WORKING_STUDENT_HOURS_NOTICE;
        return new Result(checkPoint, conflicts, weeklyHoursWarning, workingStudentNotice, incompleteNotice);
    }

    /**
     * Interview-pick check of one proposed slot against class hours, committed jobs, open offers
     * (strong warnings) and other booked interviews (warning).
     */
    @NonNull
    public static Result checkInterviewSlot(
            @Nullable Student student,
            @Nullable String targetApplicationId,
            @NonNull Date slotStart,
            int durationMinutes,
            @Nullable List<Application> existingApplications,
            @Nullable List<InterviewSlot> otherInterviewSlots,
            @Nullable Date now) {
        Date referenceTime = now != null ? now : new Date();
        int slotLengthMinutes = durationMinutes > 0 ? durationMinutes : DEFAULT_INTERVIEW_MINUTES;
        String slotDay = ScheduleTimeUtil.dayCodeOf(slotStart);
        int slotStartMinute = ScheduleTimeUtil.minuteOfDay(slotStart);
        int slotEndMinute = Math.min(ScheduleTimeUtil.MINUTES_PER_DAY, slotStartMinute + slotLengthMinutes);
        List<Conflict> conflicts = new ArrayList<>();

        if (student != null && student.classSchedule != null) {
            for (Student.ScheduleBlock classBlock : student.classSchedule) {
                if (classBlock == null || !slotDay.equals(ScheduleTimeUtil.normalizeDay(classBlock.dayOfWeek))) continue;
                Integer classStart = ScheduleTimeUtil.parseMinutesOfDay(classBlock.startTime);
                Integer classEnd = ScheduleTimeUtil.parseMinutesOfDay(classBlock.endTime);
                if (classStart == null || classEnd == null) continue;
                ScheduleTimeUtil.MinuteRange overlap = ScheduleTimeUtil.overlapOf(slotStartMinute, slotEndMinute, classStart, classEnd);
                if (overlap == null) continue;
                conflicts.add(new Conflict(ConflictSource.CLASS_SCHEDULE, AppConstants.CONFLICT_TIER_NONE,
                        Severity.STRONG_WARNING, null, null,
                        "This interview time overlaps your class (" + classLabel(classBlock) + ") on " + slotDay
                                + " " + ScheduleTimeUtil.formatDisplayRange(overlap) + "."));
            }
        }

        if (existingApplications != null) {
            for (Application existingApplication : existingApplications) {
                if (existingApplication == null || isSameApplication(existingApplication, targetApplicationId, null)) continue;
                String tier = ApplicationStatusRules.getConflictTier(existingApplication, referenceTime);
                boolean isCommitted = AppConstants.CONFLICT_TIER_COMMITTED.equals(tier);
                boolean isOpenOffer = AppConstants.CONFLICT_TIER_OPEN_OFFER.equals(tier);
                if (!isCommitted && !isOpenOffer) continue;
                WorkWindow existingWindow = WorkWindow.fromApplication(existingApplication);
                if (!existingWindow.isComplete() || !existingWindow.workDays.contains(slotDay)) continue;
                if (!ScheduleTimeUtil.isDateWithinRange(slotStart, existingWindow.startDate, existingWindow.endDate)) continue;
                ScheduleTimeUtil.MinuteRange overlap = ScheduleTimeUtil.overlapOf(slotStartMinute, slotEndMinute,
                        existingWindow.startMinute, existingWindow.endMinute);
                if (overlap == null) continue;
                conflicts.add(new Conflict(isCommitted ? ConflictSource.COMMITTED_JOB : ConflictSource.OPEN_OFFER,
                        tier, Severity.STRONG_WARNING, existingApplication.applicationId, existingApplication.jobTitle,
                        "This interview time overlaps your work hours for " + applicationLabel(existingApplication)
                                + " on " + slotDay + " " + ScheduleTimeUtil.formatDisplayRange(overlap) + "."));
            }
        }

        if (otherInterviewSlots != null) {
            long slotStartMillis = slotStart.getTime();
            long slotEndMillis = slotStartMillis + slotLengthMinutes * 60_000L;
            for (InterviewSlot otherInterview : otherInterviewSlots) {
                if (otherInterview == null) continue;
                if (targetApplicationId != null && targetApplicationId.equals(otherInterview.applicationId)) continue;
                long otherStartMillis = otherInterview.slotStart.getTime();
                long otherEndMillis = otherStartMillis + otherInterview.durationMinutes * 60_000L;
                if (slotStartMillis < otherEndMillis && otherStartMillis < slotEndMillis) {
                    String otherTitle = !ScheduleTimeUtil.isBlank(otherInterview.jobTitle) ? otherInterview.jobTitle.trim() : "another job";
                    conflicts.add(new Conflict(ConflictSource.OTHER_INTERVIEW, AppConstants.CONFLICT_TIER_INTERVIEW_STAGE,
                            Severity.WARNING, otherInterview.applicationId, otherInterview.jobTitle,
                            "This time overlaps your interview for " + otherTitle + "."));
                }
            }
        }
        return new Result(CheckPoint.INTERVIEW_PICK, conflicts, null, null, null);
    }

    // ── Internals ──

    private static void addClassConflicts(
            @Nullable Student student,
            @NonNull WorkWindow targetWindow,
            @NonNull CheckPoint checkPoint,
            @NonNull List<Conflict> conflicts) {
        if (student == null || student.classSchedule == null) return;
        Severity overlapSeverity = checkPoint == CheckPoint.OFFER_ACCEPT ? Severity.BLOCK : Severity.STRONG_WARNING;
        for (Student.ScheduleBlock classBlock : student.classSchedule) {
            if (classBlock == null) continue;
            String classDay = ScheduleTimeUtil.normalizeDay(classBlock.dayOfWeek);
            if (classDay == null || !targetWindow.workDays.contains(classDay)) continue;
            Integer classStart = ScheduleTimeUtil.parseMinutesOfDay(classBlock.startTime);
            Integer classEnd = ScheduleTimeUtil.parseMinutesOfDay(classBlock.endTime);
            if (classStart == null || classEnd == null) continue;

            ScheduleTimeUtil.MinuteRange overlap = ScheduleTimeUtil.overlapOf(
                    targetWindow.startMinute, targetWindow.endMinute, classStart, classEnd);
            if (overlap != null) {
                conflicts.add(new Conflict(ConflictSource.CLASS_SCHEDULE, AppConstants.CONFLICT_TIER_NONE,
                        overlapSeverity, null, null,
                        "Class (" + classLabel(classBlock) + ") on " + classDay + " "
                                + ScheduleTimeUtil.formatDisplayRange(classStart, classEnd)
                                + " overlaps the work shift " + ScheduleTimeUtil.formatDisplayRange(overlap) + "."));
                continue;
            }

            int restGapMinutes = ScheduleTimeUtil.gapMinutes(
                    targetWindow.startMinute, targetWindow.endMinute, classStart, classEnd);
            if (restGapMinutes >= 0 && restGapMinutes < CLASS_REST_BUFFER_MINUTES) {
                conflicts.add(new Conflict(ConflictSource.REST_BUFFER, AppConstants.CONFLICT_TIER_NONE,
                        Severity.WARNING, null, null,
                        String.format(Locale.US,
                                "Only %d minutes between your class (%s) and the work shift on %s. Allow at least %d minutes to travel and rest.",
                                restGapMinutes, classLabel(classBlock), classDay, CLASS_REST_BUFFER_MINUTES)));
            }
        }
    }

    private static void addApplicationConflicts(
            @NonNull WorkWindow targetWindow,
            @Nullable String targetApplicationId,
            @Nullable String targetJobId,
            @Nullable List<Application> existingApplications,
            @NonNull CheckPoint checkPoint,
            @NonNull Date referenceTime,
            @NonNull List<Conflict> conflicts) {
        if (existingApplications == null) return;
        for (Application existingApplication : existingApplications) {
            if (existingApplication == null
                    || isSameApplication(existingApplication, targetApplicationId, targetJobId)) continue;

            String tier = ApplicationStatusRules.getConflictTier(existingApplication, referenceTime);
            if (AppConstants.CONFLICT_TIER_NONE.equals(tier)) continue;

            WorkWindow existingWindow = WorkWindow.fromApplication(existingApplication);
            if (!existingWindow.isComplete()) continue;
            if (!ScheduleTimeUtil.dateRangesOverlap(targetWindow.startDate, targetWindow.endDate,
                    existingWindow.startDate, existingWindow.endDate)) continue;

            Set<String> commonDays = ScheduleTimeUtil.sharedDays(targetWindow.workDays, existingWindow.workDays);
            if (commonDays.isEmpty()) continue;
            ScheduleTimeUtil.MinuteRange overlap = ScheduleTimeUtil.overlapOf(
                    targetWindow.startMinute, targetWindow.endMinute,
                    existingWindow.startMinute, existingWindow.endMinute);
            if (overlap == null) continue;

            ConflictSource source = sourceForTier(tier);
            Severity severity = severityFor(source, checkPoint);
            if (severity == null) continue;

            String reasonSuffix = AppConstants.CONFLICT_TIER_OPEN_OFFER.equals(tier) && checkPoint == CheckPoint.OFFER_ACCEPT
                    ? " Decline one of the two offers to continue."
                    : "";
            conflicts.add(new Conflict(source, tier, severity,
                    existingApplication.applicationId, existingApplication.jobTitle,
                    applicationLabel(existingApplication) + ": " + ScheduleTimeUtil.joinDays(commonDays) + " "
                            + ScheduleTimeUtil.formatDisplayRange(overlap) + " overlaps." + reasonSuffix));
        }
    }

    @NonNull
    private static ConflictSource sourceForTier(@NonNull String tier) {
        switch (tier) {
            case AppConstants.CONFLICT_TIER_COMMITTED: return ConflictSource.COMMITTED_JOB;
            case AppConstants.CONFLICT_TIER_OPEN_OFFER: return ConflictSource.OPEN_OFFER;
            case AppConstants.CONFLICT_TIER_INTERVIEW_STAGE: return ConflictSource.INTERVIEW_STAGE;
            default: return ConflictSource.PENDING_APPLICATION;
        }
    }

    /** Severity table from the plan's "Conflict checker behavior" section. */
    @Nullable
    static Severity severityFor(@NonNull ConflictSource source, @NonNull CheckPoint checkPoint) {
        switch (checkPoint) {
            case OFFER_ACCEPT:
                switch (source) {
                    case CLASS_SCHEDULE:
                    case COMMITTED_JOB:
                    case OPEN_OFFER:
                        return Severity.BLOCK;
                    case INTERVIEW_STAGE:
                    case PENDING_APPLICATION:
                        return Severity.NOTICE;
                    default:
                        return Severity.WARNING;
                }
            case APPLY:
                switch (source) {
                    case CLASS_SCHEDULE:
                    case COMMITTED_JOB:
                    case OPEN_OFFER:
                        return Severity.STRONG_WARNING;
                    case INTERVIEW_STAGE:
                        return Severity.WARNING;
                    case PENDING_APPLICATION:
                        return Severity.NOTICE;
                    default:
                        return Severity.WARNING;
                }
            case INTERVIEW_PICK:
            default:
                switch (source) {
                    case CLASS_SCHEDULE:
                    case COMMITTED_JOB:
                    case OPEN_OFFER:
                        return Severity.STRONG_WARNING;
                    case PENDING_APPLICATION:
                        return null;
                    default:
                        return Severity.WARNING;
                }
        }
    }

    @Nullable
    private static String buildWeeklyHoursWarning(
            @Nullable Student student,
            @NonNull WorkWindow targetWindow,
            @Nullable String targetApplicationId,
            @Nullable String targetJobId,
            @Nullable List<Application> existingApplications,
            @NonNull Date referenceTime) {
        if (student == null || student.maxHoursPerWeek <= 0) return null;
        double targetHours = targetWindow.effectiveHoursPerWeek();
        if (targetHours <= 0) return null;
        double committedHours = 0;
        if (existingApplications != null) {
            for (Application existingApplication : existingApplications) {
                if (existingApplication == null
                        || isSameApplication(existingApplication, targetApplicationId, targetJobId)) continue;
                String tier = ApplicationStatusRules.getConflictTier(existingApplication, referenceTime);
                if (!AppConstants.CONFLICT_TIER_COMMITTED.equals(tier)) continue;
                WorkWindow existingWindow = WorkWindow.fromApplication(existingApplication);
                if (!ScheduleTimeUtil.dateRangesOverlap(targetWindow.startDate, targetWindow.endDate,
                        existingWindow.startDate, existingWindow.endDate)) continue;
                committedHours += existingWindow.effectiveHoursPerWeek();
            }
        }
        double combinedHours = committedHours + targetHours;
        if (combinedHours <= student.maxHoursPerWeek) return null;
        return String.format(Locale.US,
                "Combined weekly hours (%s hrs: %s from committed jobs + %s from this job) exceed your maximum of %d hrs/week.",
                MinorSafeguardChecker.formatHours(combinedHours),
                MinorSafeguardChecker.formatHours(committedHours),
                MinorSafeguardChecker.formatHours(targetHours),
                student.maxHoursPerWeek);
    }

    private static boolean isSameApplication(
            @NonNull Application existingApplication,
            @Nullable String targetApplicationId,
            @Nullable String targetJobId) {
        if (targetApplicationId != null && targetApplicationId.equals(existingApplication.applicationId)) return true;
        return targetJobId != null && targetJobId.equals(existingApplication.jobId);
    }

    @NonNull
    private static String classLabel(@NonNull Student.ScheduleBlock classBlock) {
        return !ScheduleTimeUtil.isBlank(classBlock.label) ? classBlock.label.trim() : "class";
    }

    @NonNull
    private static String applicationLabel(@NonNull Application application) {
        String jobTitle = !ScheduleTimeUtil.isBlank(application.jobTitle) ? application.jobTitle.trim() : "Another job";
        return jobTitle + " (" + AppConstants.getStudentStatusLabel(application.status) + ")";
    }
}
