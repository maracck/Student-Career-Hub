package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.List;
import java.util.Map;

public class Job {
    @DocumentId
    public String jobId;
    public String title;
    public String description;
    public double salary;
    public String scheduleText;     // stored as comma-separated for legacy UI & Room cache
    public String location;
    public double latitude;
    public double longitude;
    public String category;
    public String employerId;
    public String employerName;     // denormalised for display
    public boolean isVerified;
    public String status;           // legacy "ACTIVE" / "CLOSED"
    @Exclude
    public boolean isSaved;         // local-only bookmark flag
    @ServerTimestamp
    public Date createdAt;

    // ── Stage 0 extended job fields ──
    public String jobType;          // AppConstants.JOB_TYPE_*
    public String payType;          // AppConstants.PAY_TYPE_*
    public double payAmount;
    public String qualifications;
    public String responsibilities;
    public boolean schoolEndorsementRequired;
    public Date applicationDeadline;
    public Date startDate;
    public Date endDate;
    public List<String> workDays;   // e.g. ["MON", "WED", "FRI"]
    public String startTime;        // HH:mm (24h)
    public String endTime;          // HH:mm (24h)
    public double hoursPerWeek;
    public int minimumAge = AppConstants.MINIMUM_WORKING_AGE;
    public Integer maximumAge;      // optional, used for SPES jobs (30)
    public boolean isHazardous;
    public String region;           // used for minimum wage check
    public int slotsNeeded = 1;
    public int slotsFilled = 0;
    public String jobState;         // AppConstants.JOB_STATE_*
    public List<ScreeningQuestion> screeningQuestions;
    public String removedReason;
    public String rejectionReason;
    public boolean belowMinimumWageWarning;

    // ── Live job edit request (for ACTIVE / PAUSED jobs) ──
    public Map<String, Object> pendingEdit;
    public Date pendingEditSubmittedAt;
    public String editRejectedReason;

    public Job() {}

    // Helper — built at display time from scheduleText
    public List<String> getScheduleList() {
        if (scheduleText == null || scheduleText.isEmpty()) return new java.util.ArrayList<>();
        return java.util.Arrays.asList(scheduleText.split(","));
    }

    public static class ScreeningQuestion {
        public String questionId;
        public String questionText;
        public boolean required;
        public String knockoutExpectedAnswer; // optional expected answer; mismatch triggers SYSTEM reject

        public ScreeningQuestion() {}
    }
}
