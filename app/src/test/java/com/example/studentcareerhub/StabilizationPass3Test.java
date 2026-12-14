package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.ui.admin.AdminJobComplianceHelper;
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.ui.student.ApplyPreflightHelper;
import com.example.studentcareerhub.ui.student.StudentMainActivity;
import com.example.studentcareerhub.util.ChatSafetyHelper;
import com.example.studentcareerhub.util.Stage0SeedHelper;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Unit tests for Stabilization Pass 3 end-to-end flow and edge-case audit.
 */
public class StabilizationPass3Test {

    private static Date makeDate(int year, int monthOneBased, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, monthOneBased - 1, day, 0, 0, 0);
        return calendar.getTime();
    }

    private static Date offsetDays(Date base, int days) {
        return new Date(base.getTime() + days * 24L * 60L * 60L * 1000L);
    }

    private static Student makeStudentWithAge(int ageYears, Date referenceDate) {
        Student student = new Student();
        student.uid = "student_test";
        student.isVerified = true;
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(referenceDate);
        calendar.add(Calendar.YEAR, -ageYears);
        calendar.add(Calendar.DAY_OF_MONTH, -1);
        student.birthDate = calendar.getTime();
        student.maxHoursPerWeek = 40;
        return student;
    }

    private static Job makeActiveDayJob(Date startDate, Date endDate) {
        Job job = new Job();
        job.jobId = "job_active_day";
        job.title = "Cafe Barista";
        job.description = "Prepare coffee and serve customers.";
        job.category = "Food & Beverage";
        job.jobType = AppConstants.JOB_TYPE_PART_TIME;
        job.payType = AppConstants.PAY_TYPE_DAILY;
        job.payAmount = 420.0;
        job.salary = 420.0;
        job.qualifications = "Enrolled student";
        job.responsibilities = "Serve drinks and clean counter.";
        job.region = AppConstants.DEFAULT_REGION;
        job.location = "Daet, Camarines Norte";
        job.workDays = Arrays.asList("MON", "WED", "FRI");
        job.startTime = "08:00";
        job.endTime = "12:00";
        job.hoursPerWeek = 12.0;
        job.minimumAge = AppConstants.MINIMUM_WORKING_AGE;
        job.isHazardous = false;
        job.slotsNeeded = 2;
        job.slotsFilled = 0;
        job.jobState = AppConstants.JOB_STATE_ACTIVE;
        job.status = AppConstants.JOB_ACTIVE;
        job.applicationDeadline = offsetDays(startDate, -2);
        job.startDate = startDate;
        job.endDate = endDate;
        return job;
    }

    private static Application makeOfferedApplication(
            String applicationId,
            String jobId,
            String jobTitle,
            List<String> workDays,
            String startTime,
            String endTime,
            Date startDate,
            Date endDate,
            Date expiresAt) {
        Application application = new Application();
        application.applicationId = applicationId;
        application.jobId = jobId;
        application.jobTitle = jobTitle;
        application.employerName = "Local Business";
        application.studentId = "student_test";
        application.employerId = "employer_test";
        application.status = AppConstants.STATUS_OFFERED;
        application.endDate = endDate;

        Application.Offer offer = new Application.Offer();
        offer.position = jobTitle;
        offer.payType = AppConstants.PAY_TYPE_DAILY;
        offer.payRate = 450.0;
        offer.workDays = workDays;
        offer.startTime = startTime;
        offer.endTime = endTime;
        offer.hoursPerWeek = OfferHiringPolicy.computeWeeklyHours(workDays, startTime, endTime);
        offer.responsibilities = "Assist operations.";
        offer.workplaceAddress = "Daet Centro";
        offer.startDate = startDate;
        offer.expiresAt = expiresAt;
        offer.offeredAt = offsetDays(startDate, -5);
        application.offer = offer;
        application.workDays = workDays;
        application.startTime = startTime;
        application.endTime = endTime;
        application.startDate = startDate;
        application.hoursPerWeek = offer.hoursPerWeek;
        return application;
    }

    @Test
    public void slotTransactionHelper_neverWritesApplicationStatusDirectly() throws IOException {
        String source = readProjectFile(
                "app/src/main/java/com/example/studentcareerhub/util/SlotTransactionHelper.java");
        assertTrue(source.contains("ApplicationService.getInstance().confirmHireWithSlotIncrement"));
        assertFalse(source.contains("appUpdates.put(\"status\""));
        assertFalse(source.contains("AppConstants.STATUS_HIRED"));
    }

    @Test
    public void applicationSlotReopenedAt_existsAndPreventsDuplicateReopen() throws NoSuchFieldException {
        Field slotReopenedField = Application.class.getField("slotReopenedAt");
        assertEquals(Date.class, slotReopenedField.getType());

        Application endedResigned = new Application();
        endedResigned.status = AppConstants.STATUS_ENDED;
        endedResigned.endReason = AppConstants.END_REASON_RESIGNED;
        assertTrue(OfferHiringPolicy.canReopenSlotForEndedApplication(endedResigned));

        endedResigned.slotReopenedAt = new Date();
        assertFalse(OfferHiringPolicy.canReopenSlotForEndedApplication(endedResigned));
    }

    @Test
    public void adminJobCompliance_allowsOjtWithNullPayTypeAndRegion() {
        Date startDate = makeDate(2026, 7, 1);
        Job ojtJob = makeActiveDayJob(startDate, offsetDays(startDate, 45));
        ojtJob.jobType = AppConstants.JOB_TYPE_OJT;
        ojtJob.payType = null;
        ojtJob.payAmount = 0.0;
        ojtJob.salary = 0.0;
        ojtJob.region = null;

        AdminJobComplianceHelper.ComplianceReport report =
                AdminJobComplianceHelper.evaluateJobCompliance(ojtJob);
        assertFalse("OJT should not fail compliance on missing payType/region",
                report.hasBlockingViolations());
        assertFalse(report.belowMinimumWageWarning);
    }

    @Test
    public void adminLiveEditEligibility_evaluatesAgeOnJobStartDate() {
        Date today = makeDate(2026, 6, 1);
        Date futureStartDate = makeDate(2026, 7, 15);
        Job hazardousEdit = makeActiveDayJob(futureStartDate, offsetDays(futureStartDate, 30));
        hazardousEdit.isHazardous = true;
        hazardousEdit.minimumAge = AppConstants.MINOR_AGE_THRESHOLD;

        // 17 on June 1, turns 18 on June 20 (before July 15 startDate) -> eligible
        Student turning18Student = new Student();
        turning18Student.birthDate = makeDate(2008, 6, 20);
        turning18Student.maxHoursPerWeek = 40;
        assertTrue(AdminJobComplianceHelper.evaluateApplicantEligibility(
                turning18Student, hazardousEdit, today).eligible);

        // 16 on July 15 startDate -> ineligible
        Student student16 = makeStudentWithAge(16, futureStartDate);
        assertFalse(AdminJobComplianceHelper.evaluateApplicantEligibility(
                student16, hazardousEdit, today).eligible);

        // 14 on July 15 startDate -> ineligible even for non-hazardous 15+ job
        Job normalJob = makeActiveDayJob(futureStartDate, offsetDays(futureStartDate, 30));
        Student student14 = makeStudentWithAge(14, futureStartDate);
        assertFalse(AdminJobComplianceHelper.evaluateApplicantEligibility(
                student14, normalJob, today).eligible);
    }

    @Test
    public void safeguards_computeAgeOnStartDateAcrossApplyAndOfferChecks() {
        Date today = makeDate(2026, 6, 1);
        Date startDate = makeDate(2026, 7, 15);
        Date endDate = offsetDays(startDate, 30);

        Job hazardousJob = makeActiveDayJob(startDate, endDate);
        hazardousJob.isHazardous = true;
        hazardousJob.minimumAge = AppConstants.MINOR_AGE_THRESHOLD;

        Job nightJob = makeActiveDayJob(startDate, endDate);
        nightJob.workDays = Arrays.asList("MON", "WED");
        nightJob.startTime = "18:00";
        nightJob.endTime = "23:00";
        nightJob.hoursPerWeek = 10.0;

        Job longShiftJob = makeActiveDayJob(startDate, endDate);
        longShiftJob.workDays = Arrays.asList("MON", "TUE");
        longShiftJob.startTime = "07:00";
        longShiftJob.endTime = "16:30";
        longShiftJob.hoursPerWeek = 19.0;

        Student student14 = makeStudentWithAge(14, startDate);
        Student student16 = makeStudentWithAge(16, startDate);
        Student turning18BeforeStart = new Student();
        turning18BeforeStart.birthDate = makeDate(2008, 6, 20);
        turning18BeforeStart.maxHoursPerWeek = 40;

        // 14yo blocked on apply and offer
        Job safeJob = makeActiveDayJob(startDate, endDate);
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(student14, safeJob, today).allowed);
        assertFalse(MinorSafeguardChecker.checkOfferTerms(student14, safeJob, null, today).allowed);

        // 16yo blocked on night, over-hours, and hazardous jobs on apply and offer
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(student16, nightJob, today).allowed);
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(student16, longShiftJob, today).allowed);
        assertFalse(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(student16, hazardousJob, today).allowed);
        assertFalse(MinorSafeguardChecker.checkOfferTerms(student16, nightJob, null, today).allowed);
        assertFalse(MinorSafeguardChecker.checkOfferTerms(student16, longShiftJob, null, today).allowed);
        assertFalse(MinorSafeguardChecker.checkOfferTerms(student16, hazardousJob, null, today).allowed);

        // 17 today turning 18 before startDate allowed on apply and offer
        assertTrue(ApplyPreflightHelper.evaluateAgeAndMinorEligibility(turning18BeforeStart, hazardousJob, today).allowed);
        assertTrue(MinorSafeguardChecker.checkOfferTerms(turning18BeforeStart, hazardousJob, null, today).allowed);
    }

    @Test
    public void conflictCases_andExpiredOffers_behaveCleanlyAcrossAllFourCases() {
        Date now = makeDate(2026, 6, 1);
        Date startDate = makeDate(2026, 6, 15);
        Date endDate = makeDate(2026, 7, 30);
        Date futureExpiry = offsetDays(now, 3);
        Date pastExpiry = offsetDays(now, -1);

        Student student = makeStudentWithAge(20, now);
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("TUE", "09:00", "12:00", "IT 201"));

        Application offerA = makeOfferedApplication(
                "app_offer_a", "job_a", "Morning Cafe",
                Arrays.asList("MON", "WED"), "08:00", "12:00", startDate, endDate, futureExpiry);
        Application offerB = makeOfferedApplication(
                "app_offer_b", "job_b", "Overlap Tutor",
                Arrays.asList("WED", "FRI"), "10:00", "14:00", startDate, endDate, futureExpiry);

        // Case 1: Two overlapping open offers block each other until one is declined
        ScheduleConflictChecker.Result twoOffersBlocked = ScheduleConflictChecker.checkOfferAcceptance(
                student, offerA, Arrays.asList(offerA, offerB), now);
        OfferHiringPolicy.AcceptanceGateOutcome gateBlocked = OfferHiringPolicy.evaluateAcceptanceGate(
                twoOffersBlocked, MinorSafeguardChecker.checkOfferTerms(student, null, offerA.offer, now));
        assertTrue(gateBlocked.blocked);
        assertTrue(gateBlocked.showDeclineOtherOffer);
        assertEquals(Collections.singletonList("app_offer_b"), gateBlocked.conflictingOpenOfferIds);

        offerB.status = AppConstants.STATUS_OFFER_DECLINED;
        ScheduleConflictChecker.Result afterDecline = ScheduleConflictChecker.checkOfferAcceptance(
                student, offerA, Arrays.asList(offerA, offerB), now);
        assertFalse(afterDecline.isAcceptanceBlocked());

        // Case 2: Committed job overlap blocks
        Application committedJob = makeOfferedApplication(
                "app_committed", "job_c", "Committed Shift",
                Collections.singletonList("MON"), "10:00", "14:00", startDate, endDate, futureExpiry);
        committedJob.status = AppConstants.STATUS_HIRED;
        ScheduleConflictChecker.Result committedBlocked = ScheduleConflictChecker.checkOfferAcceptance(
                student, offerA, Arrays.asList(offerA, committedJob), now);
        assertTrue(committedBlocked.isAcceptanceBlocked());

        // Case 3: Class-hours overlap blocks and exposes Edit my schedule
        Application classOverlapOffer = makeOfferedApplication(
                "app_class", "job_d", "Tuesday Morning",
                Collections.singletonList("TUE"), "10:00", "14:00", startDate, endDate, futureExpiry);
        ScheduleConflictChecker.Result classBlocked = ScheduleConflictChecker.checkOfferAcceptance(
                student, classOverlapOffer, Collections.singletonList(classOverlapOffer), now);
        OfferHiringPolicy.AcceptanceGateOutcome classGate = OfferHiringPolicy.evaluateAcceptanceGate(
                classBlocked, MinorSafeguardChecker.checkOfferTerms(student, null, classOverlapOffer.offer, now));
        assertTrue(classGate.blocked);
        assertTrue(classGate.showEditSchedule);

        // Case 4: Non-overlapping offer succeeds & expired offer never blocks acceptance or slot cap
        Application expiredOffer = makeOfferedApplication(
                "app_expired", "job_a", "Expired Same Window",
                Arrays.asList("MON", "WED"), "08:00", "12:00", startDate, endDate, pastExpiry);
        Application nonOverlappingOffer = makeOfferedApplication(
                "app_weekend", "job_e", "Weekend Cashier",
                Arrays.asList("SAT", "SUN"), "09:00", "15:00", startDate, endDate, futureExpiry);
        ScheduleConflictChecker.Result cleanResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, nonOverlappingOffer, Arrays.asList(nonOverlappingOffer, expiredOffer), now);
        assertFalse(cleanResult.isAcceptanceBlocked());

        Job singleSlotJob = makeActiveDayJob(startDate, endDate);
        singleSlotJob.jobId = "job_a";
        singleSlotJob.slotsNeeded = 1;
        OfferHiringPolicy.SlotCapResult slotCap = OfferHiringPolicy.evaluateOfferSlotCap(
                singleSlotJob, Collections.singletonList(expiredOffer), null, now);
        assertTrue(slotCap.allowed);
        assertEquals(0, slotCap.occupiedCount);
        assertEquals(1, slotCap.expiredOffersToClose.size());
    }

    @Test
    public void reapplyGating_matchesAllowedAndBlockedMatrix() {
        Date now = makeDate(2026, 6, 1);
        Job activeJob = makeActiveDayJob(offsetDays(now, 10), offsetDays(now, 40));

        List<String> allowedExits = Arrays.asList(
                AppConstants.STATUS_REJECTED,
                AppConstants.STATUS_WITHDRAWN,
                AppConstants.STATUS_OFFER_DECLINED,
                AppConstants.STATUS_OFFER_EXPIRED,
                AppConstants.STATUS_OFFER_RESCINDED,
                AppConstants.STATUS_JOB_CLOSED
        );
        for (String exitStatus : allowedExits) {
            Application prior = new Application();
            prior.status = exitStatus;
            assertTrue("Should allow reapply after " + exitStatus,
                    ApplicationService.evaluateReapplyEligibility(
                            Collections.singletonList(prior), activeJob, now).allowed);
        }

        List<String> blockedStatuses = Arrays.asList(
                AppConstants.STATUS_HIRE_CANCELLED,
                AppConstants.STATUS_ENDED,
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.STATUS_OFFER_ACCEPTED,
                AppConstants.STATUS_HIRED,
                AppConstants.STATUS_ACTIVE
        );
        for (String blockedStatus : blockedStatuses) {
            Application prior = new Application();
            prior.status = blockedStatus;
            assertFalse("Should block reapply after " + blockedStatus,
                    ApplicationService.evaluateReapplyEligibility(
                            Collections.singletonList(prior), activeJob, now).allowed);
        }
    }

    @Test
    public void seedSampleJobs_passComplianceAndRespectAgeSafeguards() {
        Date now = makeDate(2026, 6, 1);
        List<Job> sampleJobs = Stage0SeedHelper.buildSampleJobs(
                Stage0SeedHelper.SEED_EMPLOYER_UID, "Daet Bean & Brew Cafe", now);
        assertEquals(6, sampleJobs.size());

        Student student14 = makeStudentWithAge(14, offsetDays(now, 30));
        Student student16 = makeStudentWithAge(16, offsetDays(now, 30));
        Student student20 = makeStudentWithAge(20, offsetDays(now, 30));

        for (Job job : sampleJobs) {
            assertEquals(AppConstants.JOB_STATE_ACTIVE, job.jobState);
            assertEquals(AppConstants.JOB_ACTIVE, job.status);
            assertNotNull(job.region);
            assertNotNull(job.workDays);
            assertFalse(job.workDays.isEmpty());
            assertFalse("Seeded job should have no compliance blockers: " + job.title,
                    AdminJobComplianceHelper.evaluateJobCompliance(job).hasBlockingViolations());
            assertFalse("14yo must be blocked from " + job.title,
                    MinorSafeguardChecker.checkApplyEligibility(student14, job, now).allowed);
            assertTrue("20yo must be allowed on " + job.title,
                    MinorSafeguardChecker.checkApplyEligibility(student20, job, now).allowed);

            if ("seed_job_night_store".equals(job.jobId) || "seed_job_warehouse".equals(job.jobId)) {
                assertFalse("16yo must be blocked from " + job.title,
                        MinorSafeguardChecker.checkApplyEligibility(student16, job, now).allowed);
            } else {
                assertTrue("16yo must be allowed on " + job.title,
                        MinorSafeguardChecker.checkApplyEligibility(student16, job, now).allowed);
            }
        }
    }

    @Test
    public void chatSafetyAndProfileNavigationHooks_areWired() throws NoSuchMethodException {
        assertTrue(ChatSafetyHelper.containsFeeWarningKeyword("Please send GCash deposit first."));
        assertFalse(ChatSafetyHelper.containsFeeWarningKeyword("See you at 9:00 AM tomorrow."));

        Method studentOnNewIntent = StudentMainActivity.class.getDeclaredMethod("onNewIntent", Intent.class);
        assertNotNull(studentOnNewIntent);
        Method employerOnNewIntent = EmployerMainActivity.class.getDeclaredMethod("onNewIntent", Intent.class);
        assertNotNull(employerOnNewIntent);
    }

    private static String readProjectFile(String relativePath) throws IOException {
        File directFile = new File(relativePath);
        File targetFile = directFile.exists() ? directFile : new File("..", relativePath);
        assertTrue("Missing project file: " + relativePath, targetFile.exists());
        byte[] bytes = Files.readAllBytes(targetFile.toPath());
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
