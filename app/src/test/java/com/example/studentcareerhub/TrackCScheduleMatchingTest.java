package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.util.MatchingUtil;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TrackCScheduleMatchingTest {

    private static Date dateOf(int year, int monthOneBased, int day, int hour24, int minute) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, monthOneBased - 1, day, hour24, minute, 0);
        return calendar.getTime();
    }

    private static Student buildStudent(Date birthDate, int maxHoursPerWeek) {
        Student student = new Student();
        student.uid = "student_1";
        student.birthDate = birthDate;
        student.maxHoursPerWeek = maxHoursPerWeek;
        student.isVerified = true;
        student.skills = Arrays.asList("Customer Service", "Cashier / POS");
        student.course = "BS Computer Science";
        return student;
    }

    private static Job buildJob(
            String jobId,
            String title,
            List<String> workDays,
            String startTime,
            String endTime,
            Date startDate,
            Date endDate) {
        Job job = new Job();
        job.jobId = jobId;
        job.title = title;
        job.jobState = AppConstants.JOB_STATE_ACTIVE;
        job.workDays = workDays;
        job.startTime = startTime;
        job.endTime = endTime;
        job.startDate = startDate;
        job.endDate = endDate;
        job.hoursPerWeek = 12;
        job.slotsNeeded = 2;
        job.slotsFilled = 0;
        job.isVerified = true;
        job.minimumAge = AppConstants.MINIMUM_WORKING_AGE;
        return job;
    }

    private static Application buildApplication(
            String applicationId,
            String jobId,
            String title,
            String status,
            List<String> workDays,
            String startTime,
            String endTime,
            Date startDate,
            Date endDate) {
        Application application = new Application();
        application.applicationId = applicationId;
        application.jobId = jobId;
        application.jobTitle = title;
        application.status = status;
        application.workDays = workDays;
        application.startTime = startTime;
        application.endTime = endTime;
        application.startDate = startDate;
        application.endDate = endDate;
        application.hoursPerWeek = 12;
        return application;
    }

    @Test
    public void conflictChecker_classSchedule_warnsOnApplyAndBlocksOnOfferAccept() {
        Date now = dateOf(2026, 6, 1, 9, 0);
        Student student = buildStudent(dateOf(2005, 1, 10, 0, 0), 20);
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("MON", "09:00", "12:00", "CS 101"));

        Job overlappingJob = buildJob("job_1", "Cafe Barista",
                Arrays.asList("MON", "WED"), "10:00", "14:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));

        ScheduleConflictChecker.Result applyResult = ScheduleConflictChecker.checkJobForApply(
                student, overlappingJob, Collections.emptyList(), now);
        assertFalse(applyResult.isAcceptanceBlocked());
        assertTrue(applyResult.hasStrongWarnings());
        assertTrue(applyResult.hasClassConflict());

        Application offeredApp = buildApplication("app_1", "job_1", "Cafe Barista",
                AppConstants.STATUS_OFFERED, Arrays.asList("MON", "WED"), "10:00", "14:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));
        offeredApp.offer = new Application.Offer();
        offeredApp.offer.expiresAt = dateOf(2026, 6, 4, 23, 59);

        ScheduleConflictChecker.Result acceptResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, offeredApp, Collections.emptyList(), now);
        assertTrue(acceptResult.isAcceptanceBlocked());
        assertTrue(acceptResult.hasClassConflict());
    }

    @Test
    public void conflictChecker_allFourTiers_behaveCorrectlyOnOfferAccept() {
        Date now = dateOf(2026, 6, 1, 9, 0);
        Student student = buildStudent(dateOf(2005, 1, 10, 0, 0), 30);

        Application targetOffer = buildApplication("app_target", "job_target", "Target Job",
                AppConstants.STATUS_OFFERED, Arrays.asList("MON", "WED"), "13:00", "17:00",
                dateOf(2026, 6, 10, 0, 0), dateOf(2026, 7, 10, 0, 0));
        targetOffer.offer = new Application.Offer();
        targetOffer.offer.expiresAt = dateOf(2026, 6, 4, 23, 59);

        // Tier 1: COMMITTED (ACTIVE) -> BLOCK
        Application committedActive = buildApplication("app_active", "job_active", "Active Job",
                AppConstants.STATUS_ACTIVE, Arrays.asList("MON"), "14:00", "18:00",
                dateOf(2026, 6, 1, 0, 0), dateOf(2026, 7, 1, 0, 0));
        ScheduleConflictChecker.Result committedResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetOffer, Collections.singletonList(committedActive), now);
        assertTrue(committedResult.isAcceptanceBlocked());
        assertEquals(ScheduleConflictChecker.Severity.BLOCK, committedResult.conflicts.get(0).severity);

        // Tier 2: OPEN_OFFER -> BLOCK and lists conflicting open offer id
        Application otherOpenOffer = buildApplication("app_offer_2", "job_offer_2", "Second Offer",
                AppConstants.STATUS_OFFERED, Arrays.asList("WED"), "15:00", "18:00",
                dateOf(2026, 6, 10, 0, 0), dateOf(2026, 7, 10, 0, 0));
        otherOpenOffer.offer = new Application.Offer();
        otherOpenOffer.offer.expiresAt = dateOf(2026, 6, 5, 23, 59);
        ScheduleConflictChecker.Result openOfferResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetOffer, Collections.singletonList(otherOpenOffer), now);
        assertTrue(openOfferResult.isAcceptanceBlocked());
        assertEquals(Collections.singletonList("app_offer_2"),
                openOfferResult.conflictingOpenOfferApplicationIds());

        // Tier 3: INTERVIEW_STAGE (INTERVIEW_DONE) -> NOTICE only on accept
        Application interviewApp = buildApplication("app_iv", "job_iv", "Interview Job",
                AppConstants.STATUS_INTERVIEW_DONE, Arrays.asList("MON"), "14:00", "16:00",
                dateOf(2026, 6, 10, 0, 0), dateOf(2026, 7, 10, 0, 0));
        ScheduleConflictChecker.Result interviewResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetOffer, Collections.singletonList(interviewApp), now);
        assertFalse(interviewResult.isAcceptanceBlocked());
        assertEquals(1, interviewResult.withSeverity(ScheduleConflictChecker.Severity.NOTICE).size());

        // Tier 4: PENDING (UNDER_REVIEW) -> NOTICE only on apply and accept
        Application pendingApp = buildApplication("app_pending", "job_pending", "Pending Job",
                AppConstants.STATUS_UNDER_REVIEW, Arrays.asList("MON"), "14:00", "16:00",
                dateOf(2026, 6, 10, 0, 0), dateOf(2026, 7, 10, 0, 0));
        ScheduleConflictChecker.Result pendingResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetOffer, Collections.singletonList(pendingApp), now);
        assertFalse(pendingResult.isAcceptanceBlocked());
        assertEquals(1, pendingResult.withSeverity(ScheduleConflictChecker.Severity.NOTICE).size());
    }

    @Test
    public void conflictChecker_expiredOfferIgnoredImmediately_andNonOverlappingDatesDoNotConflict() {
        Date now = dateOf(2026, 6, 5, 12, 0);
        Student student = buildStudent(dateOf(2005, 1, 10, 0, 0), 30);

        Application targetOffer = buildApplication("app_target", "job_target", "July Job",
                AppConstants.STATUS_OFFERED, Arrays.asList("MON", "WED"), "13:00", "17:00",
                dateOf(2026, 7, 1, 0, 0), dateOf(2026, 7, 30, 0, 0));
        targetOffer.offer = new Application.Offer();
        targetOffer.offer.expiresAt = dateOf(2026, 6, 10, 23, 59);

        // Expired OFFERED app (status still OFFERED, but expiresAt is in the past)
        Application expiredOffer = buildApplication("app_expired", "job_expired", "Expired Offer",
                AppConstants.STATUS_OFFERED, Arrays.asList("MON", "WED"), "13:00", "17:00",
                dateOf(2026, 7, 1, 0, 0), dateOf(2026, 7, 30, 0, 0));
        expiredOffer.offer = new Application.Offer();
        expiredOffer.offer.expiresAt = dateOf(2026, 6, 5, 11, 59);

        // Committed June job whose date range ends before July Job starts
        Application juneJob = buildApplication("app_june", "job_june", "June Event Job",
                AppConstants.STATUS_HIRED, Arrays.asList("MON", "WED"), "13:00", "17:00",
                dateOf(2026, 6, 1, 0, 0), dateOf(2026, 6, 20, 0, 0));

        ScheduleConflictChecker.Result result = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetOffer, Arrays.asList(expiredOffer, juneJob), now);
        assertFalse(result.isAcceptanceBlocked());
        assertTrue(result.conflicts.isEmpty());
    }

    @Test
    public void conflictChecker_restBufferAndWeeklyHoursWarning() {
        Date now = dateOf(2026, 6, 1, 9, 0);
        Student student = buildStudent(dateOf(2005, 1, 10, 0, 0), 20);
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("TUE", "09:00", "12:00", "Math"));

        // 15-minute gap between 12:00 class end and 12:15 shift start (< 30 min buffer)
        Job tightJob = buildJob("job_tight", "Library Assistant",
                Arrays.asList("TUE", "THU"), "12:15", "17:15",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));
        tightJob.hoursPerWeek = 10;

        Application committedJob = buildApplication("app_c", "job_c", "Weekend Store",
                AppConstants.STATUS_HIRED, Arrays.asList("SAT", "SUN"), "08:00", "14:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));
        committedJob.hoursPerWeek = 12;

        ScheduleConflictChecker.Result result = ScheduleConflictChecker.checkJobForApply(
                student, tightJob, Collections.singletonList(committedJob), now);
        assertFalse(result.hasStrongWarnings());
        assertEquals(1, result.withSeverity(ScheduleConflictChecker.Severity.WARNING).size());
        assertEquals(ScheduleConflictChecker.ConflictSource.REST_BUFFER, result.conflicts.get(0).source);
        assertNotNull(result.weeklyHoursWarning); // 12 + 10 = 22 > 20
        assertNotNull(result.workingStudentNotice);
    }

    @Test
    public void minorSafeguards_age14Blocked_age16NightAndHazardousBlocked_turning18BeforeStartAllowed() {
        Date today = dateOf(2026, 6, 1, 9, 0);
        Date jobStart = dateOf(2026, 7, 1, 0, 0);
        Date jobEnd = dateOf(2026, 8, 15, 0, 0);

        // 14-year-old blocked from any job
        Student student14 = buildStudent(dateOf(2012, 1, 1, 0, 0), 20);
        Job safeDayJob = buildJob("job_safe", "Cashier",
                Arrays.asList("MON", "WED", "FRI"), "09:00", "13:00", jobStart, jobEnd);
        MinorSafeguardChecker.SafeguardResult result14 =
                MinorSafeguardChecker.checkApplyEligibility(student14, safeDayJob, today);
        assertFalse(result14.allowed);

        // 16-year-old allowed on safe daytime job with notice, blocked on night/hazardous/>8h/week
        Student student16 = buildStudent(dateOf(2010, 1, 1, 0, 0), 20);
        assertTrue(MinorSafeguardChecker.isMinor(student16));

        MinorSafeguardChecker.SafeguardResult safe16 =
                MinorSafeguardChecker.checkApplyEligibility(student16, safeDayJob, today);
        assertTrue(safe16.allowed);
        assertTrue(safe16.isMinorOnEffectiveDate);
        assertFalse(safe16.notices.isEmpty());

        Job nightJob = buildJob("job_night", "Night Crew",
                Arrays.asList("MON", "WED"), "18:00", "23:00", jobStart, jobEnd);
        MinorSafeguardChecker.SafeguardResult night16 =
                MinorSafeguardChecker.checkApplyEligibility(student16, nightJob, today);
        assertFalse(night16.allowed);

        Job hazardousJob = buildJob("job_haz", "Factory Helper",
                Arrays.asList("MON", "WED"), "09:00", "13:00", jobStart, jobEnd);
        hazardousJob.isHazardous = true;
        MinorSafeguardChecker.SafeguardResult haz16 =
                MinorSafeguardChecker.checkApplyEligibility(student16, hazardousJob, today);
        assertFalse(haz16.allowed);

        // Offer terms changing to 9h/day must block both send/accept and keep employer summary free of age/birthDate
        Application.Offer longOffer = new Application.Offer();
        longOffer.workDays = Arrays.asList("MON", "TUE");
        longOffer.startTime = "08:00";
        longOffer.endTime = "17:30"; // 9.5 hours > 8h limit
        longOffer.startDate = jobStart;
        MinorSafeguardChecker.SafeguardResult offerCheck =
                MinorSafeguardChecker.checkOfferTerms(student16, safeDayJob, longOffer, today);
        assertFalse(offerCheck.allowed);
        assertFalse(offerCheck.employerSafeSummary().contains("16"));

        // Student turning 18 on 2026-06-15 (before jobStart 2026-07-01) is 18 on startDate
        Student turning18Student = buildStudent(dateOf(2008, 6, 15, 0, 0), 40);
        MinorSafeguardChecker.SafeguardResult turning18Result =
                MinorSafeguardChecker.checkApplyEligibility(turning18Student, nightJob, today);
        assertTrue(turning18Result.allowed);
        assertFalse(turning18Result.isMinorOnEffectiveDate);
        assertEquals(Integer.valueOf(18), turning18Result.ageOnEffectiveDate);
    }

    @Test
    public void minorSafeguards_spesAgeAndWorkingDays() {
        Date today = dateOf(2026, 6, 1, 9, 0);
        Student student31 = buildStudent(dateOf(1995, 1, 1, 0, 0), 40);

        Job spesJob = buildJob("job_spes", "SPES Clerk",
                Arrays.asList("MON", "TUE", "WED", "THU", "FRI"), "08:00", "17:00",
                dateOf(2026, 6, 1, 0, 0), dateOf(2026, 6, 30, 0, 0));
        spesJob.jobType = AppConstants.JOB_TYPE_SPES;
        spesJob.maximumAge = AppConstants.SPES_MAXIMUM_AGE;

        MinorSafeguardChecker.SafeguardResult overAge =
                MinorSafeguardChecker.checkApplyEligibility(student31, spesJob, today);
        assertFalse(overAge.allowed);

        // 22 weekdays in June 2026 -> valid (20..78), 5 weekdays -> violation
        assertNull(MinorSafeguardChecker.spesDurationViolation(
                AppConstants.JOB_TYPE_SPES,
                dateOf(2026, 6, 1, 0, 0),
                dateOf(2026, 6, 30, 0, 0),
                spesJob.workDays));
        assertNotNull(MinorSafeguardChecker.spesDurationViolation(
                AppConstants.JOB_TYPE_SPES,
                dateOf(2026, 6, 1, 0, 0),
                dateOf(2026, 6, 5, 0, 0),
                spesJob.workDays));
    }

    @Test
    public void matchingUtil_activeFilterAndRanking() {
        Date now = dateOf(2026, 6, 1, 9, 0);
        Student student = buildStudent(dateOf(2005, 1, 10, 0, 0), 20);
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("MON", "08:00", "11:00", "Algorithms"));
        student.availability = Arrays.asList(
                new Student.ScheduleBlock("TUE", "13:00", "18:00", "Free"),
                new Student.ScheduleBlock("THU", "13:00", "18:00", "Free"));

        Job unmigratedJob = new Job();
        unmigratedJob.jobId = "old_job";
        unmigratedJob.status = AppConstants.JOB_ACTIVE; // missing jobState
        assertFalse(MatchingUtil.isJobOpenForStudents(unmigratedJob, now));

        Job expiredJob = buildJob("exp_job", "Expired", Arrays.asList("TUE"), "13:00", "17:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));
        expiredJob.applicationDeadline = dateOf(2026, 5, 31, 0, 0);
        assertFalse(MatchingUtil.isJobOpenForStudents(expiredJob, now));

        Job greatJob = buildJob("great_job", "Customer Service Cashier",
                Arrays.asList("TUE", "THU"), "13:00", "17:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));
        greatJob.hoursPerWeek = 8;
        assertTrue(MatchingUtil.isJobOpenForStudents(greatJob, now));

        Job conflictingJob = buildJob("conflict_job", "Morning Helper",
                Arrays.asList("MON"), "09:00", "12:00",
                dateOf(2026, 6, 5, 0, 0), dateOf(2026, 7, 5, 0, 0));

        List<Job> jobs = Arrays.asList(conflictingJob, greatJob);
        Map<String, MatchingUtil.MatchResult> results = MatchingUtil.rankJobsByMatch(
                student, jobs, Collections.emptyList(), now);
        MatchingUtil.sortJobsByMatch(jobs, results);

        assertEquals("great_job", jobs.get(0).jobId);
        assertTrue(results.get("great_job").score >= 75);
        assertEquals(MatchingUtil.MatchLevel.CONFLICT, results.get("conflict_job").level);
        assertTrue(MatchingUtil.matchesStudentAvailability(student, greatJob, Collections.emptyList(), now));
        assertFalse(MatchingUtil.matchesStudentAvailability(student, conflictingJob, Collections.emptyList(), now));
    }
}
