package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.ui.employer.actions.ViewProfileActionHandler;
import com.example.studentcareerhub.ui.student.ApplyPreflightHelper;
import com.example.studentcareerhub.ui.student.ResumeImageRenderer;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TrackBApplicationContentTest {

    private static Date makeDate(int year, int monthOneBased, int day) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, monthOneBased - 1, day, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    @Test
    public void verificationGate_handlesAllVerificationStates() {
        Student unsubmitted = new Student();
        unsubmitted.isVerified = false;
        unsubmitted.verificationStatus = AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED;
        ApplyPreflightHelper.VerificationGateResult resUnsubmitted =
                ApplyPreflightHelper.evaluateStudentVerification(unsubmitted);
        assertFalse(resUnsubmitted.canApply);
        assertEquals(ApplyPreflightHelper.VerificationState.NOT_SUBMITTED, resUnsubmitted.state);

        Student pending = new Student();
        pending.isVerified = false;
        pending.verificationStatus = AppConstants.STUDENT_VERIFICATION_PENDING;
        ApplyPreflightHelper.VerificationGateResult resPending =
                ApplyPreflightHelper.evaluateStudentVerification(pending);
        assertFalse(resPending.canApply);
        assertEquals(ApplyPreflightHelper.VerificationState.PENDING, resPending.state);

        Student rejected = new Student();
        rejected.isVerified = false;
        rejected.verificationStatus = AppConstants.STUDENT_VERIFICATION_REJECTED;
        rejected.verificationRejectedReason = "School ID photo is blurry";
        ApplyPreflightHelper.VerificationGateResult resRejected =
                ApplyPreflightHelper.evaluateStudentVerification(rejected);
        assertFalse(resRejected.canApply);
        assertEquals(ApplyPreflightHelper.VerificationState.REJECTED, resRejected.state);
        assertTrue(resRejected.message.contains("School ID photo is blurry"));

        // Even if verificationStatus says APPROVED, isVerified must be true (matching Firestore rule)
        Student approvedFlagFalse = new Student();
        approvedFlagFalse.isVerified = false;
        approvedFlagFalse.verificationStatus = AppConstants.STUDENT_VERIFICATION_APPROVED;
        assertFalse(ApplyPreflightHelper.evaluateStudentVerification(approvedFlagFalse).canApply);

        Student verified = new Student();
        verified.isVerified = true;
        verified.verificationStatus = AppConstants.STUDENT_VERIFICATION_APPROVED;
        ApplyPreflightHelper.VerificationGateResult resVerified =
                ApplyPreflightHelper.evaluateStudentVerification(verified);
        assertTrue(resVerified.canApply);
        assertEquals(ApplyPreflightHelper.VerificationState.VERIFIED, resVerified.state);
    }

    @Test
    public void ageAndMinorChecks_useJobStartDateAndEnforceMinorSafeguards() {
        Date startDate = makeDate(2026, 6, 1);

        // 14-year-old blocked (< 15)
        Student student14 = new Student();
        student14.birthDate = makeDate(2012, 1, 15);
        Job normalDayJob = new Job();
        normalDayJob.startDate = startDate;
        normalDayJob.workDays = Arrays.asList("MON", "WED", "FRI");
        normalDayJob.startTime = "08:00";
        normalDayJob.endTime = "12:00";
        normalDayJob.hoursPerWeek = 12;
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                student14, normalDayJob, startDate).allowed);

        // 16-year-old allowed on safe day job, marked as minor
        Student student16 = new Student();
        student16.birthDate = makeDate(2010, 3, 10);
        ApplyPreflightHelper.AgeEligibilityResult minorOk =
                ApplyPreflightHelper.evaluateAgeAndMinorEligibility(student16, normalDayJob, startDate);
        assertTrue(minorOk.allowed);
        assertTrue(minorOk.isMinorApplicant);
        assertEquals(16, minorOk.ageOnStartDate);

        // 16-year-old blocked on night shift (ends at 23:00)
        Job nightJob = new Job();
        nightJob.startDate = startDate;
        nightJob.workDays = Arrays.asList("FRI", "SAT");
        nightJob.startTime = "18:00";
        nightJob.endTime = "23:00";
        nightJob.hoursPerWeek = 10;
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                student16, nightJob, startDate).allowed);

        // 16-year-old blocked on > 8 hrs/day
        Job longShiftJob = new Job();
        longShiftJob.startDate = startDate;
        longShiftJob.workDays = Arrays.asList("MON", "TUE");
        longShiftJob.startTime = "07:00";
        longShiftJob.endTime = "17:00";
        longShiftJob.hoursPerWeek = 20;
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                student16, longShiftJob, startDate).allowed);

        // 16-year-old blocked on hazardous job
        Job hazardousJob = new Job();
        hazardousJob.startDate = startDate;
        hazardousJob.workDays = Arrays.asList("SAT");
        hazardousJob.startTime = "09:00";
        hazardousJob.endTime = "13:00";
        hazardousJob.hoursPerWeek = 4;
        hazardousJob.isHazardous = true;
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                student16, hazardousJob, startDate).allowed);

        // Student who is 17 today but turns 18 before startDate IS allowed on hazardous/night job
        Student turns18BeforeStart = new Student();
        turns18BeforeStart.birthDate = makeDate(2008, 5, 15); // turns 18 on May 15, 2026
        ApplyPreflightHelper.AgeEligibilityResult adultOnStart =
                ApplyPreflightHelper.evaluateAgeAndMinorEligibility(turns18BeforeStart, hazardousJob, makeDate(2026, 4, 1));
        assertTrue(adultOnStart.allowed);
        assertFalse(adultOnStart.isMinorApplicant);
        assertEquals(18, adultOnStart.ageOnStartDate);

        // SPES maximum age (30) blocks 31-year-old
        Student student31 = new Student();
        student31.birthDate = makeDate(1995, 1, 1);
        Job spesJob = new Job();
        spesJob.startDate = startDate;
        spesJob.jobType = AppConstants.JOB_TYPE_SPES;
        spesJob.maximumAge = AppConstants.SPES_MAXIMUM_AGE;
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(
                student31, spesJob, startDate).allowed);
    }

    @Test
    public void scheduleConflictEvaluator_categorizesTiersAndIgnoresExpiredOffers() {
        Date now = makeDate(2026, 6, 1);

        Student student = new Student();
        student.maxHoursPerWeek = 20;
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("Monday", "09:00", "11:00", "IT 101"));

        Job targetJob = new Job();
        targetJob.jobId = "job_target";
        targetJob.workDays = Arrays.asList("MON", "WED", "FRI");
        targetJob.startTime = "10:00";
        targetJob.endTime = "14:00";
        targetJob.hoursPerWeek = 12;
        targetJob.startDate = makeDate(2026, 6, 5);
        targetJob.endDate = makeDate(2026, 7, 5);

        // Committed job overlapping WED 13:00-17:00
        Application committed = new Application();
        committed.jobId = "job_committed";
        committed.jobTitle = "Cafe Barista";
        committed.status = AppConstants.STATUS_HIRED;
        committed.workDays = Arrays.asList("WED");
        committed.startTime = "13:00";
        committed.endTime = "17:00";
        committed.hoursPerWeek = 12;
        committed.startDate = makeDate(2026, 6, 1);
        committed.endDate = makeDate(2026, 8, 1);

        // Expired open offer should be ignored completely
        Application expiredOffer = new Application();
        expiredOffer.jobId = "job_expired_offer";
        expiredOffer.jobTitle = "Expired Offer Job";
        expiredOffer.status = AppConstants.STATUS_OFFERED;
        expiredOffer.workDays = Arrays.asList("FRI");
        expiredOffer.startTime = "10:00";
        expiredOffer.endTime = "14:00";
        expiredOffer.offer = new Application.Offer();
        expiredOffer.offer.expiresAt = new Date(now.getTime() - 60_000L);

        // Interview-stage overlapping FRI 12:00-15:00
        Application interviewApp = new Application();
        interviewApp.jobId = "job_interview";
        interviewApp.jobTitle = "Library Assistant";
        interviewApp.status = AppConstants.STATUS_INTERVIEW_SCHEDULED;
        interviewApp.workDays = Arrays.asList("FRI");
        interviewApp.startTime = "12:00";
        interviewApp.endTime = "15:00";

        // Pending app on non-overlapping date range should be ignored
        Application laterPending = new Application();
        laterPending.jobId = "job_later";
        laterPending.jobTitle = "August Event";
        laterPending.status = AppConstants.STATUS_PENDING;
        laterPending.workDays = Arrays.asList("MON");
        laterPending.startTime = "10:00";
        laterPending.endTime = "14:00";
        laterPending.startDate = makeDate(2026, 8, 1);
        laterPending.endDate = makeDate(2026, 8, 15);

        ApplyPreflightHelper.ConflictReport report = ApplyPreflightHelper.evaluateScheduleConflicts(
                student,
                targetJob,
                Arrays.asList(committed, expiredOffer, interviewApp, laterPending),
                now);

        // Expect class overlap + committed job overlap in strongBlockingWarnings (not expiredOffer)
        assertEquals(2, report.strongBlockingWarnings.size());
        assertEquals(1, report.interviewWarnings.size());
        assertEquals(0, report.pendingNotices.size());
        // 12 committed + 12 target = 24 > 20 maxHoursPerWeek
        assertNotNull(report.hoursWarning);

        // Null/empty Track C data never throws
        ApplyPreflightHelper.ConflictReport emptyReport =
                ApplyPreflightHelper.evaluateScheduleConflicts(null, targetJob, null, now);
        assertFalse(emptyReport.hasAnyWarnings());
    }

    @Test
    public void knockoutScreeningAndResumeValidationAndViewProfileHandler() {
        Job.ScreeningQuestion q1 = new Job.ScreeningQuestion();
        q1.questionId = "q_1";
        q1.questionText = "Are you available on weekends?";
        q1.required = true;
        q1.knockoutExpectedAnswer = "Yes";

        Map<String, String> matching = new HashMap<>();
        matching.put("q_1", " yes ");
        assertFalse(ApplyPreflightHelper.hasKnockoutMismatch(
                Collections.singletonList(q1), matching));

        Map<String, String> mismatching = new HashMap<>();
        mismatching.put("q_1", "No");
        assertTrue(ApplyPreflightHelper.hasKnockoutMismatch(
                Collections.singletonList(q1), mismatching));

        ResumeImageRenderer.ResumeDraft invalidDraft = new ResumeImageRenderer.ResumeDraft();
        assertNotNull(ResumeImageRenderer.validateDraft(invalidDraft));

        ResumeImageRenderer.ResumeDraft validDraft = new ResumeImageRenderer.ResumeDraft();
        validDraft.fullName = "Juan Dela Cruz";
        validDraft.course = "BS Computer Science";
        assertNull(ResumeImageRenderer.validateDraft(validDraft));
        assertEquals("resume_juan_dela_cruz.jpg", ResumeImageRenderer.buildSafeFileName(validDraft.fullName));

        ViewProfileActionHandler handler = new ViewProfileActionHandler();
        Application app = new Application();
        app.studentId = "student_123";
        assertTrue(handler.isAvailable(app, AppConstants.ROLE_EMPLOYER));
        assertFalse(handler.isAvailable(app, AppConstants.ROLE_STUDENT));
    }
}
