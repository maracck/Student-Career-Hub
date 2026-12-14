package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

public class ProblemMessage {
    @DocumentId
    public String messageId;
    public String senderId;
    public String senderRole;
    public String senderName;
    public String text;
    @ServerTimestamp
    public Date createdAt;

    public ProblemMessage() {}
}
