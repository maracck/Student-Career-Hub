package com.example.studentcareerhub.ui.support;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.data.model.ProblemMessage;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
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
        ProblemMessage problemMessage = FirestoreHelper.safeToObject(snapshot, ProblemMessage.class);
        ProblemMessageItem item = new ProblemMessageItem();
        item.messageId = snapshot.getId();
        if (problemMessage != null) {
            item.senderId = problemMessage.senderId;
            item.senderRole = problemMessage.senderRole;
            item.senderName = problemMessage.senderName;
            item.text = problemMessage.text;
            item.createdAt = problemMessage.createdAt;
        } else {
            item.senderId = FirestoreHelper.safeGetString(snapshot, "senderId");
            item.senderRole = FirestoreHelper.safeGetString(snapshot, "senderRole");
            item.senderName = FirestoreHelper.safeGetString(snapshot, "senderName");
            item.text = FirestoreHelper.safeGetString(snapshot, "text");
            item.createdAt = FirestoreHelper.safeGetDate(snapshot, "createdAt");
        }
        item.attachmentRef = FirestoreHelper.safeGetString(snapshot, "attachmentRef");
        item.attachmentName = FirestoreHelper.safeGetString(snapshot, "attachmentName");
        return item;
    }
}
