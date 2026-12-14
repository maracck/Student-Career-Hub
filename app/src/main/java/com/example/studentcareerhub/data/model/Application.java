package com.example.studentcareerhub.data.model;

import androidx.annotation.Nullable;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

public class Application {
    @DocumentId
    public String applicationId;
    public String jobId;
    public String jobTitle;         // denormalised for display
    public String employerName;     // denormalised for display
    public String studentId;
    public String employerId;
    public String status;           // See AppConstants.STATUS_*
    @ServerTimestamp
    public Date appliedAt;
    public Date interviewDate;

    // ── Lifecycle timestamps & reasons ──
    public Date viewedAt;
    public String rejectionReason;
    public String withdrawReason;
    public String closeReason;      // used for OFFER_RESCINDED, HIRE_CANCELLED, JOB_CLOSED
    public String endReason;        // used for ENDED
    public Date hiredAt;
    public Date startedAt;
    public Date endedAt;
    public Date resignationEffectiveDate;
    public Date slotReopenedAt;

    // ── Application content (Track B) ──
    public String coverLetter;
    public String availability;
    public Double expectedRate;
    public String contactNumber;
    public String resumeUrl;
    public Date consentAcceptedAt;
    public Map<String, String> screeningAnswers;

    // ── Offer & confirmed record (Track G) ──
    public Offer offer;
    public Offer confirmedOfferRecord;

    // ── Schedule snapshot copied from the Job at apply time ──
    public List<String> workDays;
    public String startTime;
    public String endTime;
    public Date startDate;
    public Date endDate;
    public double hoursPerWeek;

    public Application() {}

    /**
     * Copies the job's schedule snapshot fields onto this application at apply time so
     * conflict checking does not require re-reading every job document.
     */
    public void copyScheduleSnapshotFrom(@Nullable Job job) {
        if (job == null) return;
        this.workDays = job.workDays != null ? new ArrayList<>(job.workDays) : new ArrayList<>();
        this.startTime = job.startTime;
        this.endTime = job.endTime;
        this.startDate = job.startDate;
        this.endDate = job.endDate;
        this.hoursPerWeek = job.hoursPerWeek;
    }

    /**
     * Returns true if this application currently has an offer whose required {@code expiresAt}
     * timestamp is at or before {@code referenceTime}.
     */
    public boolean isOfferExpired(@Nullable Date referenceTime) {
        if (offer == null || offer.expiresAt == null) {
            return false;
        }
        Date now = referenceTime != null ? referenceTime : new Date();
        return !offer.expiresAt.after(now);
    }

    public static class Offer {
        public String position;
        public String payType;
        public double payRate;
        public List<String> workDays;
        public String startTime;
        public String endTime;
        public double hoursPerWeek;
        public String responsibilities;
        public String workplaceAddress;
        public Date startDate;
        public Date expiresAt;          // required
        public Date offeredAt;
        public Date studentAcceptedAt;
        public Date employerConfirmedAt;
        public String changeRequestNote;

        public Offer() {}
    }
}
