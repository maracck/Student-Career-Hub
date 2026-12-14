package com.example.studentcareerhub.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable transition table and rule validator for application statuses.
 * Covers every lifecycle stage, the Exit and closing transitions table (including SYSTEM actor),
 * reapply eligibility, and conflict tiers.
 */
public final class ApplicationStatusRules {

    public static final class ValidationResult {
        public final boolean valid;
        public final String errorMessage;

        private ValidationResult(boolean valid, @Nullable String errorMessage) {
            this.valid = valid;
            this.errorMessage = errorMessage;
        }

        public static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        public static ValidationResult fail(@NonNull String message) {
            return new ValidationResult(false, message);
        }
    }

    private static final class TransitionRule {
        final Set<String> allowedActors;
        final Set<String> reasonRequiredActors;

        TransitionRule(List<String> allowedActors, List<String> reasonRequiredActors) {
            this.allowedActors = new HashSet<>(allowedActors);
            this.reasonRequiredActors = new HashSet<>(reasonRequiredActors);
        }
    }

    private static final Map<String, Map<String, TransitionRule>> TRANSITIONS;

    static {
        Map<String, Map<String, TransitionRule>> table = new HashMap<>();

        List<String> preHireStatuses = Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_ON_HOLD,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.STATUS_INTERVIEW_DONE,
                AppConstants.STATUS_OFFERED,
                AppConstants.STATUS_OFFER_ACCEPTED
        );

        List<String> preOfferStatuses = Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_ON_HOLD,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.STATUS_INTERVIEW_DONE
        );

        // ── Forward transitions ──
        addRule(table, AppConstants.STATUS_PENDING, AppConstants.STATUS_UNDER_REVIEW,
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM),
                Collections.emptyList());

        for (String from : Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_ON_HOLD,
                AppConstants.STATUS_INTERVIEW_SCHEDULED)) {
            addRule(table, from, AppConstants.STATUS_SHORTLISTED,
                    Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                    Collections.emptyList());
        }

        for (String from : Arrays.asList(
                AppConstants.STATUS_PENDING,
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED)) {
            addRule(table, from, AppConstants.STATUS_ON_HOLD,
                    Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                    Collections.emptyList());
            addRule(table, from, AppConstants.STATUS_INTERVIEW_SCHEDULED,
                    Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                    Collections.emptyList());
        }

        addRule(table, AppConstants.STATUS_INTERVIEW_SCHEDULED, AppConstants.STATUS_INTERVIEW_DONE,
                Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                Collections.emptyList());

        for (String from : Arrays.asList(
                AppConstants.STATUS_UNDER_REVIEW,
                AppConstants.STATUS_SHORTLISTED,
                AppConstants.STATUS_INTERVIEW_DONE)) {
            addRule(table, from, AppConstants.STATUS_OFFERED,
                    Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                    Collections.emptyList());
        }

        addRule(table, AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_ACCEPTED,
                Collections.singletonList(AppConstants.ROLE_STUDENT),
                Collections.emptyList());

        addRule(table, AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.STATUS_HIRED,
                Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                Collections.emptyList());

        addRule(table, AppConstants.STATUS_HIRED, AppConstants.STATUS_ACTIVE,
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM),
                Collections.emptyList());

        // ── Exit and closing transitions ──
        for (String from : preHireStatuses) {
            addRule(table, from, AppConstants.STATUS_WITHDRAWN,
                    Collections.singletonList(AppConstants.ROLE_STUDENT),
                    Collections.emptyList());
        }

        // HIRED (before startDate) -> WITHDRAWN requires a reason
        addRule(table, AppConstants.STATUS_HIRED, AppConstants.STATUS_WITHDRAWN,
                Collections.singletonList(AppConstants.ROLE_STUDENT),
                Collections.singletonList(AppConstants.ROLE_STUDENT));

        // PENDING..INTERVIEW_DONE -> REJECTED (Employer, reason required; PENDING also SYSTEM knockout)
        for (String from : preOfferStatuses) {
            if (AppConstants.STATUS_PENDING.equals(from)) {
                addRule(table, from, AppConstants.STATUS_REJECTED,
                        Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM),
                        Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM));
            } else {
                addRule(table, from, AppConstants.STATUS_REJECTED,
                        Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                        Collections.singletonList(AppConstants.ROLE_EMPLOYER));
            }
        }

        // OFFERED -> OFFER_DECLINED (Student, optional reason)
        addRule(table, AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_DECLINED,
                Collections.singletonList(AppConstants.ROLE_STUDENT),
                Collections.emptyList());

        // OFFERED -> OFFER_EXPIRED (SYSTEM, expiresAt passed)
        addRule(table, AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_EXPIRED,
                Collections.singletonList(AppConstants.ACTOR_SYSTEM),
                Collections.emptyList());

        // OFFERED -> OFFER_RESCINDED (Employer or SYSTEM, reason required)
        addRule(table, AppConstants.STATUS_OFFERED, AppConstants.STATUS_OFFER_RESCINDED,
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM),
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ACTOR_SYSTEM));

        // OFFER_ACCEPTED -> OFFER_RESCINDED (Employer, reason required)
        addRule(table, AppConstants.STATUS_OFFER_ACCEPTED, AppConstants.STATUS_OFFER_RESCINDED,
                Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                Collections.singletonList(AppConstants.ROLE_EMPLOYER));

        // HIRED -> HIRE_CANCELLED (Employer, reason required)
        addRule(table, AppConstants.STATUS_HIRED, AppConstants.STATUS_HIRE_CANCELLED,
                Collections.singletonList(AppConstants.ROLE_EMPLOYER),
                Collections.singletonList(AppConstants.ROLE_EMPLOYER));

        // ACTIVE -> ENDED (SYSTEM, Employer, Student; reason required)
        addRule(table, AppConstants.STATUS_ACTIVE, AppConstants.STATUS_ENDED,
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ROLE_STUDENT, AppConstants.ACTOR_SYSTEM),
                Arrays.asList(AppConstants.ROLE_EMPLOYER, AppConstants.ROLE_STUDENT, AppConstants.ACTOR_SYSTEM));

        // PENDING..INTERVIEW_DONE -> JOB_CLOSED (SYSTEM, reason required)
        for (String from : preOfferStatuses) {
            addRule(table, from, AppConstants.STATUS_JOB_CLOSED,
                    Collections.singletonList(AppConstants.ACTOR_SYSTEM),
                    Collections.singletonList(AppConstants.ACTOR_SYSTEM));
        }

        // Freeze inner maps
        Map<String, Map<String, TransitionRule>> frozen = new HashMap<>();
        for (Map.Entry<String, Map<String, TransitionRule>> entry : table.entrySet()) {
            frozen.put(entry.getKey(), Collections.unmodifiableMap(entry.getValue()));
        }
        TRANSITIONS = Collections.unmodifiableMap(frozen);
    }

    private ApplicationStatusRules() {}

    private static void addRule(
            Map<String, Map<String, TransitionRule>> table,
            String fromStatus,
            String toStatus,
            List<String> allowedActors,
            List<String> reasonRequiredActors) {
        table.computeIfAbsent(fromStatus, k -> new HashMap<>())
                .put(toStatus, new TransitionRule(allowedActors, reasonRequiredActors));
    }

    public static boolean isFinalStatus(@Nullable String status) {
        return status != null && AppConstants.FINAL_APPLICATION_STATUSES.contains(status);
    }

    public static boolean canReapplyAfter(@Nullable String status) {
        return status != null && AppConstants.REAPPLIABLE_EXIT_STATUSES.contains(status);
    }

    public static boolean canTransition(
            @Nullable String fromStatus,
            @Nullable String toStatus,
            @Nullable String actorRole) {
        if (fromStatus == null || toStatus == null || actorRole == null) return false;
        if (isFinalStatus(fromStatus)) return false;
        Map<String, TransitionRule> targets = TRANSITIONS.get(fromStatus);
        if (targets == null) return false;
        TransitionRule rule = targets.get(toStatus);
        return rule != null && rule.allowedActors.contains(actorRole);
    }

    public static boolean isReasonRequired(
            @Nullable String fromStatus,
            @Nullable String toStatus,
            @Nullable String actorRole) {
        if (fromStatus == null || toStatus == null || actorRole == null) return false;
        Map<String, TransitionRule> targets = TRANSITIONS.get(fromStatus);
        if (targets == null) return false;
        TransitionRule rule = targets.get(toStatus);
        return rule != null && rule.reasonRequiredActors.contains(actorRole);
    }

    @NonNull
    public static List<String> getAllowedTargets(
            @Nullable String fromStatus,
            @Nullable String actorRole) {
        if (fromStatus == null || actorRole == null || isFinalStatus(fromStatus)) {
            return Collections.emptyList();
        }
        Map<String, TransitionRule> targets = TRANSITIONS.get(fromStatus);
        if (targets == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, TransitionRule> entry : targets.entrySet()) {
            if (entry.getValue().allowedActors.contains(actorRole)) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    /**
     * Validates both transition eligibility and preconditions (reason, offer expiry, hire start date).
     */
    @NonNull
    public static ValidationResult validateTransition(
            @Nullable Application application,
            @Nullable String toStatus,
            @Nullable String actorRole,
            @Nullable String reason,
            @Nullable Date referenceTime) {
        if (application == null) {
            return ValidationResult.fail("Application is missing.");
        }
        String fromStatus = application.status;
        if (!canTransition(fromStatus, toStatus, actorRole)) {
            return ValidationResult.fail(
                    "Invalid status transition from " + fromStatus + " to " + toStatus + " by " + actorRole);
        }

        if (isReasonRequired(fromStatus, toStatus, actorRole)
                && (reason == null || reason.trim().isEmpty())) {
            return ValidationResult.fail("A reason is required for this status change.");
        }

        Date now = referenceTime != null ? referenceTime : new Date();

        if (AppConstants.STATUS_OFFERED.equals(toStatus)) {
            if (application.offer == null || application.offer.expiresAt == null) {
                return ValidationResult.fail("An offer must include an expiration date.");
            }
        }

        if (AppConstants.STATUS_OFFER_ACCEPTED.equals(toStatus)) {
            if (application.offer == null || application.offer.expiresAt == null) {
                return ValidationResult.fail("Offer details and expiration are required to accept.");
            }
            if (application.isOfferExpired(now)) {
                return ValidationResult.fail("This offer has already expired.");
            }
        }

        if (AppConstants.STATUS_OFFER_EXPIRED.equals(toStatus)) {
            if (application.offer == null || application.offer.expiresAt == null
                    || !application.isOfferExpired(now)) {
                return ValidationResult.fail("Offer has not passed its expiration date yet.");
            }
        }

        if (AppConstants.STATUS_HIRED.equals(fromStatus)
                && AppConstants.STATUS_WITHDRAWN.equals(toStatus)) {
            Date effectiveStart = application.startDate != null
                    ? application.startDate
                    : (application.offer != null ? application.offer.startDate : null);
            if (effectiveStart != null && !now.before(effectiveStart)) {
                return ValidationResult.fail(
                        "Cannot back out as pre-start withdrawal once the start date has arrived; use Resign instead.");
            }
        }

        return ValidationResult.ok();
    }

    /**
     * Maps an application to one of the four conflict tiers.
     * Offers past their {@code expiresAt} immediately return {@link AppConstants#CONFLICT_TIER_NONE},
     * even before {@code OFFER_EXPIRED} is written.
     */
    @NonNull
    public static String getConflictTier(
            @Nullable Application application,
            @Nullable Date referenceTime) {
        if (application == null || application.status == null) {
            return AppConstants.CONFLICT_TIER_NONE;
        }
        String status = application.status;
        if (AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                || AppConstants.STATUS_HIRED.equals(status)
                || AppConstants.STATUS_ACTIVE.equals(status)) {
            return AppConstants.CONFLICT_TIER_COMMITTED;
        }
        if (AppConstants.STATUS_OFFERED.equals(status)) {
            return application.isOfferExpired(referenceTime)
                    ? AppConstants.CONFLICT_TIER_NONE
                    : AppConstants.CONFLICT_TIER_OPEN_OFFER;
        }
        if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                || AppConstants.STATUS_INTERVIEW_DONE.equals(status)) {
            return AppConstants.CONFLICT_TIER_INTERVIEW_STAGE;
        }
        if (AppConstants.STATUS_PENDING.equals(status)
                || AppConstants.STATUS_UNDER_REVIEW.equals(status)
                || AppConstants.STATUS_SHORTLISTED.equals(status)
                || AppConstants.STATUS_ON_HOLD.equals(status)) {
            return AppConstants.CONFLICT_TIER_PENDING;
        }
        return AppConstants.CONFLICT_TIER_NONE;
    }
}
