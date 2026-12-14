package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

public class Report {
    @DocumentId
    public String reportId;
    public String reporterId;
    public String reporterRole;
    public String targetType;   // JOB, EMPLOYER, STUDENT, CONVERSATION
    public String targetId;
    public String attachmentId; // optional conversationId or file reference
    public String category;
    public String details;
    public String status = AppConstants.TICKET_STATUS_OPEN;
    public String outcome;
    public String actionTaken;
    public String resolvedBy;
    public Date resolvedAt;
    @ServerTimestamp
    public Date createdAt;

    public Report() {}
}
