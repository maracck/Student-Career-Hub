package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.AuditLogEntry;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.ui.admin.AdminAuditLogHelper;
import com.example.studentcareerhub.ui.admin.AdminJobComplianceHelper;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TrackE2AdminPortalTest {

    @Test
    public void ageAndShiftCalculations_handleDaytimeAndOvernight() {
        Calendar birth = Calendar.getInstance();
        birth.set(2009, Calendar.JUNE, 15, 0, 0, 0);
        Calendar refBefore = Calendar.getInstance();
        refBefore.set(2026, Calendar.JUNE, 14, 0, 0, 0);
        Calendar refOn = Calendar.getInstance();
        refOn.set(2026, Calendar.JUNE, 15, 0, 0, 0);

        assertEquals(16, AdminJobComplianceHelper.calculateAgeYears(birth.getTime(), refBefore.getTime()));
        assertEquals(17, AdminJobComplianceHelper.calculateAgeYears(birth.getTime(), refOn.getTime()));

        assertEquals(8.0, AdminJobComplianceHelper.calculateDailyHours("08:00", "16:00"), 0.01);
        assertEquals(8.0, AdminJobComplianceHelper.calculateDailyHours("22:00", "06:00"), 0.01);

        assertFalse(AdminJobComplianceHelper.overlapsMinorNightWindow("06:00", "22:00"));
        assertTrue(AdminJobComplianceHelper.overlapsMinorNightWindow("21:30", "22:30"));
        assertTrue(AdminJobComplianceHelper.overlapsMinorNightWindow("05:30", "13:30"));
        assertTrue(AdminJobComplianceHelper.overlapsMinorNightWindow("22:00", "06:00"));
    }

    @Test
    public void complianceCheck_flagsMinWageFeeMisleadingAndMinorViolations() {
        Job riskyJob = makeValidJob();
        riskyJob.payAmount = 250.0; // Below Region V (395.0)
        riskyJob.description = "Easy money with guaranteed income! Pay a processing fee via GCash.";
        riskyJob.isHazardous = true;
        riskyJob.minimumAge = 16;
        riskyJob.startTime = "21:00";
        riskyJob.endTime = "23:00";

        AdminJobComplianceHelper.ComplianceReport report =
                AdminJobComplianceHelper.evaluateJobCompliance(riskyJob);

        assertTrue(report.belowMinimumWageWarning);
        assertFalse(report.feeOrDepositFlags.isEmpty());
        assertFalse(report.misleadingWordingFlags.isEmpty());
        assertTrue(report.minorSafeguardViolation);
        assertTrue(report.hasBlockingViolations());

        // OJT job without pay should not trigger below-minimum-wage warning
        Job ojtJob = makeValidJob();
        ojtJob.jobType = AppConstants.JOB_TYPE_OJT;
        ojtJob.payAmount = 0.0;
        ojtJob.salary = 0.0;
        AdminJobComplianceHelper.ComplianceReport ojtReport =
                AdminJobComplianceHelper.evaluateJobCompliance(ojtJob);
        assertTrue(ojtReport.hasCompensationOrOjtAllowance);
        assertFalse(ojtReport.belowMinimumWageWarning);
        assertFalse(ojtReport.hasBlockingViolations());
    }

    @Test
    public void complianceCheck_enforcesSpesWorkingDaysRange() {
        Job spesShort = makeValidJob();
        spesShort.jobType = AppConstants.JOB_TYPE_SPES;
        spesShort.workDays = Arrays.asList("MON", "TUE", "WED", "THU", "FRI");
        Calendar start = Calendar.getInstance();
        start.set(2026, Calendar.MARCH, 2, 0, 0, 0); // Monday
        Calendar endShort = (Calendar) start.clone();
        endShort.add(Calendar.DAY_OF_MONTH, 10); // ~8 weekdays < 20
        spesShort.startDate = start.getTime();
        spesShort.endDate = endShort.getTime();

        AdminJobComplianceHelper.ComplianceReport shortReport =
                AdminJobComplianceHelper.evaluateJobCompliance(spesShort);
        assertTrue(shortReport.spesDurationViolation);
        assertTrue(shortReport.hasBlockingViolations());

        Job spesValid = makeValidJob();
        spesValid.jobType = AppConstants.JOB_TYPE_SPES;
        spesValid.workDays = Arrays.asList("MON", "TUE", "WED", "THU", "FRI");
        spesValid.startDate = start.getTime();
        Calendar endValid = (Calendar) start.clone();
        endValid.add(Calendar.DAY_OF_MONTH, 35); // ~26 weekdays inside [20, 78]
        spesValid.endDate = endValid.getTime();

        AdminJobComplianceHelper.ComplianceReport validReport =
                AdminJobComplianceHelper.evaluateJobCompliance(spesValid);
        assertFalse(validReport.spesDurationViolation);
        assertFalse(validReport.hasBlockingViolations());
    }

    @Test
    public void pendingEditDiffAndApplicantEligibility_detectsChangedTermsAndIneligibility() {
        Job original = makeValidJob();
        Map<String, Object> pendingEdit = new HashMap<>();
        pendingEdit.put("payAmount", 500L);
        pendingEdit.put("isHazardous", true);
        pendingEdit.put("minimumAge", 18);
        pendingEdit.put("startTime", "09:00");

        List<AdminJobComplianceHelper.FieldDiff> diffs =
                AdminJobComplianceHelper.computeEditDiffs(original, pendingEdit);
        assertEquals(4, diffs.size());

        Job updated = AdminJobComplianceHelper.applyPendingEditToCopy(original, pendingEdit);
        assertEquals(500.0, updated.payAmount, 0.01);
        assertEquals(500.0, updated.salary, 0.01);
        assertTrue(updated.isHazardous);
        assertEquals(18, updated.minimumAge);

        Student minorStudent = new Student();
        Calendar birth16 = Calendar.getInstance();
        birth16.add(Calendar.YEAR, -16);
        minorStudent.birthDate = birth16.getTime();
        minorStudent.maxHoursPerWeek = 30;

        AdminJobComplianceHelper.EligibilityResult minorResult =
                AdminJobComplianceHelper.evaluateApplicantEligibility(minorStudent, updated, new Date());
        assertFalse(minorResult.eligible);

        Student adultStudent = new Student();
        Calendar birth20 = Calendar.getInstance();
        birth20.add(Calendar.YEAR, -20);
        adultStudent.birthDate = birth20.getTime();
        adultStudent.maxHoursPerWeek = 30;

        AdminJobComplianceHelper.EligibilityResult adultResult =
                AdminJobComplianceHelper.evaluateApplicantEligibility(adultStudent, updated, new Date());
        assertTrue(adultResult.eligible);
    }

    @Test
    public void auditLogMergeAndFilter_combinesAuditAndStatusHistoryPagedResults() {
        Date now = new Date();
        Date oneHourAgo = new Date(now.getTime() - 3600_000L);
        Date tenDaysAgo = new Date(now.getTime() - 10L * 24L * 3600_000L);

        AuditLogEntry audit1 = new AuditLogEntry(
                "admin1", AppConstants.ROLE_ADMIN, AppConstants.AUDIT_JOB_APPROVED,
                "JOB", "job1", "Approved cafe barista", now);
        AuditLogEntry auditOld = new AuditLogEntry(
                "student1", AppConstants.ROLE_STUDENT, AppConstants.AUDIT_SIGN_UP,
                "USER", "student1", "Signed up", tenDaysAgo);
        StatusHistoryEntry statusChange = new StatusHistoryEntry(
                "app1", "emp1", AppConstants.ROLE_EMPLOYER,
                AppConstants.STATUS_PENDING, AppConstants.STATUS_SHORTLISTED,
                "Strong profile", oneHourAgo);

        Map<String, String> names = new HashMap<>();
        names.put("admin1", "Main Admin");
        names.put("emp1", "Daet Cafe");

        List<AdminAuditLogHelper.AdminAuditItem> allSorted = AdminAuditLogHelper.mergeAndFilter(
                Arrays.asList(auditOld, audit1),
                Collections.singletonList(statusChange),
                "ALL", "", AdminAuditLogHelper.CAT_ALL, "", null, null, names);
        assertEquals(3, allSorted.size());
        assertEquals(AppConstants.AUDIT_JOB_APPROVED, allSorted.get(0).action);
        assertEquals(AdminAuditLogHelper.SOURCE_STATUS_HISTORY, allSorted.get(1).sourceType);

        List<AdminAuditLogHelper.AdminAuditItem> statusOnly = AdminAuditLogHelper.mergeAndFilter(
                Arrays.asList(auditOld, audit1),
                Collections.singletonList(statusChange),
                AppConstants.ROLE_EMPLOYER, "Daet",
                AdminAuditLogHelper.CAT_STATUS_CHANGES, "SHORTLISTED",
                oneHourAgo, now, names);
        assertEquals(1, statusOnly.size());
        assertEquals("Daet Cafe", statusOnly.get(0).actorDisplay);
    }

    private static Job makeValidJob() {
        Job job = new Job();
        job.jobId = "job_test";
        job.title = "Cafe Assistant";
        job.description = "Prepare coffee and assist customers.";
        job.category = "Food & Beverage";
        job.jobType = AppConstants.JOB_TYPE_PART_TIME;
        job.payType = AppConstants.PAY_TYPE_DAILY;
        job.payAmount = 420.0;
        job.salary = 420.0;
        job.qualifications = "Enrolled student";
        job.responsibilities = "Customer service and cashiering";
        job.region = AppConstants.DEFAULT_REGION;
        job.location = "Daet, Camarines Norte";
        job.workDays = Arrays.asList("MON", "WED", "FRI");
        job.startTime = "08:00";
        job.endTime = "12:00";
        job.hoursPerWeek = 12.0;
        job.minimumAge = 15;
        job.isHazardous = false;
        job.slotsNeeded = 2;
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, 10);
        job.applicationDeadline = cal.getTime();
        cal.add(Calendar.DAY_OF_YEAR, 5);
        job.startDate = cal.getTime();
        cal.add(Calendar.DAY_OF_YEAR, 30);
        job.endDate = cal.getTime();
        return job;
    }
}
