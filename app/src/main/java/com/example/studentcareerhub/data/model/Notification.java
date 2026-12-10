package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class Notification {
    @DocumentId
    public String notificationId;
    public String userId;
    public String type;      // "STATUS_CHANGE" | "NEW_MESSAGE" | "NEW_JOB"
    public String title;
    public String body;
    public boolean read;
    @ServerTimestamp
    public Date createdAt;

    public Notification() {}
}
