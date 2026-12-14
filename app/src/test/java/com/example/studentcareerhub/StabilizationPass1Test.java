package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.ui.admin.AdminJobComplianceHelper;
import com.example.studentcareerhub.ui.employer.JobPostingRules;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.google.firebase.firestore.DocumentId;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Unit tests for Stabilization Pass 1 crash-prevention guards.
 */
public class StabilizationPass1Test {

    @Test
    public void problemModel_doesNotAnnotateProblemIdWithDocumentId() throws NoSuchFieldException {
        Field problemIdField = Problem.class.getField("problemId");
        assertNull(problemIdField.getAnnotation(DocumentId.class));
    }

    @Test
    public void legacyNullFields_degradeSafelyWithoutThrowing() {
        Application emptyApplication = new Application();
        assertFalse(emptyApplication.isOfferExpired(new Date()));

        emptyApplication.offer = new Application.Offer();
        assertFalse(emptyApplication.isOfferExpired(new Date()));

        Job emptyJob = new Job();
        assertNotNull(emptyJob.getScheduleList());
        assertTrue(emptyJob.getScheduleList().isEmpty());
        assertEquals(AppConstants.JOB_STATE_ACTIVE, JobPostingRules.resolveJobState(emptyJob));
        assertEquals("Active", JobPostingRules.jobStateToLabel(null));

        Employer emptyEmployer = new Employer();
        assertEquals("", emptyEmployer.getEffectiveCompanyName());
        assertEquals(AppConstants.VERIFICATION_UNVERIFIED, emptyEmployer.getEffectiveVerificationStatus());

        assertEquals("—", AdminJobComplianceHelper.formatWorkDays(null));
        assertEquals("MON, FRI", AdminJobComplianceHelper.formatWorkDays(Arrays.asList("MON", null, " ", "FRI")));
    }

    @Test
    public void pendingEditAndAccountGate_handlePartialAndNullFieldsSafely() {
        Job baseJob = new Job();
        baseJob.jobId = "job_1";
        baseJob.title = "Barista";
        baseJob.workDays = null;

        Map<String, Object> partialPendingEdit = new HashMap<>();
        partialPendingEdit.put("title", "Senior Barista");
        partialPendingEdit.put("workDays", Arrays.asList("MON", null, "WED"));
        partialPendingEdit.put("maximumAge", null);

        Job updated = AdminJobComplianceHelper.applyPendingEditToCopy(baseJob, partialPendingEdit);
        assertEquals("Senior Barista", updated.title);
        assertNull(updated.maximumAge);
        assertEquals(Arrays.asList("MON", "WED"), updated.workDays);

        assertEquals(
                AccountGateHelper.GateDestination.STUDENT_DASHBOARD,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_STUDENT,
                        null,
                        true,
                        false,
                        false,
                        false));
        assertEquals(
                AccountGateHelper.GateDestination.SUSPENDED,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_EMPLOYER,
                        AppConstants.ACCOUNT_STATE_SUSPENDED,
                        true,
                        false,
                        true,
                        true));
    }
}
