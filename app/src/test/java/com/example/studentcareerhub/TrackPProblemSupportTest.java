package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.employer.actions.EmployerReportProblemActionHandler;
import com.example.studentcareerhub.ui.student.actions.StudentReportProblemActionHandler;
import com.example.studentcareerhub.ui.support.ProblemSupportHelper;
import com.example.studentcareerhub.ui.support.ProblemThreadItem;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TrackPProblemSupportTest {

    @Test
    public void reportProblemHandlers_enforceRoleAndApplicationIdAcrossStatuses() {
        StudentReportProblemActionHandler studentHandler = new StudentReportProblemActionHandler();
        EmployerReportProblemActionHandler employerHandler = new EmployerReportProblemActionHandler();

        assertEquals("Report a problem", studentHandler.label());
        assertEquals("Report a problem", employerHandler.label());

        assertFalse(studentHandler.isAvailable(null, AppConstants.ROLE_STUDENT));
        assertFalse(employerHandler.isAvailable(null, AppConstants.ROLE_EMPLOYER));

        Application withoutId = new Application();
        withoutId.applicationId = "";
        withoutId.status = AppConstants.STATUS_PENDING;
        assertFalse(studentHandler.isAvailable(withoutId, AppConstants.ROLE_STUDENT));
        assertFalse(employerHandler.isAvailable(withoutId, AppConstants.ROLE_EMPLOYER));

        for (String status : Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_OFFERED,
                AppConstants.STATUS_HIRED,
                AppConstants.STATUS_ACTIVE,
                AppConstants.STATUS_REJECTED)) {
            Application application = new Application();
            application.applicationId = "app_123";
            application.status = status;

            assertTrue(studentHandler.isAvailable(application, AppConstants.ROLE_STUDENT));
            assertFalse(studentHandler.isAvailable(application, AppConstants.ROLE_EMPLOYER));

            assertTrue(employerHandler.isAvailable(application, AppConstants.ROLE_EMPLOYER));
            assertFalse(employerHandler.isAvailable(application, AppConstants.ROLE_STUDENT));
        }
    }

    @Test
    public void categoriesForRole_coverStudentEmployerAndCustomPrefill() {
        List<String> studentCategories = ProblemSupportHelper.getCategoriesForRole(
                AppConstants.ROLE_STUDENT, null);
        assertTrue(studentCategories.contains(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));
        assertTrue(studentCategories.contains(AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION));
        assertTrue(studentCategories.contains(AppConstants.PROBLEM_CAT_DATA_REQUEST));
        assertTrue(studentCategories.contains("Offer or pay dispute"));

        List<String> employerCategories = ProblemSupportHelper.getCategoriesForRole(
                AppConstants.ROLE_EMPLOYER, null);
        assertTrue(employerCategories.contains("Student no-show"));
        assertTrue(employerCategories.contains(AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION));
        assertTrue(employerCategories.contains(AppConstants.PROBLEM_CAT_DATA_REQUEST));
        assertFalse(employerCategories.contains(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));

        List<String> withFeedback = ProblemSupportHelper.getCategoriesForRole(
                AppConstants.ROLE_STUDENT, ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS);
        assertTrue(withFeedback.contains(ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS));

        List<String> inboxCategories = ProblemSupportHelper.getAllInboxCategories();
        assertTrue(inboxCategories.contains(AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION));
        assertTrue(inboxCategories.contains(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));
        assertTrue(inboxCategories.contains(ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS));
    }

    @Test
    public void filterProblems_filtersByStatusRoleCategoryAndSearch() {
        ProblemThreadItem conflictTicket = makeProblem(
                "prob_1",
                AppConstants.ROLE_STUDENT,
                "Maria Santos",
                AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT,
                AppConstants.TICKET_STATUS_OPEN,
                "Barista Helper",
                "Overlapping morning shift on MWF",
                1000L);

        ProblemThreadItem employerAppeal = makeProblem(
                "prob_2",
                AppConstants.ROLE_EMPLOYER,
                "Daet Bakery",
                AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION,
                AppConstants.TICKET_STATUS_IN_REVIEW,
                null,
                "Attached business permit renewal",
                2000L);

        ProblemThreadItem resolvedNoShow = makeProblem(
                "prob_3",
                AppConstants.ROLE_EMPLOYER,
                "Daet Bakery",
                "Student no-show",
                AppConstants.TICKET_STATUS_RESOLVED,
                "Cashier",
                "Resolved after follow-up",
                3000L);

        List<ProblemThreadItem> all = Arrays.asList(conflictTicket, employerAppeal, resolvedNoShow);

        List<ProblemThreadItem> openOnly = ProblemSupportHelper.filterProblems(
                all, AppConstants.TICKET_STATUS_OPEN, null, null, null);
        assertEquals(1, openOnly.size());
        assertEquals("prob_1", openOnly.get(0).problemId);

        List<ProblemThreadItem> employerAppeals = ProblemSupportHelper.filterProblems(
                all, null, AppConstants.ROLE_EMPLOYER, AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION, null);
        assertEquals(1, employerAppeals.size());
        assertEquals("prob_2", employerAppeals.get(0).problemId);

        List<ProblemThreadItem> searchBarista = ProblemSupportHelper.filterProblems(
                all, null, null, null, "barista");
        assertEquals(1, searchBarista.size());
        assertEquals("prob_1", searchBarista.get(0).problemId);

        List<ProblemThreadItem> searchNoMatch = ProblemSupportHelper.filterProblems(
                all, null, null, null, "nonexistent-keyword");
        assertTrue(searchNoMatch.isEmpty());
    }

    @Test
    public void findPreferredExistingAppeal_prefersActiveAppealOverResolved() {
        ProblemThreadItem resolvedOlderAppeal = makeProblem(
                "appeal_resolved",
                AppConstants.ROLE_STUDENT,
                "Student",
                AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION,
                AppConstants.TICKET_STATUS_RESOLVED,
                null,
                "Old appeal",
                5000L);

        ProblemThreadItem activeAppeal = makeProblem(
                "appeal_active",
                AppConstants.ROLE_STUDENT,
                "Student",
                AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION,
                AppConstants.TICKET_STATUS_IN_REVIEW,
                null,
                "Current appeal",
                4000L);

        ProblemThreadItem unrelatedTicket = makeProblem(
                "other_ticket",
                AppConstants.ROLE_STUDENT,
                "Student",
                "Upload or app issue",
                AppConstants.TICKET_STATUS_OPEN,
                null,
                "App issue",
                9000L);

        ProblemThreadItem preferred = ProblemSupportHelper.findPreferredExistingAppeal(
                Arrays.asList(resolvedOlderAppeal, activeAppeal, unrelatedTicket));
        assertNotNull(preferred);
        assertEquals("appeal_active", preferred.problemId);

        ProblemThreadItem onlyResolved = ProblemSupportHelper.findPreferredExistingAppeal(
                Arrays.asList(resolvedOlderAppeal, unrelatedTicket));
        assertNotNull(onlyResolved);
        assertEquals("appeal_resolved", onlyResolved.problemId);

        assertNull(ProblemSupportHelper.findPreferredExistingAppeal(
                Collections.singletonList(unrelatedTicket)));
    }

    @Test
    public void statusTransitionsValidationAuditAndPreview_behaveAsExpected() {
        assertTrue(ProblemSupportHelper.isValidStatusTransition(
                AppConstants.TICKET_STATUS_OPEN, AppConstants.TICKET_STATUS_IN_REVIEW));
        assertTrue(ProblemSupportHelper.isValidStatusTransition(
                AppConstants.TICKET_STATUS_OPEN, AppConstants.TICKET_STATUS_RESOLVED));
        assertTrue(ProblemSupportHelper.isValidStatusTransition(
                AppConstants.TICKET_STATUS_IN_REVIEW, AppConstants.TICKET_STATUS_RESOLVED));
        assertTrue(ProblemSupportHelper.isValidStatusTransition(
                AppConstants.TICKET_STATUS_RESOLVED, AppConstants.TICKET_STATUS_OPEN));
        assertFalse(ProblemSupportHelper.isValidStatusTransition(
                AppConstants.TICKET_STATUS_RESOLVED, AppConstants.TICKET_STATUS_IN_REVIEW));

        assertFalse(ProblemSupportHelper.validateResolutionNote(null));
        assertFalse(ProblemSupportHelper.validateResolutionNote("ok"));
        assertTrue(ProblemSupportHelper.validateResolutionNote("Verified and resolved"));

        assertEquals(AppConstants.AUDIT_SUSPENSION_APPEALED,
                ProblemSupportHelper.resolveCreationAuditAction(AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION));
        assertEquals(ProblemSupportHelper.AUDIT_FEEDBACK_SUBMITTED,
                ProblemSupportHelper.resolveCreationAuditAction(ProblemSupportHelper.CATEGORY_FEEDBACK_SUGGESTIONS));
        assertEquals(ProblemSupportHelper.AUDIT_PROBLEM_CREATED,
                ProblemSupportHelper.resolveCreationAuditAction(AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT));

        assertEquals("Attached evidence: permit.pdf",
                ProblemSupportHelper.buildPreview("", "permit.pdf"));
        assertEquals("Open", ProblemSupportHelper.getStatusDisplayLabel(AppConstants.TICKET_STATUS_OPEN));
        assertEquals("In review", ProblemSupportHelper.getStatusDisplayLabel(AppConstants.TICKET_STATUS_IN_REVIEW));
        assertEquals("Resolved", ProblemSupportHelper.getStatusDisplayLabel(AppConstants.TICKET_STATUS_RESOLVED));
    }

    private static ProblemThreadItem makeProblem(
            String id,
            String role,
            String reporterName,
            String category,
            String status,
            String jobTitle,
            String preview,
            long updatedMillis) {
        ProblemThreadItem item = new ProblemThreadItem();
        item.problemId = id;
        item.reporterId = "user_" + id;
        item.reporterRole = role;
        item.reporterName = reporterName;
        item.category = category;
        item.status = status;
        item.jobTitle = jobTitle;
        item.latestMessagePreview = preview;
        item.createdAt = new Date(updatedMillis - 500L);
        item.updatedAt = new Date(updatedMillis);
        return item;
    }
}
