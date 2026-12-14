package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.ui.adapter.JobAdapter;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.employer.StudentProfileViewActivity;
import com.example.studentcareerhub.ui.employer.actions.ApplicantActionRegistry;
import com.example.studentcareerhub.ui.offer.OfferDetailActivity;
import com.example.studentcareerhub.ui.student.JobDetailApplySection;
import com.example.studentcareerhub.ui.student.actions.StudentApplicationActionRegistry;
import com.example.studentcareerhub.ui.support.ProblemSupportHelper;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AccountGateHelper.GateDestination;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Unit tests for Stabilization Pass 4: role-based access, shared-screen data isolation,
 * action handler role enforcement, and Firestore rules protection.
 */
public class StabilizationPass4Test {

    @Test
    public void accountGate_enforcesRoleRouting2faSuspensionAndAdminEmailVerification() {
        // Null/empty role forces registration completion; unknown role falls back to LOGIN
        assertEquals(GateDestination.REGISTER,
                AccountGateHelper.resolveDestination(null, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, false, false));
        assertEquals(GateDestination.LOGIN,
                AccountGateHelper.resolveDestination("UNKNOWN_ROLE", AppConstants.ACCOUNT_STATE_ACTIVE, true, true, false, false));

        // Suspended overrides verified email & verified MFA for both Student and Employer
        assertEquals(GateDestination.SUSPENDED,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_STUDENT, AppConstants.ACCOUNT_STATE_SUSPENDED, true, true, true, true));
        assertEquals(GateDestination.SUSPENDED,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_EMPLOYER, AppConstants.ACCOUNT_STATE_SUSPENDED, true, true, true, true));

        // Unverified Admin cannot bypass email verification even when allowUnverifiedBrowse=true
        assertEquals(GateDestination.EMAIL_VERIFICATION,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_ADMIN, AppConstants.ACCOUNT_STATE_ACTIVE, false, true, false, false));

        // Unverified Student/Employer blocked at login (allowUnverifiedBrowse=false)
        assertEquals(GateDestination.EMAIL_VERIFICATION,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_STUDENT, AppConstants.ACCOUNT_STATE_ACTIVE, false, false, false, false));
        assertEquals(GateDestination.EMAIL_VERIFICATION,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_EMPLOYER, AppConstants.ACCOUNT_STATE_ACTIVE, false, false, false, false));

        // 2FA mandatory for ADMIN and EMPLOYER, optional for STUDENT
        assertTrue(AccountGateHelper.isMfaRequiredForRole(AppConstants.ROLE_ADMIN));
        assertTrue(AccountGateHelper.isMfaRequiredForRole(AppConstants.ROLE_EMPLOYER));
        assertFalse(AccountGateHelper.isMfaRequiredForRole(AppConstants.ROLE_STUDENT));

        assertEquals(GateDestination.MFA_ENROLLMENT_REQUIRED,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_ADMIN, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, false, false));
        assertEquals(GateDestination.MFA_ENROLLMENT_REQUIRED,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_EMPLOYER, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, false, false));
        assertEquals(GateDestination.STUDENT_DASHBOARD,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_STUDENT, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, false, false));

        // Enrolled 2FA requires session challenge before reaching role dashboard
        assertEquals(GateDestination.MFA_CHALLENGE,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_EMPLOYER, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, true, false));
        assertEquals(GateDestination.MFA_CHALLENGE,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_STUDENT, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, true, false));

        // Strict destination per role once gates pass
        assertEquals(GateDestination.STUDENT_DASHBOARD,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_STUDENT, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, true, true));
        assertEquals(GateDestination.EMPLOYER_DASHBOARD,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_EMPLOYER, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, true, true));
        assertEquals(GateDestination.ADMIN_DASHBOARD,
                AccountGateHelper.resolveDestination(AppConstants.ROLE_ADMIN, AppConstants.ACCOUNT_STATE_ACTIVE, true, true, true, true));
    }

    @Test
    public void jobVisibility_hidesApplySectionForEmployerAndAdminAndFiltersNonActiveJobs() {
        Date now = new Date();
        Date futureDeadline = new Date(now.getTime() + 7L * 24 * 60 * 60 * 1000);
        Date pastDeadline = new Date(now.getTime() - 2L * 24 * 60 * 60 * 1000);

        Job ownJob = new Job();
        ownJob.jobId = "job_1";
        ownJob.employerId = "emp_1";
        ownJob.jobState = AppConstants.JOB_STATE_ACTIVE;
        ownJob.applicationDeadline = futureDeadline;
        ownJob.slotsNeeded = 2;
        ownJob.slotsFilled = 0;

        assertFalse(JobDetailApplySection.shouldShowApplySection(AppConstants.ROLE_EMPLOYER, "emp_1", ownJob));
        assertFalse(JobDetailApplySection.shouldShowApplySection(AppConstants.ROLE_STUDENT, "emp_1", ownJob));
        assertFalse(JobDetailApplySection.shouldShowApplySection(AppConstants.ROLE_EMPLOYER, "other_emp", ownJob));
        assertFalse(JobDetailApplySection.shouldShowApplySection(AppConstants.ROLE_ADMIN, "admin_1", ownJob));
        assertTrue(JobDetailApplySection.shouldShowApplySection(AppConstants.ROLE_STUDENT, "stu_1", ownJob));

        assertTrue(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_DRAFT));
        assertTrue(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_PENDING_REVIEW));
        assertTrue(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_PAUSED));
        assertTrue(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_REJECTED));
        assertTrue(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_REMOVED_BY_ADMIN));
        assertFalse(JobDetailApplySection.isHiddenJobStateForStudents(AppConstants.JOB_STATE_ACTIVE));

        List<Job> mixedJobs = new ArrayList<>();
        for (String state : AppConstants.JOB_STATES) {
            Job job = new Job();
            job.jobId = "job_" + state;
            job.jobState = state;
            job.applicationDeadline = futureDeadline;
            job.slotsNeeded = 1;
            job.slotsFilled = 0;
            mixedJobs.add(job);
        }
        Job expiredActive = new Job();
        expiredActive.jobId = "job_expired";
        expiredActive.jobState = AppConstants.JOB_STATE_ACTIVE;
        expiredActive.applicationDeadline = pastDeadline;
        expiredActive.slotsNeeded = 1;
        expiredActive.slotsFilled = 0;
        mixedJobs.add(expiredActive);

        List<Job> visible = JobAdapter.filterVisibleJobsForStudents(mixedJobs, now);
        assertEquals(1, visible.size());
        assertEquals("job_" + AppConstants.JOB_STATE_ACTIVE, visible.get(0).jobId);
    }

    @Test
    public void studentProfileAndOfferDetail_enforceRoleBoundaries() {
        assertFalse(StudentProfileViewActivity.isAllowedResumeReference(null));
        assertFalse(StudentProfileViewActivity.isAllowedResumeReference(""));
        assertFalse(StudentProfileViewActivity.isAllowedResumeReference("firestore://verificationDocs/stu_1/files/id_1"));
        assertTrue(StudentProfileViewActivity.isAllowedResumeReference("firestore://sharedUploads/res_1"));
        assertTrue(StudentProfileViewActivity.isAllowedResumeReference("https://example.com/resume.pdf"));

        Application application = new Application();
        application.studentId = "stu_1";
        application.employerId = "emp_1";

        assertEquals(AppConstants.ROLE_STUDENT, OfferDetailActivity.resolveViewerMode("stu_1", application));
        assertEquals(AppConstants.ROLE_EMPLOYER, OfferDetailActivity.resolveViewerMode("emp_1", application));
        assertEquals("READ_ONLY", OfferDetailActivity.resolveViewerMode("admin_1", application));
        assertEquals("READ_ONLY", OfferDetailActivity.resolveViewerMode("other_user", application));
        assertEquals("READ_ONLY", OfferDetailActivity.resolveViewerMode(null, application));
    }

    @Test
    public void chatAndReportScreens_enforceAdminPolicyAndRoleCategories() {
        List<String> participants = Arrays.asList("stu_1", "emp_1");
        assertTrue(ChatActivity.canOpenDirectChat(AppConstants.ROLE_STUDENT, "stu_1", participants));
        assertTrue(ChatActivity.canOpenDirectChat(AppConstants.ROLE_EMPLOYER, "emp_1", participants));
        assertFalse(ChatActivity.canOpenDirectChat(AppConstants.ROLE_STUDENT, "stu_other", participants));
        assertFalse(ChatActivity.canOpenDirectChat(AppConstants.ROLE_ADMIN, "stu_1", Arrays.asList("stu_1", "emp_1", "admin_1")));
        assertFalse(ChatActivity.canOpenDirectChat(AppConstants.ROLE_ADMIN, "admin_1", Collections.singletonList("admin_1")));

        List<String> employerReportCats = ReportFormActivity.getReportCategoriesForRoleAndTarget(
                AppConstants.ROLE_EMPLOYER, AppConstants.REPORT_TARGET_STUDENT);
        assertTrue(employerReportCats.contains("Fake or abusive applicant"));
        assertFalse(employerReportCats.contains("Fake job advertisement"));

        List<String> studentReportCats = ReportFormActivity.getReportCategoriesForRoleAndTarget(
                AppConstants.ROLE_STUDENT, AppConstants.REPORT_TARGET_JOB);
        assertTrue(studentReportCats.contains("Fake job advertisement"));
        assertFalse(studentReportCats.contains("Fake or abusive applicant"));

        List<String> studentProblemCats = ProblemSupportHelper.getCategoriesForRole(AppConstants.ROLE_STUDENT, null);
        List<String> employerProblemCats = ProblemSupportHelper.getCategoriesForRole(AppConstants.ROLE_EMPLOYER, null);
        assertTrue(studentProblemCats.contains(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));
        assertFalse(employerProblemCats.contains(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));
        assertTrue(employerProblemCats.contains("Student no-show"));
        assertFalse(studentProblemCats.contains("Student no-show"));
    }

    @Test
    public void allActionHandlers_strictlyEnforceCallerRoleAcrossAllStatuses() {
        Date now = new Date();
        Date futureStart = new Date(now.getTime() + 5L * 24 * 60 * 60 * 1000);
        Date futureExpiry = new Date(now.getTime() + 3L * 24 * 60 * 60 * 1000);

        Application.Offer offer = new Application.Offer();
        offer.position = "Helper";
        offer.payType = AppConstants.PAY_TYPE_DAILY;
        offer.payRate = 400.0;
        offer.workDays = Arrays.asList("MON", "WED");
        offer.startTime = "09:00";
        offer.endTime = "13:00";
        offer.hoursPerWeek = 8.0;
        offer.startDate = futureStart;
        offer.expiresAt = futureExpiry;
        offer.offeredAt = now;

        List<ApplicationActionHandler> studentHandlers = StudentApplicationActionRegistry.getAllHandlers();
        List<ApplicationActionHandler> employerHandlers = ApplicantActionRegistry.getAllHandlers();
        assertFalse(studentHandlers.isEmpty());
        assertFalse(employerHandlers.isEmpty());

        for (String status : AppConstants.ALL_APPLICATION_STATUSES) {
            Application application = new Application();
            application.applicationId = "app_test";
            application.jobId = "job_test";
            application.studentId = "stu_1";
            application.employerId = "emp_1";
            application.status = status;
            application.offer = offer;
            application.confirmedOfferRecord = offer;
            application.startDate = futureStart;
            application.endReason = AppConstants.END_REASON_RESIGNED;
            application.appliedAt = new Date(now.getTime() - 10L * 24 * 60 * 60 * 1000);

            for (ApplicationActionHandler handler : studentHandlers) {
                String name = handler.getClass().getSimpleName();
                assertFalse(name + " must not be available to EMPLOYER at " + status,
                        handler.isAvailable(application, AppConstants.ROLE_EMPLOYER));
                assertFalse(name + " must not be available to ADMIN at " + status,
                        handler.isAvailable(application, AppConstants.ROLE_ADMIN));
                assertFalse(name + " must not be available to SYSTEM at " + status,
                        handler.isAvailable(application, AppConstants.ACTOR_SYSTEM));
            }

            for (ApplicationActionHandler handler : employerHandlers) {
                String name = handler.getClass().getSimpleName();
                assertFalse(name + " must not be available to STUDENT at " + status,
                        handler.isAvailable(application, AppConstants.ROLE_STUDENT));
                assertFalse(name + " must not be available to ADMIN at " + status,
                        handler.isAvailable(application, AppConstants.ROLE_ADMIN));
                assertFalse(name + " must not be available to SYSTEM at " + status,
                        handler.isAvailable(application, AppConstants.ACTOR_SYSTEM));
            }
        }
    }

    @Test
    public void firestoreRules_blockUnauthorizedPrivateReadsAndProtectedFieldWrites() throws IOException {
        String rules = readProjectFile("firestore.rules");

        // Private docs strictly owner/admin only
        assertTrue(rules.contains("match /verificationDocs/{ownerUid}/files/{fileId}"));
        assertTrue(rules.contains("allow read, write: if isOwner(ownerUid) || isAdmin();"));
        assertTrue(rules.contains("match /private/{docId}"));
        assertTrue(rules.contains("allow read, write: if isOwner(uid);"));

        // Conversations strictly participant/admin only, participants immutable to non-admins, messages immutable
        assertTrue(rules.contains("request.auth.uid in resource.data.participants || isAdmin()"));
        assertTrue(rules.contains("!request.resource.data.diff(resource.data).affectedKeys().hasAny(['participants'])"));
        assertTrue(rules.contains("allow update, delete: if false;"));

        // Protected account, verification, and locked birthDate fields
        assertTrue(rules.contains("'role', 'isVerified', 'accountState', 'suspendedReason', 'suspendedReportId'"));
        assertTrue(rules.contains("!request.resource.data.diff(resource.data).affectedKeys().hasAny(['birthDate'])"));
        assertTrue(rules.contains("'verificationNote'"));
        assertTrue(rules.contains("'status', 'assignedAdminId', 'assignedAdminName', 'resolutionNote'"));
    }

    private static String readProjectFile(String relativePath) throws IOException {
        File directFile = new File(relativePath);
        File targetFile = directFile.exists() ? directFile : new File("..", relativePath);
        assertTrue("Missing project file: " + relativePath, targetFile.exists());
        byte[] bytes = Files.readAllBytes(targetFile.toPath());
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
