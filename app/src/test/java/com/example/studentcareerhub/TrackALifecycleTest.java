package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Notification;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.adapter.NotificationAdapter;
import com.example.studentcareerhub.ui.employer.actions.PutOnHoldActionHandler;
import com.example.studentcareerhub.ui.employer.actions.RejectActionHandler;
import com.example.studentcareerhub.ui.employer.actions.ShortlistActionHandler;
import com.example.studentcareerhub.ui.student.actions.AskForUpdateActionHandler;
import com.example.studentcareerhub.ui.student.actions.WithdrawActionHandler;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TrackALifecycleTest {

    @Test
    public void reapplyEligibility_enforcesActiveDuplicateReappliableAndPermanentExits() {
        Date now = new Date(1_700_000_000_000L);
        Job activeJob = new Job();
        activeJob.jobState = AppConstants.JOB_STATE_ACTIVE;
        activeJob.applicationDeadline = new Date(now.getTime() + 86_400_000L);

        // First-time application allowed
        assertTrue(ApplicationService.evaluateReapplyEligibility(
                Collections.emptyList(), activeJob, now).allowed);

        // Active application blocks duplicate
        Application activeApp = new Application();
        activeApp.status = AppConstants.STATUS_UNDER_REVIEW;
        assertFalse(ApplicationService.evaluateReapplyEligibility(
                Collections.singletonList(activeApp), activeJob, now).allowed);

        // Past-expiry OFFERED does not block reapply
        Application expiredOffer = new Application();
        expiredOffer.status = AppConstants.STATUS_OFFERED;
        expiredOffer.offer = new Application.Offer();
        expiredOffer.offer.expiresAt = new Date(now.getTime() - 1_000L);
        assertTrue(ApplicationService.evaluateReapplyEligibility(
                Collections.singletonList(expiredOffer), activeJob, now).allowed);

        // Reappliable exits allowed when job is ACTIVE
        for (String exitStatus : Arrays.asList(
                AppConstants.STATUS_REJECTED,
                AppConstants.STATUS_WITHDRAWN,
                AppConstants.STATUS_OFFER_DECLINED,
                AppConstants.STATUS_OFFER_EXPIRED,
                AppConstants.STATUS_OFFER_RESCINDED,
                AppConstants.STATUS_JOB_CLOSED)) {
            Application exitedApp = new Application();
            exitedApp.status = exitStatus;
            assertTrue("Expected reapply allowed after " + exitStatus,
                    ApplicationService.evaluateReapplyEligibility(
                            Collections.singletonList(exitedApp), activeJob, now).allowed);
        }

        // Permanent exits block reapply even if job is ACTIVE
        for (String blockedExit : Arrays.asList(
                AppConstants.STATUS_HIRE_CANCELLED,
                AppConstants.STATUS_ENDED)) {
            Application endedApp = new Application();
            endedApp.status = blockedExit;
            assertFalse("Expected reapply blocked after " + blockedExit,
                    ApplicationService.evaluateReapplyEligibility(
                            Collections.singletonList(endedApp), activeJob, now).allowed);
        }

        // Closed job blocks reapply after JOB_CLOSED
        Job closedJob = new Job();
        closedJob.jobState = AppConstants.JOB_STATE_CLOSED;
        Application jobClosedApp = new Application();
        jobClosedApp.status = AppConstants.STATUS_JOB_CLOSED;
        assertFalse(ApplicationService.evaluateReapplyEligibility(
                Collections.singletonList(jobClosedApp), closedJob, now).allowed);
    }

    @Test
    public void buildTransitionNotifications_targetsCorrectRecipientAndIncludesReason() {
        Application application = new Application();
        application.applicationId = "app_1";
        application.jobId = "job_1";
        application.jobTitle = "Cafe Barista";
        application.employerId = "emp_1";
        application.employerName = "Daet Brew";
        application.studentId = "stu_1";

        List<ApplicationService.NotificationSpec> rejectedNotifs =
                ApplicationService.buildTransitionNotifications(
                        application, AppConstants.STATUS_UNDER_REVIEW,
                        AppConstants.STATUS_REJECTED, AppConstants.ROLE_EMPLOYER, "Schedule mismatch");
        assertEquals(1, rejectedNotifs.size());
        assertEquals("stu_1", rejectedNotifs.get(0).recipientUserId);
        assertTrue(rejectedNotifs.get(0).body.contains("Schedule mismatch"));

        List<ApplicationService.NotificationSpec> withdrawnNotifs =
                ApplicationService.buildTransitionNotifications(
                        application, AppConstants.STATUS_SHORTLISTED,
                        AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT, "Found closer shift");
        assertEquals(1, withdrawnNotifs.size());
        assertEquals("emp_1", withdrawnNotifs.get(0).recipientUserId);
        assertTrue(withdrawnNotifs.get(0).body.contains("Found closer shift"));

        List<ApplicationService.NotificationSpec> expiredNotifs =
                ApplicationService.buildTransitionNotifications(
                        application, AppConstants.STATUS_OFFERED,
                        AppConstants.STATUS_OFFER_EXPIRED, AppConstants.ACTOR_SYSTEM, "Offer expired");
        assertEquals(2, expiredNotifs.size());
    }

    @Test
    public void trackAActionHandlers_availabilityMatchesLifecycleAndRoles() {
        ShortlistActionHandler shortlist = new ShortlistActionHandler();
        PutOnHoldActionHandler putOnHold = new PutOnHoldActionHandler();
        RejectActionHandler reject = new RejectActionHandler();
        WithdrawActionHandler withdraw = new WithdrawActionHandler();
        AskForUpdateActionHandler askForUpdate = new AskForUpdateActionHandler();

        Application app = new Application();
        app.status = AppConstants.STATUS_UNDER_REVIEW;
        app.appliedAt = new Date(System.currentTimeMillis() - (4L * 24 * 60 * 60 * 1000));

        assertTrue(shortlist.isAvailable(app, AppConstants.ROLE_EMPLOYER));
        assertFalse(shortlist.isAvailable(app, AppConstants.ROLE_STUDENT));
        assertTrue(putOnHold.isAvailable(app, AppConstants.ROLE_EMPLOYER));
        assertTrue(reject.isAvailable(app, AppConstants.ROLE_EMPLOYER));

        assertTrue(withdraw.isAvailable(app, AppConstants.ROLE_STUDENT));
        assertFalse(withdraw.isAvailable(app, AppConstants.ROLE_EMPLOYER));
        assertTrue(askForUpdate.isAvailable(app, AppConstants.ROLE_STUDENT));

        // After HIRED, WithdrawActionHandler is hidden (BackOutBeforeStart / Resign belong to Track G)
        app.status = AppConstants.STATUS_HIRED;
        assertFalse(withdraw.isAvailable(app, AppConstants.ROLE_STUDENT));
        assertFalse(reject.isAvailable(app, AppConstants.ROLE_EMPLOYER));
        assertFalse(askForUpdate.isAvailable(app, AppConstants.ROLE_STUDENT));
    }

    @Test
    public void notificationGrouping_separatesTodayYesterdayAndEarlier() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 14, 15, 0, 0);
        Date now = cal.getTime();

        Notification todayNotif = new Notification();
        todayNotif.title = "Today";
        todayNotif.createdAt = new Date(now.getTime() - 60_000L);

        Notification yesterdayNotif = new Notification();
        yesterdayNotif.title = "Yesterday";
        yesterdayNotif.createdAt = new Date(now.getTime() - 24L * 60 * 60 * 1000);

        Notification earlierNotif = new Notification();
        earlierNotif.title = "Earlier";
        earlierNotif.createdAt = new Date(now.getTime() - 5L * 24 * 60 * 60 * 1000);

        List<NotificationAdapter.ListRow> rows = NotificationAdapter.buildGroupedItems(
                Arrays.asList(todayNotif, yesterdayNotif, earlierNotif), now);

        assertEquals(6, rows.size());
        assertTrue(rows.get(0).isHeader);
        assertEquals("Today", rows.get(0).headerTitle);
        assertEquals(1, rows.get(0).sectionCount);
        assertFalse(rows.get(1).isHeader);
        assertTrue(rows.get(2).isHeader);
        assertEquals("Yesterday", rows.get(2).headerTitle);
        assertTrue(rows.get(4).isHeader);
        assertEquals("Earlier", rows.get(4).headerTitle);
    }
}
