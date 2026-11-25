package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class Application {
    @DocumentId
    public String applicationId;
    public String jobId;
    public String jobTitle;         // denormalised for display
    public String employerName;     // denormalised for display
    public String studentId;
    public String employerId;
    public String status;           // "PENDING","VIEWED","ACCEPTED","REJECTED"
    @ServerTimestamp
    public Date appliedAt;
    public Date interviewDate;

    public Application() {}
}
