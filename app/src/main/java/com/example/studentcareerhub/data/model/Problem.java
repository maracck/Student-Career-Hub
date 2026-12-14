package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

public class Problem {
    @DocumentId
    public String problemId;
    public String reporterId;
    public String reporterRole;
    public String applicationId;             // optional
    public String jobId;                     // optional
    public String applicationStatusSnapshot; // optional
    public String category;
    public String status = AppConstants.TICKET_STATUS_OPEN;
    @ServerTimestamp
    public Date createdAt;
    public Date updatedAt;

    public Problem() {}
}
