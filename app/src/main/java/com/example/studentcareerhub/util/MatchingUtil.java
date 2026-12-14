package com.example.studentcareerhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Track C job visibility, matching, and ranking utility (pure Java, JVM unit-testable).
 * Ranks active jobs by student availability/schedule, skills/course alignment, and preferences
 * while surfacing schedule conflicts and age/minor blocks clearly on the student side.
 */
public final class MatchingUtil {

    public enum MatchLevel {
        GREAT_MATCH,
        GOOD_MATCH,
        FAIR_MATCH,
        LOW_MATCH,
        CONFLICT,
        INELIGIBLE
    }

    public static final class MatchResult {
        public final int score;
        @NonNull public final MatchLevel level;
        @NonNull public final String badgeLabel;
        @NonNull public final String summaryReason;
        public final boolean hasScheduleConflict;
        public final boolean hasAgeOrMinorBlock;
        public final boolean fitsAvailability;
        public final int matchedSkillsCount;

        public MatchResult(
                int score,
                @NonNull MatchLevel level,
                @NonNull String badgeLabel,
                @NonNull String summaryReason,
                boolean hasScheduleConflict,
                boolean hasAgeOrMinorBlock,
                boolean fitsAvailability,
                int matchedSkillsCount) {
            this.score = Math.max(0, Math.min(100, score));
            this.level = level;
            this.badgeLabel = badgeLabel;
            this.summaryReason = summaryReason;
            this.hasScheduleConflict = hasScheduleConflict;
            this.hasAgeOrMinorBlock = hasAgeOrMinorBlock;
            this.fitsAvailability = fitsAvailability;
            this.matchedSkillsCount = matchedSkillsCount;
        }
    }

    private MatchingUtil() {}

    /**
     * Returns true ONLY when the job has {@code jobState == ACTIVE} (never unmigrated null-state
     * jobs), its {@code applicationDeadline} has not passed, and it still has open slots.
     */
    public static boolean isJobOpenForStudents(@Nullable Job job, @Nullable Date now) {
        if (job == null) return false;
        if (!AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)) return false;
        Date referenceTime = now != null ? now : new Date();
        if (ScheduleTimeUtil.isDeadlinePassed(job.applicationDeadline, referenceTime)) return false;
        return job.slotsNeeded <= 0 || job.slotsFilled < job.slotsNeeded;
    }

    /**
     * Computes a student-side match score (0-100), badge, and concise reason for a job.
     */
    @NonNull
    public static MatchResult evaluateMatch(
            @Nullable Student student,
            @NonNull Job job,
            @Nullable List<Application> studentApplications,
            @Nullable Date now) {
        Date referenceTime = now != null ? now : new Date();

        // 1. Age / minor safeguards (only block when birthDate is known; missing birthDate is caught at apply time)
        MinorSafeguardChecker.SafeguardResult safeguardResult =
                MinorSafeguardChecker.checkApplyEligibility(student, job, referenceTime);
        if (!safeguardResult.allowed && !safeguardResult.birthDateMissing) {
            String blockReason = safeguardResult.firstBlockReason();
            return new MatchResult(
                    0,
                    MatchLevel.INELIGIBLE,
                    "Ineligible",
                    blockReason != null ? blockReason : "Does not meet age or minor safeguards",
                    false,
                    true,
                    false,
                    0);
        }

        // 2. Schedule conflicts (class schedule, committed jobs, open offers, rest buffer, hours cap)
        ScheduleConflictChecker.Result conflictResult =
                ScheduleConflictChecker.checkJobForApply(student, job, studentApplications, referenceTime);
        boolean hasStrongConflict = conflictResult.hasStrongWarnings();
        boolean hasClassConflict = conflictResult.hasClassConflict();
        boolean hasRestOrInterviewWarning =
                !conflictResult.withSeverity(ScheduleConflictChecker.Severity.WARNING).isEmpty();
        boolean exceedsMaxHours = conflictResult.weeklyHoursWarning != null;

        // 3. Availability & schedule fit (0..45 pts)
        double availabilityRatio = computeAvailabilityFitRatio(student, job);
        boolean fitsAvailability = !hasStrongConflict && availabilityRatio >= 0.5;
        int availabilityPoints = (int) Math.round(availabilityRatio * 35.0);
        if (!exceedsMaxHours && student != null && student.maxHoursPerWeek > 0 && job.hoursPerWeek > 0) {
            if (job.hoursPerWeek <= student.maxHoursPerWeek) {
                availabilityPoints += 10;
            }
        } else if (availabilityRatio >= 0.75) {
            availabilityPoints += 10;
        }
        availabilityPoints = Math.min(45, availabilityPoints);

        // 4. Skills & course alignment (0..35 pts)
        List<String> matchedSkills = findMatchedSkills(student, job);
        boolean courseMatched = matchesCourse(student, job);
        int skillPoints = computeSkillPoints(student, matchedSkills.size(), courseMatched);

        // 5. Preferences & job quality (0..20 pts)
        int preferencePoints = 0;
        if (job.isVerified) preferencePoints += 10;
        ScheduleConflictChecker.WorkWindow jobWindow = ScheduleConflictChecker.WorkWindow.fromJob(job);
        if (jobWindow.isComplete()) preferencePoints += 5;
        if (!hasRestOrInterviewWarning && !exceedsMaxHours) preferencePoints += 5;

        int rawScore = availabilityPoints + skillPoints + preferencePoints;

        if (hasStrongConflict) {
            int penalizedScore = Math.max(10, Math.min(35, rawScore / 3));
            String conflictBadge = hasClassConflict ? "Class Conflict" : "Schedule Conflict";
            String conflictSummary = !conflictResult.conflicts.isEmpty()
                    ? conflictResult.conflicts.get(0).message
                    : "Overlaps your class schedule or existing offer/job";
            return new MatchResult(
                    penalizedScore,
                    MatchLevel.CONFLICT,
                    conflictBadge,
                    conflictSummary,
                    true,
                    false,
                    false,
                    matchedSkills.size());
        }

        if (exceedsMaxHours) {
            rawScore = Math.max(20, rawScore - 15);
        } else if (hasRestOrInterviewWarning) {
            rawScore = Math.max(25, rawScore - 8);
        }

        int finalScore = Math.max(0, Math.min(100, rawScore));
        MatchLevel level;
        if (finalScore >= 75) {
            level = MatchLevel.GREAT_MATCH;
        } else if (finalScore >= 55) {
            level = MatchLevel.GOOD_MATCH;
        } else if (finalScore >= 35) {
            level = MatchLevel.FAIR_MATCH;
        } else {
            level = MatchLevel.LOW_MATCH;
        }

        String badgeLabel = finalScore + "% Match";
        String summaryReason = buildSummaryReason(
                student, matchedSkills, courseMatched, fitsAvailability,
                exceedsMaxHours, hasRestOrInterviewWarning, job.isVerified);

        return new MatchResult(
                finalScore,
                level,
                badgeLabel,
                summaryReason,
                false,
                false,
                fitsAvailability,
                matchedSkills.size());
    }

    @NonNull
    public static Map<String, MatchResult> rankJobsByMatch(
            @Nullable Student student,
            @NonNull List<Job> jobs,
            @Nullable List<Application> studentApplications,
            @Nullable Date now) {
        Map<String, MatchResult> resultsByJobId = new HashMap<>();
        Date referenceTime = now != null ? now : new Date();
        for (Job job : jobs) {
            if (job == null || job.jobId == null) continue;
            resultsByJobId.put(job.jobId, evaluateMatch(student, job, studentApplications, referenceTime));
        }
        return resultsByJobId;
    }

    /**
     * Sorts jobs in place from highest match score to lowest, breaking ties by newest {@code createdAt}.
     */
    public static void sortJobsByMatch(
            @NonNull List<Job> jobs,
            @NonNull Map<String, MatchResult> matchResultsByJobId) {
        Collections.sort(jobs, (firstJob, secondJob) -> {
            MatchResult firstResult = firstJob.jobId != null ? matchResultsByJobId.get(firstJob.jobId) : null;
            MatchResult secondResult = secondJob.jobId != null ? matchResultsByJobId.get(secondJob.jobId) : null;
            int firstScore = firstResult != null ? firstResult.score : 0;
            int secondScore = secondResult != null ? secondResult.score : 0;
            int scoreComparison = Integer.compare(secondScore, firstScore);
            if (scoreComparison != 0) return scoreComparison;
            long firstCreatedAt = firstJob.createdAt != null ? firstJob.createdAt.getTime() : 0L;
            long secondCreatedAt = secondJob.createdAt != null ? secondJob.createdAt.getTime() : 0L;
            return Long.compare(secondCreatedAt, firstCreatedAt);
        });
    }

    /**
     * Returns true when a job does not conflict with the student's classes/committed jobs/open offers
     * and matches either their structured {@code availability} blocks or legacy {@code scheduleAvailable} tags.
     */
    public static boolean matchesStudentAvailability(
            @Nullable Student student,
            @NonNull Job job,
            @Nullable List<Application> studentApplications,
            @Nullable Date now) {
        if (student == null) return true;
        ScheduleConflictChecker.Result conflictResult =
                ScheduleConflictChecker.checkJobForApply(student, job, studentApplications, now);
        if (conflictResult.hasStrongWarnings()) {
            return false;
        }
        boolean hasAvailabilityBlocks = student.availability != null && !student.availability.isEmpty();
        boolean hasAvailabilityTags = student.scheduleAvailable != null && !student.scheduleAvailable.isEmpty();
        if (!hasAvailabilityBlocks && !hasAvailabilityTags) {
            return true;
        }
        return computeAvailabilityFitRatio(student, job) >= 0.5;
    }

    /**
     * Computes a 0.0..1.0 availability fit ratio using {@code student.availability} blocks first,
     * falling back to {@code student.scheduleAvailable} tags.
     */
    static double computeAvailabilityFitRatio(@Nullable Student student, @NonNull Job job) {
        if (student == null) return 0.5;

        Set<String> jobDays = ScheduleTimeUtil.normalizeDays(job.workDays);
        Integer jobStartMinute = ScheduleTimeUtil.parseMinutesOfDay(job.startTime);
        Integer jobEndMinute = ScheduleTimeUtil.parseMinutesOfDay(job.endTime);

        if (student.availability != null && !student.availability.isEmpty() && !jobDays.isEmpty()) {
            int coveredDays = 0;
            for (String workDay : jobDays) {
                if (isDayCoveredByAvailability(workDay, jobStartMinute, jobEndMinute, student.availability)) {
                    coveredDays++;
                }
            }
            return (double) coveredDays / (double) jobDays.size();
        }

        if (student.scheduleAvailable != null && !student.scheduleAvailable.isEmpty()) {
            List<String> jobTags = job.getScheduleList();
            if (!jobTags.isEmpty()) {
                for (String jobTag : jobTags) {
                    if (matchesScheduleTag(jobTag, student.scheduleAvailable)) {
                        return 1.0;
                    }
                }
                return 0.0;
            }
            if (!jobDays.isEmpty()) {
                int coveredDays = 0;
                for (String workDay : jobDays) {
                    if (isDayCoveredByScheduleTags(workDay, jobStartMinute, student.scheduleAvailable)) {
                        coveredDays++;
                    }
                }
                return (double) coveredDays / (double) jobDays.size();
            }
        }

        return 0.5;
    }

    private static boolean isDayCoveredByAvailability(
            @NonNull String workDay,
            @Nullable Integer jobStartMinute,
            @Nullable Integer jobEndMinute,
            @NonNull List<Student.ScheduleBlock> availabilityBlocks) {
        for (Student.ScheduleBlock availabilityBlock : availabilityBlocks) {
            if (availabilityBlock == null) continue;
            if (!workDay.equals(ScheduleTimeUtil.normalizeDay(availabilityBlock.dayOfWeek))) continue;
            if (jobStartMinute == null || jobEndMinute == null) {
                return true;
            }
            Integer freeStart = ScheduleTimeUtil.parseMinutesOfDay(availabilityBlock.startTime);
            Integer freeEnd = ScheduleTimeUtil.parseMinutesOfDay(availabilityBlock.endTime);
            if (freeStart == null || freeEnd == null) {
                return true;
            }
            if (freeStart <= jobStartMinute && freeEnd >= jobEndMinute) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesScheduleTag(@Nullable String jobTag, @NonNull List<String> studentTags) {
        if (ScheduleTimeUtil.isBlank(jobTag)) return false;
        String trimmedJobTag = jobTag.trim();
        for (String studentTag : studentTags) {
            if (ScheduleTimeUtil.isBlank(studentTag)) continue;
            String trimmedStudentTag = studentTag.trim();
            if (trimmedJobTag.equalsIgnoreCase(trimmedStudentTag)) return true;
            if ("Weekdays (Flexible)".equalsIgnoreCase(trimmedStudentTag)
                    && (trimmedJobTag.startsWith("MWF") || trimmedJobTag.startsWith("TTh"))) {
                return true;
            }
            if ("Weekends (Flexible)".equalsIgnoreCase(trimmedStudentTag)
                    && ("Saturday".equalsIgnoreCase(trimmedJobTag) || "Sunday".equalsIgnoreCase(trimmedJobTag))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDayCoveredByScheduleTags(
            @NonNull String workDay,
            @Nullable Integer jobStartMinute,
            @NonNull List<String> studentTags) {
        boolean isWeekend = "SAT".equals(workDay) || "SUN".equals(workDay);
        String timePeriod = null;
        if (jobStartMinute != null) {
            if (jobStartMinute < 12 * 60) {
                timePeriod = "Morning";
            } else if (jobStartMinute < 17 * 60) {
                timePeriod = "Afternoon";
            } else {
                timePeriod = "Evening";
            }
        }
        for (String rawTag : studentTags) {
            if (ScheduleTimeUtil.isBlank(rawTag)) continue;
            String tag = rawTag.trim();
            if (!isWeekend && "Weekdays (Flexible)".equalsIgnoreCase(tag)) return true;
            if (isWeekend && "Weekends (Flexible)".equalsIgnoreCase(tag)) return true;
            if ("SAT".equals(workDay) && "Saturday".equalsIgnoreCase(tag)) return true;
            if ("SUN".equals(workDay) && "Sunday".equalsIgnoreCase(tag)) return true;
            boolean matchesMwf = ("MON".equals(workDay) || "WED".equals(workDay) || "FRI".equals(workDay))
                    && tag.startsWith("MWF");
            boolean matchesTth = ("TUE".equals(workDay) || "THU".equals(workDay))
                    && tag.startsWith("TTh");
            if ((matchesMwf || matchesTth) && (timePeriod == null || tag.endsWith(timePeriod))) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static List<String> findMatchedSkills(@Nullable Student student, @NonNull Job job) {
        if (student == null || student.skills == null || student.skills.isEmpty()) {
            return Collections.emptyList();
        }
        String searchableJobText = buildSearchableJobText(job);
        Set<String> matched = new LinkedHashSet<>();
        for (String skill : student.skills) {
            if (ScheduleTimeUtil.isBlank(skill)) continue;
            String normalizedSkill = skill.trim().toLowerCase(Locale.US);
            if (searchableJobText.contains(normalizedSkill)) {
                matched.add(skill.trim());
                continue;
            }
            // Also check individual tokens (e.g. "Cashier / POS" -> "cashier", "pos")
            String[] tokens = normalizedSkill.split("[/\\s,]+");
            for (String token : tokens) {
                if (token.length() >= 3 && searchableJobText.contains(token)) {
                    matched.add(skill.trim());
                    break;
                }
            }
        }
        return new ArrayList<>(matched);
    }

    private static boolean matchesCourse(@Nullable Student student, @NonNull Job job) {
        if (student == null || ScheduleTimeUtil.isBlank(student.course)) return false;
        String searchableJobText = buildSearchableJobText(job);
        String course = student.course.trim().toLowerCase(Locale.US)
                .replaceFirst("^b[sa]\\s+", "");
        if (course.isEmpty()) return false;
        if (searchableJobText.contains(course)) return true;
        String[] tokens = course.split("\\s+");
        for (String token : tokens) {
            if (token.length() >= 4 && searchableJobText.contains(token)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String buildSearchableJobText(@NonNull Job job) {
        StringBuilder builder = new StringBuilder();
        appendLower(builder, job.title);
        appendLower(builder, job.category);
        appendLower(builder, job.description);
        appendLower(builder, job.qualifications);
        appendLower(builder, job.responsibilities);
        return builder.toString();
    }

    private static void appendLower(@NonNull StringBuilder builder, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            builder.append(' ').append(value.toLowerCase(Locale.US));
        }
    }

    private static int computeSkillPoints(
            @Nullable Student student,
            int matchedSkillCount,
            boolean courseMatched) {
        if (student == null || student.skills == null || student.skills.isEmpty()) {
            return courseMatched ? 22 : 12;
        }
        int basePoints;
        if (matchedSkillCount >= 3) {
            basePoints = 30;
        } else if (matchedSkillCount == 2) {
            basePoints = 24;
        } else if (matchedSkillCount == 1) {
            basePoints = 16;
        } else {
            basePoints = 4;
        }
        if (courseMatched) {
            basePoints += 5;
        }
        return Math.min(35, basePoints);
    }

    @NonNull
    private static String buildSummaryReason(
            @Nullable Student student,
            @NonNull List<String> matchedSkills,
            boolean courseMatched,
            boolean fitsAvailability,
            boolean exceedsMaxHours,
            boolean hasRestOrInterviewWarning,
            boolean isVerified) {
        List<String> parts = new ArrayList<>();
        if (fitsAvailability) {
            parts.add("Fits your availability");
        } else if (student != null && ((student.availability != null && !student.availability.isEmpty())
                || (student.scheduleAvailable != null && !student.scheduleAvailable.isEmpty()))) {
            parts.add("Outside preferred free hours");
        }
        if (!matchedSkills.isEmpty()) {
            parts.add(matchedSkills.size() == 1
                    ? "Matches skill: " + matchedSkills.get(0)
                    : "Matches " + matchedSkills.size() + " skills");
        } else if (courseMatched) {
            parts.add("Relevant to your course");
        }
        if (exceedsMaxHours) {
            parts.add("Exceeds your weekly hour cap");
        } else if (hasRestOrInterviewWarning) {
            parts.add("Tight gap or interview notice");
        }
        if (parts.isEmpty()) {
            return isVerified ? "Verified employer" : "Active posting";
        }
        StringBuilder summary = new StringBuilder();
        for (int index = 0; index < parts.size(); index++) {
            if (index > 0) summary.append(" · ");
            summary.append(parts.get(index));
        }
        return summary.toString();
    }
}
