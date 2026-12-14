package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.ui.employer.actions.CancelHireActionHandler;
import com.example.studentcareerhub.ui.employer.actions.ConfirmHireActionHandler;
import com.example.studentcareerhub.ui.employer.actions.EndEmploymentActionHandler;
import com.example.studentcareerhub.ui.employer.actions.MarkStartedActionHandler;
import com.example.studentcareerhub.ui.employer.actions.ReopenSlotActionHandler;
import com.example.studentcareerhub.ui.employer.actions.RescindOfferActionHandler;
import com.example.studentcareerhub.ui.employer.actions.SendOfferActionHandler;
import com.example.studentcareerhub.ui.student.actions.BackOutBeforeStartActionHandler;
import com.example.studentcareerhub.ui.student.actions.ResignActionHandler;
import com.example.studentcareerhub.ui.student.actions.ViewOfferActionHandler;
import com.example.studentcareerhub.ui.student.actions.ViewOfferRecordActionHandler;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Unit tests for Stage 2 Track G (Offer & Hiring): offer validation & expiry, slot cap enforcement,
 * minor safeguards on offer terms, acceptance conflict/way-out gate, confirmation record,
 * post-hire lifecycle rules, and all 11 Track G action handlers.
 */
public class TrackGOfferHiringTest {

    private static Date dateOffsetDays(Date base, int days) {
        return new Date(base.getTime() + days * 24L * 60L * 60L * 1000L);
    }

    private static Date birthDateForAge(int age, Date referenceDate) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(referenceDate);
        cal.add(Calendar.YEAR, -age);
        cal.add(Calendar.DAY_OF_MONTH, -1);
        return cal.getTime();
    }

    private static Application.Offer buildValidOffer(Date now, List<String> workDays, String startTime, String endTime) {
        Application.Offer offer = new Application.Offer();
        offer.position = "Part-Time Barista";
        offer.payType = AppConstants.PAY_TYPE_HOURLY;
        offer.payRate = 85.0;
        offer.workDays = workDays;
        offer.startTime = startTime;
        offer.endTime = endTime;
        offer.hoursPerWeek = OfferHiringPolicy.computeWeeklyHours(workDays, startTime, endTime);
        offer.responsibilities = "Prepare beverages and assist customers.";
        offer.workplaceAddress = "Daet Centro, Camarines Norte";
        offer.startDate = dateOffsetDays(now, 7);
        offer.expiresAt = OfferHiringPolicy.computeExpiryDate(now, AppConstants.OFFER_DEFAULT_EXPIRY_DAYS);
        offer.offeredAt = now;
        return offer;
    }

    private static Application buildApp(String id, String jobId, String status, Application.Offer offer) {
        Application app = new Application();
        app.applicationId = id;
        app.jobId = jobId;
        app.jobTitle = "Barista";
        app.employerName = "Bean Hub";
        app.studentId = "student-1";
        app.employerId = "employer-1";
        app.status = status;
        app.offer = offer;
        if (offer != null) {
            app.workDays = offer.workDays;
            app.startTime = offer.startTime;
            app.endTime = offer.endTime;
            app.startDate = offer.startDate;
            app.hoursPerWeek = offer.hoursPerWeek;
        }
        return app;
    }

    @Test
    public void offerDraftValidation_enforcesRequiredFieldsAndExpiryBounds() {
        Date now = new Date();
        Application.Offer valid = buildValidOffer(now, Arrays.asList("MON", "WED", "FRI"), "13:00", "17:00");

        assertTrue(OfferHiringPolicy.validateOfferDraft(valid, AppConstants.OFFER_DEFAULT_EXPIRY_DAYS).valid);
        assertTrue(OfferHiringPolicy.validateOfferDraft(valid, 1).valid);
        assertTrue(OfferHiringPolicy.validateOfferDraft(valid, AppConstants.OFFER_MAX_EXPIRY_DAYS).valid);

        assertFalse(OfferHiringPolicy.validateOfferDraft(valid, 0).valid);
        assertFalse(OfferHiringPolicy.validateOfferDraft(valid, AppConstants.OFFER_MAX_EXPIRY_DAYS + 1).valid);

        valid.workplaceAddress = "   ";
        assertFalse(OfferHiringPolicy.validateOfferDraft(valid, 3).valid);
    }

    @Test
    public void slotCap_countsOpenAcceptedHiredActiveAndIgnoresExpired() {
        Date now = new Date();
        Job job = new Job();
        job.jobId = "job-1";
        job.slotsNeeded = 2;

        Application.Offer openOffer = buildValidOffer(now, Arrays.asList("MON", "WED"), "14:00", "18:00");
        Application.Offer expiredOffer = buildValidOffer(now, Arrays.asList("MON", "WED"), "14:00", "18:00");
        expiredOffer.expiresAt = dateOffsetDays(now, -1);

        Application openApp = buildApp("app-open", "job-1", AppConstants.STATUS_OFFERED, openOffer);
        Application expiredApp = buildApp("app-expired", "job-1", AppConstants.STATUS_OFFERED, expiredOffer);
        Application acceptedApp = buildApp("app-acc", "job-1", AppConstants.STATUS_OFFER_ACCEPTED, openOffer);
        Application shortlistedApp = buildApp("app-short", "job-1", AppConstants.STATUS_SHORTLISTED, null);

        OfferHiringPolicy.SlotCapResult blocked = OfferHiringPolicy.evaluateOfferSlotCap(
                job, Arrays.asList(openApp, expiredApp, acceptedApp, shortlistedApp), null, now);
        assertFalse(blocked.allowed);
        assertEquals(2, blocked.occupiedCount);
        assertEquals(1, blocked.expiredOffersToClose.size());
        assertEquals("app-expired", blocked.expiredOffersToClose.get(0).applicationId);
        assertNotNull(blocked.blockMessage);

        // Revising openApp itself must not double-count openApp
        OfferHiringPolicy.SlotCapResult revisionAllowed = OfferHiringPolicy.evaluateOfferSlotCap(
                job, Arrays.asList(openApp, expiredApp, acceptedApp), "app-open", now);
        assertTrue(revisionAllowed.allowed);
        assertEquals(1, revisionAllowed.occupiedCount);
    }

    @Test
    public void minorSafeguardOnOfferTerms_blocksNightHoursForUnder18WithEmployerSafeText() {
        Date now = new Date();
        Student minorStudent = new Student();
        minorStudent.birthDate = birthDateForAge(16, now);

        Job job = new Job();
        job.jobId = "job-1";
        job.minimumAge = 15;
        job.isHazardous = false;

        Application.Offer nightOffer = buildValidOffer(now, Arrays.asList("FRI", "SAT"), "18:00", "23:00");
        MinorSafeguardChecker.SafeguardResult result =
                MinorSafeguardChecker.checkOfferTerms(minorStudent, job, nightOffer, now);

        assertFalse(result.allowed);
        assertTrue(result.isMinorOnEffectiveDate);
        String employerText = result.employerSafeSummary();
        assertFalse(employerText.contains("16"));
        assertTrue(employerText.contains("RA 9231"));
    }

    @Test
    public void acceptanceGate_showsOnlyApplicableWaysOutAndAllowsNonOverlappingOffers() {
        Date now = new Date();
        Student student = new Student();
        student.birthDate = birthDateForAge(20, now);
        student.classSchedule = Collections.singletonList(
                new Student.ScheduleBlock("MON", "13:00", "15:00", "CS 101"));

        Job job = new Job();
        job.jobId = "job-target";
        job.minimumAge = 15;

        // 1. Class overlap + overlapping open offer -> shows Edit my schedule & Decline the other offer
        Application.Offer targetOffer = buildValidOffer(now, Arrays.asList("MON", "WED"), "14:00", "18:00");
        Application targetApp = buildApp("app-target", "job-target", AppConstants.STATUS_OFFERED, targetOffer);

        Application.Offer otherOpenOffer = buildValidOffer(now, Collections.singletonList("WED"), "15:00", "19:00");
        Application otherOpenApp = buildApp("app-other-open", "job-other", AppConstants.STATUS_OFFERED, otherOpenOffer);

        Application.Offer nonOverlappingOffer = buildValidOffer(now, Collections.singletonList("SAT"), "09:00", "13:00");
        Application nonOverlappingApp = buildApp("app-sat", "job-sat", AppConstants.STATUS_OFFERED, nonOverlappingOffer);

        ScheduleConflictChecker.Result conflictResult = ScheduleConflictChecker.checkOfferAcceptance(
                student, targetApp, Arrays.asList(targetApp, otherOpenApp, nonOverlappingApp), now);
        MinorSafeguardChecker.SafeguardResult safeguardResult =
                MinorSafeguardChecker.checkOfferTerms(student, job, targetOffer, now);
        OfferHiringPolicy.AcceptanceGateOutcome gate =
                OfferHiringPolicy.evaluateAcceptanceGate(conflictResult, safeguardResult);

        assertTrue(gate.blocked);
        assertTrue(gate.showEditSchedule);
        assertTrue(gate.showDeclineOtherOffer);
        assertEquals(Collections.singletonList("app-other-open"), gate.conflictingOpenOfferIds);
        assertTrue(gate.showDeclineThisOffer);
        assertTrue(gate.showReportProblem);

        // 2. Non-overlapping offer + pending overlap -> allowed, zero decline-other prompts
        Application.Offer pendingOffer = buildValidOffer(now, Collections.singletonList("SAT"), "10:00", "12:00");
        Application pendingApp = buildApp("app-pending", "job-pending", AppConstants.STATUS_SHORTLISTED, pendingOffer);

        ScheduleConflictChecker.Result satConflicts = ScheduleConflictChecker.checkOfferAcceptance(
                student, nonOverlappingApp, Arrays.asList(nonOverlappingApp, otherOpenApp, pendingApp), now);
        MinorSafeguardChecker.SafeguardResult satSafeguard =
                MinorSafeguardChecker.checkOfferTerms(student, job, nonOverlappingOffer, now);
        OfferHiringPolicy.AcceptanceGateOutcome satGate =
                OfferHiringPolicy.evaluateAcceptanceGate(satConflicts, satSafeguard);

        assertFalse(satGate.blocked);
        assertFalse(satGate.showDeclineOtherOffer);
        assertFalse(satGate.softNotices.isEmpty());
    }

    @Test
    public void confirmedOfferRecord_andPostHireLifecycleRules_workAsSpecified() {
        Date now = new Date();
        Application.Offer offer = buildValidOffer(now, Arrays.asList("TUE", "THU"), "09:00", "13:00");
        offer.studentAcceptedAt = dateOffsetDays(now, 1);
        offer.changeRequestNote = "Please confirm parking.";

        Application app = buildApp("app-1", "job-1", AppConstants.STATUS_OFFER_ACCEPTED, offer);
        Date confirmedAt = dateOffsetDays(now, 2);

        Application.Offer confirmed = OfferHiringPolicy.buildConfirmedOfferRecord(app, confirmedAt);
        assertEquals("Part-Time Barista", confirmed.position);
        assertEquals(offer.studentAcceptedAt, confirmed.studentAcceptedAt);
        assertEquals(confirmedAt, confirmed.employerConfirmedAt);
        assertNull(confirmed.changeRequestNote);

        // Pre-start back-out & auto-start
        app.status = AppConstants.STATUS_HIRED;
        app.startDate = dateOffsetDays(now, 3);
        assertTrue(OfferHiringPolicy.canBackOutBeforeStart(app, now));
        assertFalse(OfferHiringPolicy.shouldAutoStartHire(app, now));

        app.startDate = dateOffsetDays(now, -1);
        assertFalse(OfferHiringPolicy.canBackOutBeforeStart(app, now));
        assertTrue(OfferHiringPolicy.shouldAutoStartHire(app, now));

        // Auto-complete on endDate & reopen-slot rules
        app.status = AppConstants.STATUS_ACTIVE;
        Job job = new Job();
        job.endDate = dateOffsetDays(now, -2);
        assertTrue(OfferHiringPolicy.shouldAutoCompleteContract(app, job, now));

        app.status = AppConstants.STATUS_ENDED;
        app.endReason = AppConstants.END_REASON_CONTRACT_COMPLETED;
        assertFalse(OfferHiringPolicy.canReopenSlotForEndedApplication(app));

        app.endReason = AppConstants.END_REASON_RESIGNED + " (effective May 1, 2026)";
        assertTrue(OfferHiringPolicy.canReopenSlotForEndedApplication(app));

        app.endReason = AppConstants.END_REASON_TERMINATED + ": Attendance";
        assertTrue(OfferHiringPolicy.canReopenSlotForEndedApplication(app));
    }

    @Test
    public void allElevenTrackGHandlers_exposeExpectedLabelsAndAvailability() {
        Date now = new Date();
        Application.Offer validOffer = buildValidOffer(now, Arrays.asList("MON", "WED"), "13:00", "17:00");
        Application.Offer expiredOffer = buildValidOffer(now, Arrays.asList("MON", "WED"), "13:00", "17:00");
        expiredOffer.expiresAt = dateOffsetDays(now, -1);

        SendOfferActionHandler sendOffer = new SendOfferActionHandler();
        RescindOfferActionHandler rescindOffer = new RescindOfferActionHandler();
        ConfirmHireActionHandler confirmHire = new ConfirmHireActionHandler();
        MarkStartedActionHandler markStarted = new MarkStartedActionHandler();
        CancelHireActionHandler cancelHire = new CancelHireActionHandler();
        EndEmploymentActionHandler endEmployment = new EndEmploymentActionHandler();
        ReopenSlotActionHandler reopenSlot = new ReopenSlotActionHandler();

        ViewOfferActionHandler viewOffer = new ViewOfferActionHandler();
        ViewOfferRecordActionHandler viewOfferRecord = new ViewOfferRecordActionHandler();
        BackOutBeforeStartActionHandler backOut = new BackOutBeforeStartActionHandler();
        ResignActionHandler resign = new ResignActionHandler();

        assertEquals("Send / View offer", sendOffer.label());
        assertEquals("Rescind offer", rescindOffer.label());
        assertEquals("Confirm hire", confirmHire.label());
        assertEquals("Mark started", markStarted.label());
        assertEquals("Cancel hire", cancelHire.label());
        assertEquals("End employment", endEmployment.label());
        assertEquals("Reopen slot", reopenSlot.label());
        assertEquals("View offer", viewOffer.label());
        assertEquals("View offer record", viewOfferRecord.label());
        assertEquals("Back out before start", backOut.label());
        assertEquals("Resign", resign.label());

        Application interviewDone = buildApp("a1", "j1", AppConstants.STATUS_INTERVIEW_DONE, null);
        assertTrue(sendOffer.isAvailable(interviewDone, AppConstants.ROLE_EMPLOYER));
        assertFalse(sendOffer.isAvailable(interviewDone, AppConstants.ROLE_STUDENT));

        Application openOffer = buildApp("a2", "j1", AppConstants.STATUS_OFFERED, validOffer);
        assertTrue(sendOffer.isAvailable(openOffer, AppConstants.ROLE_EMPLOYER));
        assertTrue(rescindOffer.isAvailable(openOffer, AppConstants.ROLE_EMPLOYER));
        assertTrue(viewOffer.isAvailable(openOffer, AppConstants.ROLE_STUDENT));

        Application expiredApp = buildApp("a3", "j1", AppConstants.STATUS_OFFERED, expiredOffer);
        assertFalse(rescindOffer.isAvailable(expiredApp, AppConstants.ROLE_EMPLOYER));
        assertFalse(viewOffer.isAvailable(expiredApp, AppConstants.ROLE_STUDENT));

        Application accepted = buildApp("a4", "j1", AppConstants.STATUS_OFFER_ACCEPTED, validOffer);
        assertTrue(confirmHire.isAvailable(accepted, AppConstants.ROLE_EMPLOYER));
        assertTrue(rescindOffer.isAvailable(accepted, AppConstants.ROLE_EMPLOYER));
        assertTrue(viewOffer.isAvailable(accepted, AppConstants.ROLE_STUDENT));

        Application hired = buildApp("a5", "j1", AppConstants.STATUS_HIRED, validOffer);
        hired.confirmedOfferRecord = validOffer;
        assertTrue(markStarted.isAvailable(hired, AppConstants.ROLE_EMPLOYER));
        assertTrue(cancelHire.isAvailable(hired, AppConstants.ROLE_EMPLOYER));
        assertTrue(backOut.isAvailable(hired, AppConstants.ROLE_STUDENT));
        assertTrue(viewOfferRecord.isAvailable(hired, AppConstants.ROLE_STUDENT));
        assertTrue(sendOffer.isAvailable(hired, AppConstants.ROLE_EMPLOYER));

        Application active = buildApp("a6", "j1", AppConstants.STATUS_ACTIVE, validOffer);
        active.confirmedOfferRecord = validOffer;
        assertTrue(endEmployment.isAvailable(active, AppConstants.ROLE_EMPLOYER));
        assertTrue(resign.isAvailable(active, AppConstants.ROLE_STUDENT));
        assertFalse(backOut.isAvailable(active, AppConstants.ROLE_STUDENT));

        Application endedResigned = buildApp("a7", "j1", AppConstants.STATUS_ENDED, validOffer);
        endedResigned.endReason = AppConstants.END_REASON_RESIGNED;
        assertTrue(reopenSlot.isAvailable(endedResigned, AppConstants.ROLE_EMPLOYER));
        assertFalse(reopenSlot.isAvailable(endedResigned, AppConstants.ROLE_STUDENT));

        Application endedCompleted = buildApp("a8", "j1", AppConstants.STATUS_ENDED, validOffer);
        endedCompleted.endReason = AppConstants.END_REASON_CONTRACT_COMPLETED;
        assertFalse(reopenSlot.isAvailable(endedCompleted, AppConstants.ROLE_EMPLOYER));
    }
}
