package com.example.studentcareerhub.ui.support;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.data.model.ProblemMessage;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

/**
 * View-model wrapper around {@link ProblemMessage} that also reads Track P's optional
 * attachment metadata ({@code attachmentRef} and {@code attachmentName}) from Firestore.
 */
public class ProblemMessageItem {

    public String messageId;
    public String senderId;
    public String senderRole;
    public String senderName;
    public String text;
    public String attachmentRef;
    public String attachmentName;
    public Date createdAt;

    public ProblemMessageItem() {}

    @NonNull
    public static ProblemMessageItem fromSnapshot(@NonNull DocumentSnapshot snapshot) {
        ProblemMessage problemMessage = snapshot.toObject(ProblemMessage.class);
        ProblemMessageItem item = new ProblemMessageItem();
        item.messageId = snapshot.getId();
        if (problemMessage != null) {
            item.senderId = problemMessage.senderId;
            item.senderRole = problemMessage.senderRole;
            item.senderName = problemMessage.senderName;
            item.text = problemMessage.text;
            item.createdAt = problemMessage.createdAt;
        }
        item.attachmentRef = snapshot.getString("attachmentRef");
        item.attachmentName = snapshot.getString("attachmentName");
        return item;
    }
}
