package com.example.studentcareerhub;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;

import org.junit.Test;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ApplicationStatusRulesTest {

    @Test
    public void forwardLifecycleTransitions_allowedForExpectedRoles() {
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_PENDING, AppConstants.STATUS_UNDER_REVIEW, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_PENDING, AppConstants.STATUS_UNDER_REVIEW, AppConstants.ACTOR_SYSTEM));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_UNDER_REVIEW, AppConstants.STATUS_SHORTLISTED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_SHORTLISTED, AppConstants.STATUS_ON_HOLD, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_ON_HOLD, AppConstants.STATUS_SHORTLISTED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_SHORTLISTED, AppConstants.STATUS_INTERVIEW_SCHEDULED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_INTERVIEW_SCHEDULED, AppConstants.STATUS_SHORTLISTED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_INTERVIEW_SCHEDULED, AppConstants.STATUS_INTERVIEW_DONE, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_INTERVIEW_DONE, AppConstants.STATUS_OFFERED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.ROLE_STUDENT));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.STATUS_HIRED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_ACTIVE, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_ACTIVE, AppConstants.ACTOR_SYSTEM));
    }

    @Test
    public void exitAndClosingTransitions_matchAllRowsOfTable() {
        List<String> preHire = Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_ON_HOLD,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.STATUS_INTERVIEW_DONE,
                AppConstants.STATUS_OFFERED,
                AppConstants.STATUS_OFFER_ACCEPTED
        );
        for (String status : preHire) {
            assertTrue(ApplicationStatusRules.canTransition(
                    status, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT));
            assertFalse(ApplicationStatusRules.isReasonRequired(
                    status, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT));
        }

        // HIRED -> WITHDRAWN requires reason
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT));
        assertTrue(ApplicationStatusRules.isReasonRequired(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT));

        // PENDING..INTERVIEW_DONE -> REJECTED (Employer, reason required) & JOB_CLOSED (SYSTEM, reason required)
        List<String> preOffer = Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_ON_HOLD,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.STATUS_INTERVIEW_DONE
        );
        for (String status : preOffer) {
            assertTrue(ApplicationStatusRules.canTransition(
                    status, AppConstants.STATUS_REJECTED, AppConstants.ROLE_EMPLOYER));
            assertTrue(ApplicationStatusRules.isReasonRequired(
                    status, AppConstants.STATUS_REJECTED, AppConstants.ROLE_EMPLOYER));
            assertTrue(ApplicationStatusRules.canTransition(
                    status, AppConstants.STATUS_JOB_CLOSED, AppConstants.ACTOR_SYSTEM));
            assertTrue(ApplicationStatusRules.isReasonRequired(
                    status, AppConstants.STATUS_JOB_CLOSED, AppConstants.ACTOR_SYSTEM));
        }

        // Knockout screening by SYSTEM
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_PENDING, AppConstants.STATUS_REJECTED, AppConstants.ACTOR_SYSTEM));
        assertTrue(ApplicationStatusRules.isReasonRequired(
                AppConstants.STATUS_PENDING, AppConstants.STATUS_REJECTED, AppConstants.ACTOR_SYSTEM));

        // Offer exits
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_DECLINED, AppConstants.ROLE_STUDENT));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_EXPIRED, AppConstants.ACTOR_SYSTEM));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_RESCINDED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_RESCINDED, AppConstants.ACTOR_SYSTEM));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.STATUS_OFFER_RESCINDED, AppConstants.ROLE_EMPLOYER));
        assertFalse(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.STATUS_OFFER_RESCINDED, AppConstants.ACTOR_SYSTEM));

        // HIRED -> HIRE_CANCELLED & ACTIVE -> ENDED
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_HIRE_CANCELLED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.isReasonRequired(
                AppConstants.STATUS_HIRED, AppConstants.STATUS_HIRE_CANCELLED, AppConstants.ROLE_EMPLOYER));

        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_ACTIVE, AppConstants.STATUS_ENDED, AppConstants.ROLE_EMPLOYER));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_ACTIVE, AppConstants.STATUS_ENDED, AppConstants.ROLE_STUDENT));
        assertTrue(ApplicationStatusRules.canTransition(
                AppConstants.STATUS_ACTIVE, AppConstants.STATUS_ENDED, AppConstants.ACTOR_SYSTEM));
    }

    @Test
    public void finalStatuses_cannotReopen() {
        for (String finalStatus : AppConstants.FINAL_APPLICATION_STATUSES) {
            assertTrue(ApplicationStatusRules.isFinalStatus(finalStatus));
            for (String target : AppConstants.ALL_APPLICATION_STATUSES) {
                assertFalse(ApplicationStatusRules.canTransition(finalStatus, target, AppConstants.ROLE_EMPLOYER));
                assertFalse(ApplicationStatusRules.canTransition(finalStatus, target, AppConstants.ROLE_STUDENT));
                assertFalse(ApplicationStatusRules.canTransition(finalStatus, target, AppConstants.ACTOR_SYSTEM));
            }
        }
    }

    @Test
    public void offerExpiryAndBeforeStartPreconditions_enforced() {
        Date now = new Date(1_700_000_000_000L);
        Date future = new Date(now.getTime() + 86_400_000L);
        Date past = new Date(now.getTime() - 86_400_000L);

        Application offerApp = new Application();
        offerApp.status = AppConstants.STATUS_OFFERED;
        offerApp.offer = new Application.Offer();
        offerApp.offer.expiresAt = past;

        assertFalse(ApplicationStatusRules.validateTransition(
                offerApp, AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.ROLE_STUDENT, null, now).valid);
        assertTrue(ApplicationStatusRules.validateTransition(
                offerApp, AppConstants.STATUS_OFFER_EXPIRED, AppConstants.ACTOR_SYSTEM, null, now).valid);

        offerApp.offer.expiresAt = future;
        assertTrue(ApplicationStatusRules.validateTransition(
                offerApp, AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.ROLE_STUDENT, null, now).valid);
        assertFalse(ApplicationStatusRules.validateTransition(
                offerApp, AppConstants.STATUS_OFFER_EXPIRED, AppConstants.ACTOR_SYSTEM, null, now).valid);

        Application hiredApp = new Application();
        hiredApp.status = AppConstants.STATUS_HIRED;
        hiredApp.startDate = past;
        assertFalse(ApplicationStatusRules.validateTransition(
                hiredApp, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT, "Changed mind", now).valid);

        hiredApp.startDate = future;
        assertTrue(ApplicationStatusRules.validateTransition(
                hiredApp, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT, "Family emergency", now).valid);
        assertFalse(ApplicationStatusRules.validateTransition(
                hiredApp, AppConstants.STATUS_WITHDRAWN, AppConstants.ROLE_STUDENT, "", now).valid);
    }

    @Test
    public void reapplyAndConflictTiers_matchSpecification() {
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_REJECTED));
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_WITHDRAWN));
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_OFFER_DECLINED));
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_OFFER_EXPIRED));
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_OFFER_RESCINDED));
        assertTrue(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_JOB_CLOSED));
        assertFalse(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_HIRE_CANCELLED));
        assertFalse(ApplicationStatusRules.canReapplyAfter(AppConstants.STATUS_ENDED));

        Date now = new Date(1_700_000_000_000L);
        Application app = new Application();

        app.status = AppConstants.STATUS_HIRED;
        assertEquals(AppConstants.CONFLICT_TIER_COMMITTED, ApplicationStatusRules.getConflictTier(app, now));
        app.status = AppConstants.STATUS_ACTIVE;
        assertEquals(AppConstants.CONFLICT_TIER_COMMITTED, ApplicationStatusRules.getConflictTier(app, now));
        app.status = AppConstants.STATUS_OFFER_ACCEPTED;
        assertEquals(AppConstants.CONFLICT_TIER_COMMITTED, ApplicationStatusRules.getConflictTier(app, now));

        app.status = AppConstants.STATUS_OFFERED;
        app.offer = new Application.Offer();
        app.offer.expiresAt = new Date(now.getTime() + 60_000L);
        assertEquals(AppConstants.CONFLICT_TIER_OPEN_OFFER, ApplicationStatusRules.getConflictTier(app, now));

        // Expired offer immediately stops blocking even before OFFER_EXPIRED is written
        app.offer.expiresAt = new Date(now.getTime() - 1_000L);
        assertEquals(AppConstants.CONFLICT_TIER_NONE, ApplicationStatusRules.getConflictTier(app, now));

        app.status = AppConstants.STATUS_INTERVIEW_SCHEDULED;
        assertEquals(AppConstants.CONFLICT_TIER_INTERVIEW_STAGE, ApplicationStatusRules.getConflictTier(app, now));
        app.status = AppConstants.STATUS_INTERVIEW_DONE;
        assertEquals(AppConstants.CONFLICT_TIER_INTERVIEW_STAGE, ApplicationStatusRules.getConflictTier(app, now));

        app.status = AppConstants.STATUS_UNDER_REVIEW;
        assertEquals(AppConstants.CONFLICT_TIER_PENDING, ApplicationStatusRules.getConflictTier(app, now));
    }
}
