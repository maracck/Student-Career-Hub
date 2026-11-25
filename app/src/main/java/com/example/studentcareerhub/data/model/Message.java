package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class Message {
    @DocumentId
    public String messageId;
    public String conversationId;
    public String senderId;
    public String senderName;
    public String text;
    public boolean read;
    @ServerTimestamp
    public Date timestamp;

    public Message() {}
}
