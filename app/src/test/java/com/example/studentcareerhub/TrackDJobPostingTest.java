package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.ui.employer.JobPostingRules;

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

public class TrackDJobPostingTest {

    private static Date dateOf(int year, int monthOneBased, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, monthOneBased - 1, day, 0, 0, 0);
        return calendar.getTime();
    }

    private static JobPostingRules.JobFormInput validPaidInput() {
        JobPostingRules.JobFormInput input = new JobPostingRules.JobFormInput();
        input.title = "Barista Assistant";
        input.category = "Food & Beverage";
        input.jobType = AppConstants.JOB_TYPE_PART_TIME;
        input.payType = AppConstants.PAY_TYPE_DAILY;
        input.payAmount = 420.0;
        input.region = "Region V (Bicol)";
        input.description = "Prepare coffee orders and assist customers.";
        input.responsibilities = "Operate espresso machine and keep counter clean.";
        input.qualifications = "Friendly, punctual, willing to learn.";
        input.workDays = Arrays.asList("MON", "WED", "FRI");
        input.startTime = "08:00";
        input.endTime = "12:00";
        input.hoursPerWeek = 12.0;
        input.location = "Daet, Camarines Norte";
        input.slotsNeeded = 2;
        input.minimumAge = 15;
        return input;
    }

    @Test
    public void validateForReview_blocksMissingRequiredFields() {
        JobPostingRules.JobFormInput emptyInput = new JobPostingRules.JobFormInput();
        emptyInput.payAmount = null;
        emptyInput.hoursPerWeek = null;
        emptyInput.slotsNeeded = null;
        emptyInput.minimumAge = null;

        JobPostingRules.ValidationOutcome outcome = JobPostingRules.validateForReview(emptyInput, 1);

        assertFalse(outcome.valid);
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_TITLE));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_CATEGORY));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_PAY_AMOUNT));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_DESCRIPTION));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_RESPONSIBILITIES));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_QUALIFICATIONS));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_WORK_DAYS));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_START_TIME));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_END_TIME));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_HOURS_PER_WEEK));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_LOCATION));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_SLOTS_NEEDED));
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_MINIMUM_AGE));
    }

    @Test
    public void validateForReview_ojtBranchSkipsPayValidationAndMinWageWarning() {
        JobPostingRules.JobFormInput ojtInput = validPaidInput();
        ojtInput.jobType = AppConstants.JOB_TYPE_OJT;
        ojtInput.payType = null;
        ojtInput.payAmount = null;
        ojtInput.schoolEndorsementRequired = true;

        JobPostingRules.ValidationOutcome outcome = JobPostingRules.validateForReview(ojtInput, 1);

        assertTrue(outcome.valid);
        assertFalse(outcome.wageCheckResult.belowMinimum);
    }

    @Test
    public void validateForReview_blocksMinimumAgeBelow15() {
        JobPostingRules.JobFormInput input = validPaidInput();
        input.minimumAge = 14;

        JobPostingRules.ValidationOutcome outcome = JobPostingRules.validateForReview(input, 1);

        assertFalse(outcome.valid);
        assertTrue(outcome.fieldErrors.containsKey(JobPostingRules.FIELD_MINIMUM_AGE));
    }

    @Test
    public void adultLock_forces18ForNightShiftDailyLimitWeeklyLimitAndHazardous() {
        JobPostingRules.AgeLockResult safeDayShift = JobPostingRules.evaluateAdultLock(
                false, Arrays.asList("MON", "WED", "FRI"), "08:00", "16:00", 24.0);
        assertFalse(safeDayShift.lockedToAdult);
        assertEquals(15, safeDayShift.enforcedMinimumAge);

        JobPostingRules.AgeLockResult nightShift = JobPostingRules.evaluateAdultLock(
                false, Arrays.asList("MON", "TUE"), "18:00", "23:00", 10.0);
        assertTrue(nightShift.lockedToAdult);
        assertEquals(18, nightShift.enforcedMinimumAge);

        JobPostingRules.AgeLockResult earlyMorningShift = JobPostingRules.evaluateAdultLock(
                false, Arrays.asList("MON", "TUE"), "05:00", "09:00", 8.0);
        assertTrue(earlyMorningShift.lockedToAdult);
        assertEquals(18, earlyMorningShift.enforcedMinimumAge);

        JobPostingRules.AgeLockResult over8HoursDaily = JobPostingRules.evaluateAdultLock(
                false, Arrays.asList("SAT"), "07:00", "17:00", 10.0);
        assertTrue(over8HoursDaily.lockedToAdult);
        assertEquals(18, over8HoursDaily.enforcedMinimumAge);

        JobPostingRules.AgeLockResult over40HoursWeekly = JobPostingRules.evaluateAdultLock(
                false, Arrays.asList("MON", "TUE", "WED", "THU", "FRI", "SAT"), "08:00", "16:00", 48.0);
        assertTrue(over40HoursWeekly.lockedToAdult);
        assertEquals(18, over40HoursWeekly.enforcedMinimumAge);

        JobPostingRules.AgeLockResult hazardous = JobPostingRules.evaluateAdultLock(
                true, Arrays.asList("MON", "WED"), "09:00", "12:00", 6.0);
        assertTrue(hazardous.lockedToAdult);
        assertEquals(18, hazardous.enforcedMinimumAge);
    }

    @Test
    public void minimumWageCheck_warnsWithoutBlockingWhenBelowRegionalMin() {
        // Region V (Bicol) minimum daily wage is 395.0
        JobPostingRules.JobFormInput belowDailyInput = validPaidInput();
        belowDailyInput.payType = AppConstants.PAY_TYPE_DAILY;
        belowDailyInput.payAmount = 300.0;

        JobPostingRules.ValidationOutcome dailyOutcome =
                JobPostingRules.validateForReview(belowDailyInput, 1);
        assertTrue(dailyOutcome.valid);
        assertTrue(dailyOutcome.wageCheckResult.belowMinimum);

        // Hourly: 40/hr * 4 hrs/day = 160/day (< 395)
        JobPostingRules.WageCheckResult hourlyBelow = JobPostingRules.checkMinimumWage(
                AppConstants.JOB_TYPE_PART_TIME,
                AppConstants.PAY_TYPE_HOURLY,
                40.0,
                "Region V (Bicol)",
                Arrays.asList("MON", "WED", "FRI"),
                "08:00",
                "12:00",
                12.0);
        assertTrue(hourlyBelow.belowMinimum);
        assertEquals(160.0, hourlyBelow.estimatedDailyRate, 0.01);

        // Monthly: 12000 / (5 * 52/12 = 21.67) ~= 553.85/day (>= 395)
        JobPostingRules.WageCheckResult monthlyOk = JobPostingRules.checkMinimumWage(
                AppConstants.JOB_TYPE_PART_TIME,
                AppConstants.PAY_TYPE_MONTHLY,
                12000.0,
                "Region V (Bicol)",
                Arrays.asList("MON", "TUE", "WED", "THU", "FRI"),
                "08:00",
                "16:00",
                40.0);
        assertFalse(monthlyOk.belowMinimum);
    }

    @Test
    public void spesDuration_blocksOutside20To78WorkingDaysAndAllowsInsideRange() {
        List<String> weekdays = Arrays.asList("MON", "TUE", "WED", "THU", "FRI");

        // 2 weeks = 10 working days -> blocked
        JobPostingRules.JobFormInput tooShort = validPaidInput();
        tooShort.jobType = AppConstants.JOB_TYPE_SPES;
        tooShort.startDate = dateOf(2026, 6, 1);
        tooShort.endDate = dateOf(2026, 6, 12);
        tooShort.workDays = weekdays;
        tooShort.maximumAge = AppConstants.SPES_MAXIMUM_AGE;

        JobPostingRules.ValidationOutcome shortOutcome = JobPostingRules.validateForReview(tooShort, 1);
        assertFalse(shortOutcome.valid);
        assertTrue(shortOutcome.fieldErrors.containsKey(JobPostingRules.FIELD_END_DATE));

        // 4 weeks = 20 working days -> allowed
        JobPostingRules.JobFormInput validSpes = validPaidInput();
        validSpes.jobType = AppConstants.JOB_TYPE_SPES;
        validSpes.startDate = dateOf(2026, 6, 1);
        validSpes.endDate = dateOf(2026, 6, 26);
        validSpes.workDays = weekdays;
        validSpes.maximumAge = AppConstants.SPES_MAXIMUM_AGE;

        JobPostingRules.ValidationOutcome validOutcome = JobPostingRules.validateForReview(validSpes, 1);
        assertTrue(validOutcome.valid);

        // 17 weeks = 85 working days -> blocked
        JobPostingRules.JobFormInput tooLong = validPaidInput();
        tooLong.jobType = AppConstants.JOB_TYPE_SPES;
        tooLong.startDate = dateOf(2026, 6, 1);
        tooLong.endDate = dateOf(2026, 9, 25);
        tooLong.workDays = weekdays;
        tooLong.maximumAge = AppConstants.SPES_MAXIMUM_AGE;

        JobPostingRules.ValidationOutcome longOutcome = JobPostingRules.validateForReview(tooLong, 1);
        assertFalse(longOutcome.valid);
        assertTrue(longOutcome.fieldErrors.containsKey(JobPostingRules.FIELD_END_DATE));
    }

    @Test
    public void liveEditSlotsFloor_countsCommittedHiresAndBlocksLoweringBelowFloor() {
        Application pendingApp = new Application();
        pendingApp.status = AppConstants.STATUS_PENDING;
        Application offeredApp = new Application();
        offeredApp.status = AppConstants.STATUS_OFFERED;
        Application acceptedApp = new Application();
        acceptedApp.status = AppConstants.STATUS_OFFER_ACCEPTED;
        Application hiredApp = new Application();
        hiredApp.status = AppConstants.STATUS_HIRED;
        Application activeApp = new Application();
        activeApp.status = AppConstants.STATUS_ACTIVE;
        Application endedApp = new Application();
        endedApp.status = AppConstants.STATUS_ENDED;

        int committedHires = JobPostingRules.countCommittedHires(
                Arrays.asList(pendingApp, offeredApp, acceptedApp, hiredApp, activeApp, endedApp));
        assertEquals(3, committedHires);

        JobPostingRules.JobFormInput inputWithTwoSlots = validPaidInput();
        inputWithTwoSlots.slotsNeeded = 2;

        JobPostingRules.ValidationOutcome blockedOutcome =
                JobPostingRules.validateForReview(inputWithTwoSlots, committedHires);
        assertFalse(blockedOutcome.valid);
        assertTrue(blockedOutcome.fieldErrors.containsKey(JobPostingRules.FIELD_SLOTS_NEEDED));

        inputWithTwoSlots.slotsNeeded = 3;
        JobPostingRules.ValidationOutcome allowedOutcome =
                JobPostingRules.validateForReview(inputWithTwoSlots, committedHires);
        assertTrue(allowedOutcome.valid);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void buildPendingEditMap_preservesExactJobKeysAndScreeningQuestions() {
        JobPostingRules.JobFormInput input = validPaidInput();
        Job.ScreeningQuestion question = new Job.ScreeningQuestion();
        question.questionId = "q1";
        question.questionText = "Can you lift 10kg?";
        question.required = true;
        question.knockoutExpectedAnswer = "Yes";
        input.screeningQuestions = Collections.singletonList(question);

        Map<String, Object> pendingEdit = JobPostingRules.buildPendingEditMap(input, true);

        assertEquals("Barista Assistant", pendingEdit.get("title"));
        assertEquals(AppConstants.JOB_TYPE_PART_TIME, pendingEdit.get("jobType"));
        assertEquals(AppConstants.PAY_TYPE_DAILY, pendingEdit.get("payType"));
        assertEquals(420.0, (Double) pendingEdit.get("payAmount"), 0.01);
        assertEquals(true, pendingEdit.get("belowMinimumWageWarning"));
        assertEquals(false, pendingEdit.get("isHazardous"));
        assertEquals(15, pendingEdit.get("minimumAge"));
        assertNull(pendingEdit.get("maximumAge"));

        List<Map<String, Object>> questions =
                (List<Map<String, Object>>) pendingEdit.get("screeningQuestions");
        assertNotNull(questions);
        assertEquals(1, questions.size());
        assertEquals("q1", questions.get(0).get("questionId"));
        assertEquals("Can you lift 10kg?", questions.get(0).get("questionText"));
        assertEquals(true, questions.get(0).get("required"));
        assertEquals("Yes", questions.get(0).get("knockoutExpectedAnswer"));
    }

    @Test
    public void buildStructuredAddress_formatsNonEmptyPartsCleanly() {
        assertEquals(
                "Brgy. Magang, Daet, Camarines Norte",
                JobPostingRules.buildStructuredAddress("", "Brgy. Magang", "Daet", "Camarines Norte"));
        assertEquals(
                "123 Vinzons Ave, Brgy. I, Daet, Camarines Norte",
                JobPostingRules.buildStructuredAddress("123 Vinzons Ave", "Brgy. I", "Daet", "Camarines Norte"));
    }
}
