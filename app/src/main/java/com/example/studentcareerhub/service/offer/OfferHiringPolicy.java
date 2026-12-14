package com.example.studentcareerhub.service.offer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java Track G policy and validation engine for written offers, slot caps,
 * acceptance conflict/safeguard gates, confirmation records, and post-hire lifecycle rules.
 */
public final class OfferHiringPolicy {

    private static final long MILLIS_PER_DAY = 24L * 60L * 60L * 1000L;

    private OfferHiringPolicy() {}

    public static final class ValidationOutcome {
        public final boolean valid;
        @Nullable public final String errorMessage;

        private ValidationOutcome(boolean valid, @Nullable String errorMessage) {
            this.valid = valid;
            this.errorMessage = errorMessage;
        }

        public static ValidationOutcome ok() {
            return new ValidationOutcome(true, null);
        }

        public static ValidationOutcome fail(@NonNull String errorMessage) {
            return new ValidationOutcome(false, errorMessage);
        }
    }

    public static final class SlotCapResult {
        public final boolean allowed;
        public final int slotsNeeded;
        public final int occupiedCount;
        @NonNull public final List<Application> expiredOffersToClose;
        @Nullable public final String blockMessage;

        private SlotCapResult(
                boolean allowed,
                int slotsNeeded,
                int occupiedCount,
                @NonNull List<Application> expiredOffersToClose,
                @Nullable String blockMessage) {
            this.allowed = allowed;
            this.slotsNeeded = slotsNeeded;
            this.occupiedCount = occupiedCount;
            this.expiredOffersToClose = Collections.unmodifiableList(new ArrayList<>(expiredOffersToClose));
            this.blockMessage = blockMessage;
        }
    }

    public static final class AcceptanceGateOutcome {
        public final boolean blocked;
        @NonNull public final List<String> blockingReasons;
        @NonNull public final List<String> softNotices;
        public final boolean showEditSchedule;
        @NonNull public final List<String> conflictingOpenOfferIds;
        public final boolean showDeclineOtherOffer;
        public final boolean showDeclineThisOffer;
        public final boolean showReportProblem;

        private AcceptanceGateOutcome(
                boolean blocked,
                @NonNull List<String> blockingReasons,
                @NonNull List<String> softNotices,
                boolean showEditSchedule,
                @NonNull List<String> conflictingOpenOfferIds,
                boolean showDeclineOtherOffer,
                boolean showDeclineThisOffer,
                boolean showReportProblem) {
            this.blocked = blocked;
            this.blockingReasons = Collections.unmodifiableList(new ArrayList<>(blockingReasons));
            this.softNotices = Collections.unmodifiableList(new ArrayList<>(softNotices));
            this.showEditSchedule = showEditSchedule;
            this.conflictingOpenOfferIds = Collections.unmodifiableList(new ArrayList<>(conflictingOpenOfferIds));
            this.showDeclineOtherOffer = showDeclineOtherOffer;
            this.showDeclineThisOffer = showDeclineThisOffer;
            this.showReportProblem = showReportProblem;
        }
    }

    // ── Offer draft validation & expiry ──

    public static boolean isValidExpiryDays(int expiryDays) {
        return expiryDays >= 1 && expiryDays <= AppConstants.OFFER_MAX_EXPIRY_DAYS;
    }

    @NonNull
    public static Date computeExpiryDate(@Nullable Date now, int expiryDays) {
        Date baseTime = now != null ? now : new Date();
        return new Date(baseTime.getTime() + (long) expiryDays * MILLIS_PER_DAY);
    }

    public static double computeWeeklyHours(
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime) {
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(workDays);
        Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(startTime);
        Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(endTime);
        if (normalizedDays.isEmpty() || startMinute == null || endMinute == null) {
            return 0;
        }
        int shiftMinutes = ScheduleTimeUtil.shiftLengthMinutes(startMinute, endMinute);
        double hours = (shiftMinutes / 60.0) * normalizedDays.size();
        return Math.round(hours * 10.0) / 10.0;
    }

    @NonNull
    public static ValidationOutcome validateOfferDraft(
            @Nullable Application.Offer offerTerms,
            int expiryDays) {
        if (offerTerms == null) {
            return ValidationOutcome.fail("Offer terms are required.");
        }
        if (isBlank(offerTerms.position)) {
            return ValidationOutcome.fail("Position title is required.");
        }
        if (offerTerms.payType == null || !AppConstants.PAY_TYPES.contains(offerTerms.payType)) {
            return ValidationOutcome.fail("Select a valid pay type (Hourly, Daily, or Monthly).");
        }
        if (offerTerms.payRate <= 0) {
            return ValidationOutcome.fail("Pay rate must be greater than zero.");
        }
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(offerTerms.workDays);
        if (normalizedDays.isEmpty()) {
            return ValidationOutcome.fail("Select at least one work day.");
        }
        Integer startMinute = ScheduleTimeUtil.parseMinutesOfDay(offerTerms.startTime);
        Integer endMinute = ScheduleTimeUtil.parseMinutesOfDay(offerTerms.endTime);
        if (startMinute == null || endMinute == null) {
            return ValidationOutcome.fail("Select both shift start and end times.");
        }
        if (offerTerms.hoursPerWeek <= 0) {
            return ValidationOutcome.fail("Weekly hours must be greater than zero.");
        }
        if (isBlank(offerTerms.responsibilities)) {
            return ValidationOutcome.fail("Responsibilities are required.");
        }
        if (isBlank(offerTerms.workplaceAddress)) {
            return ValidationOutcome.fail("Workplace address is required.");
        }
        if (offerTerms.startDate == null) {
            return ValidationOutcome.fail("A start date is required.");
        }
        if (!isValidExpiryDays(expiryDays)) {
            return ValidationOutcome.fail(String.format(Locale.US,
                    "Offer expiry must be between 1 and %d days.",
                    AppConstants.OFFER_MAX_EXPIRY_DAYS));
        }
        return ValidationOutcome.ok();
    }

    // ── Offer slot cap ──

    /**
     * Evaluates whether the employer may send another offer for {@code job}.
     * Counts open unexpired {@code OFFERED} + {@code OFFER_ACCEPTED} + {@code HIRED} + {@code ACTIVE}
     * applications against {@code slotsNeeded}. Expired {@code OFFERED} applications are ignored and
     * returned in {@link SlotCapResult#expiredOffersToClose} for lazy closure.
     */
    @NonNull
    public static SlotCapResult evaluateOfferSlotCap(
            @Nullable Job job,
            @Nullable List<Application> jobApplications,
            @Nullable String excludeApplicationId,
            @Nullable Date referenceTime) {
        Date now = referenceTime != null ? referenceTime : new Date();
        int slotsNeeded = (job != null && job.slotsNeeded > 0) ? job.slotsNeeded : 1;
        int occupiedCount = 0;
        List<Application> expiredOffersToClose = new ArrayList<>();

        if (jobApplications != null) {
            for (Application application : jobApplications) {
                if (application == null || application.status == null) continue;
                String status = application.status;

                if (AppConstants.STATUS_OFFERED.equals(status) && application.isOfferExpired(now)) {
                    expiredOffersToClose.add(application);
                    continue;
                }

                if (excludeApplicationId != null && excludeApplicationId.equals(application.applicationId)) {
                    continue;
                }

                if (AppConstants.STATUS_OFFERED.equals(status)
                        || AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                        || AppConstants.STATUS_HIRED.equals(status)
                        || AppConstants.STATUS_ACTIVE.equals(status)) {
                    occupiedCount++;
                }
            }
        }

        boolean allowed = occupiedCount < slotsNeeded;
        String blockMessage = allowed
                ? null
                : String.format(Locale.US,
                        "Offer limit reached (%d of %d slots already covered by open offers, accepted offers, or hires). Rescind an offer, wait for one to expire, or reopen a slot first.",
                        occupiedCount, slotsNeeded);

        return new SlotCapResult(allowed, slotsNeeded, occupiedCount, expiredOffersToClose, blockMessage);
    }

    // ── Acceptance gate ──

    @NonNull
    public static AcceptanceGateOutcome evaluateAcceptanceGate(
            @NonNull ScheduleConflictChecker.Result conflictResult,
            @NonNull MinorSafeguardChecker.SafeguardResult safeguardResult) {
        List<String> blockingReasons = new ArrayList<>();
        for (ScheduleConflictChecker.Conflict conflict : conflictResult.withSeverity(ScheduleConflictChecker.Severity.BLOCK)) {
            blockingReasons.add(conflict.message);
        }
        blockingReasons.addAll(safeguardResult.blockReasons);

        List<String> softNotices = new ArrayList<>();
        for (ScheduleConflictChecker.Conflict conflict : conflictResult.withSeverity(ScheduleConflictChecker.Severity.NOTICE)) {
            softNotices.add(conflict.message);
        }
        for (ScheduleConflictChecker.Conflict conflict : conflictResult.withSeverity(ScheduleConflictChecker.Severity.WARNING)) {
            softNotices.add(conflict.message);
        }
        if (conflictResult.weeklyHoursWarning != null) {
            softNotices.add(conflictResult.weeklyHoursWarning);
        }
        if (conflictResult.incompleteScheduleNotice != null) {
            softNotices.add(conflictResult.incompleteScheduleNotice);
        }
        softNotices.addAll(safeguardResult.notices);

        boolean blocked = conflictResult.isAcceptanceBlocked() || !safeguardResult.allowed;
        boolean showEditSchedule = blocked && conflictResult.hasClassConflict();
        List<String> conflictingOpenOfferIds = blocked
                ? conflictResult.conflictingOpenOfferApplicationIds()
                : Collections.emptyList();
        boolean showDeclineOtherOffer = blocked && !conflictingOpenOfferIds.isEmpty();

        return new AcceptanceGateOutcome(
                blocked,
                blockingReasons,
                softNotices,
                showEditSchedule,
                conflictingOpenOfferIds,
                showDeclineOtherOffer,
                blocked,
                blocked);
    }

    // ── Confirmation record ──

    @NonNull
    public static Application.Offer buildConfirmedOfferRecord(
            @NonNull Application application,
            @NonNull Date employerConfirmedAt) {
        Application.Offer sourceOffer = application.offer;
        Application.Offer confirmedRecord = new Application.Offer();
        if (sourceOffer != null) {
            confirmedRecord.position = sourceOffer.position;
            confirmedRecord.payType = sourceOffer.payType;
            confirmedRecord.payRate = sourceOffer.payRate;
            confirmedRecord.workDays = sourceOffer.workDays != null
                    ? new ArrayList<>(sourceOffer.workDays) : new ArrayList<>();
            confirmedRecord.startTime = sourceOffer.startTime;
            confirmedRecord.endTime = sourceOffer.endTime;
            confirmedRecord.hoursPerWeek = sourceOffer.hoursPerWeek;
            confirmedRecord.responsibilities = sourceOffer.responsibilities;
            confirmedRecord.workplaceAddress = sourceOffer.workplaceAddress;
            confirmedRecord.startDate = sourceOffer.startDate;
            confirmedRecord.expiresAt = sourceOffer.expiresAt;
            confirmedRecord.offeredAt = sourceOffer.offeredAt;
            confirmedRecord.studentAcceptedAt = sourceOffer.studentAcceptedAt;
        } else {
            confirmedRecord.position = application.jobTitle;
            confirmedRecord.workDays = application.workDays != null
                    ? new ArrayList<>(application.workDays) : new ArrayList<>();
            confirmedRecord.startTime = application.startTime;
            confirmedRecord.endTime = application.endTime;
            confirmedRecord.hoursPerWeek = application.hoursPerWeek;
            confirmedRecord.startDate = application.startDate;
        }
        confirmedRecord.employerConfirmedAt = employerConfirmedAt;
        confirmedRecord.changeRequestNote = null;
        return confirmedRecord;
    }

    // ── Post-hire lifecycle rules ──

    @Nullable
    public static Date effectiveStartDate(@Nullable Application application) {
        if (application == null) return null;
        if (application.startDate != null) return application.startDate;
        if (application.confirmedOfferRecord != null && application.confirmedOfferRecord.startDate != null) {
            return application.confirmedOfferRecord.startDate;
        }
        if (application.offer != null && application.offer.startDate != null) {
            return application.offer.startDate;
        }
        return null;
    }

    @Nullable
    public static Date effectiveEndDate(@Nullable Application application, @Nullable Job job) {
        if (job != null && job.endDate != null) return job.endDate;
        return application != null ? application.endDate : null;
    }

    public static boolean canBackOutBeforeStart(
            @Nullable Application application,
            @Nullable Date referenceTime) {
        if (application == null || !AppConstants.STATUS_HIRED.equals(application.status)) {
            return false;
        }
        Date now = referenceTime != null ? referenceTime : new Date();
        Date effectiveStart = effectiveStartDate(application);
        return effectiveStart == null || now.before(effectiveStart);
    }

    public static boolean shouldAutoStartHire(
            @Nullable Application application,
            @Nullable Date referenceTime) {
        if (application == null || !AppConstants.STATUS_HIRED.equals(application.status)) {
            return false;
        }
        Date effectiveStart = effectiveStartDate(application);
        if (effectiveStart == null) return false;
        Date now = referenceTime != null ? referenceTime : new Date();
        return ScheduleTimeUtil.startOfDayMillis(effectiveStart) <= now.getTime();
    }

    public static boolean shouldAutoCompleteContract(
            @Nullable Application application,
            @Nullable Job job,
            @Nullable Date referenceTime) {
        if (application == null || !AppConstants.STATUS_ACTIVE.equals(application.status)) {
            return false;
        }
        Date effectiveEnd = effectiveEndDate(application, job);
        if (effectiveEnd == null) return false;
        Date now = referenceTime != null ? referenceTime : new Date();
        return ScheduleTimeUtil.endOfDayMillis(effectiveEnd) < now.getTime();
    }

    public static boolean canReopenSlotForEndedApplication(@Nullable Application application) {
        if (application == null || !AppConstants.STATUS_ENDED.equals(application.status)) {
            return false;
        }
        if (application.slotReopenedAt != null) {
            return false;
        }
        if (isBlank(application.endReason)) {
            return false;
        }
        String normalizedReason = application.endReason.trim().toUpperCase(Locale.US);
        if (normalizedReason.startsWith(AppConstants.END_REASON_CONTRACT_COMPLETED)
                || normalizedReason.contains("CONTRACT COMPLETED")
                || normalizedReason.contains("CONTRACT_COMPLETED")) {
            return false;
        }
        return true;
    }

    public static boolean hasOfferConfirmationRecord(@Nullable Application application) {
        return application != null && application.confirmedOfferRecord != null;
    }

    // ── Display formatting helpers ──

    @NonNull
    public static String formatPay(@Nullable String payType, double payRate) {
        NumberFormat currencyFormat = NumberFormat.getNumberInstance(Locale.US);
        currencyFormat.setMaximumFractionDigits(payRate % 1.0 == 0 ? 0 : 2);
        currencyFormat.setMinimumFractionDigits(0);
        String amountText = "₱" + currencyFormat.format(payRate);
        if (AppConstants.PAY_TYPE_HOURLY.equals(payType)) return amountText + " / hour";
        if (AppConstants.PAY_TYPE_DAILY.equals(payType)) return amountText + " / day";
        if (AppConstants.PAY_TYPE_MONTHLY.equals(payType)) return amountText + " / month";
        return amountText;
    }

    @NonNull
    public static String formatScheduleSummary(
            @Nullable List<String> workDays,
            @Nullable String startTime,
            @Nullable String endTime,
            double hoursPerWeek) {
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(workDays);
        String daysText = normalizedDays.isEmpty() ? "Schedule TBD" : ScheduleTimeUtil.joinDays(normalizedDays);
        String timeRange = ScheduleTimeUtil.formatDisplayRange(startTime, endTime);
        StringBuilder summary = new StringBuilder(daysText);
        if (!timeRange.isEmpty()) {
            summary.append(" · ").append(timeRange);
        }
        if (hoursPerWeek > 0) {
            String hoursText = Math.abs(hoursPerWeek - Math.round(hoursPerWeek)) < 0.05
                    ? String.valueOf(Math.round(hoursPerWeek))
                    : String.format(Locale.US, "%.1f", hoursPerWeek);
            summary.append(" (").append(hoursText).append(" hrs/wk)");
        }
        return summary.toString();
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
