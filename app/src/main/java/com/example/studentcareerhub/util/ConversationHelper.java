package com.example.studentcareerhub.util;

import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Helper to auto-create or retrieve a conversation when an employer changes status
 * to VIEWED or ACCEPTED.
 */
public class ConversationHelper {

    public interface OnConversationReadyCallback {
        void onReady(String conversationId);
        void onError(Exception e);
    }

    /**
     * Finds an existing conversation or creates one for the (studentId, employerId, jobId) triple.
     */
    public static void getOrCreateConversation(
            String studentId, String studentName,
            String employerId, String employerName,
            String jobId, String jobTitle,
            OnConversationReadyCallback callback) {

        FirestoreHelper fs = FirestoreHelper.getInstance();

        fs.conversationsCol()
                .whereEqualTo("jobId", jobId)
                .whereArrayContains("participants", studentId)
                .get()
                .addOnSuccessListener(query -> {
                    // Check if any doc also has employerId in participants
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        Conversation conv = doc.toObject(Conversation.class);
                        if (conv != null && conv.participants != null
                                && conv.participants.contains(employerId)) {
                            callback.onReady(doc.getId());
                            return;
                        }
                    }

                    // Create new conversation
                    Map<String, String> participantNames = new HashMap<>();
                    participantNames.put(studentId, studentName != null ? studentName : "Student");
                    participantNames.put(employerId, employerName != null ? employerName : "Employer");

                    Map<String, Object> conv = new HashMap<>();
                    conv.put("participants", Arrays.asList(studentId, employerId));
                    conv.put("participantNames", participantNames);
                    conv.put("jobId", jobId);
                    conv.put("jobTitle", jobTitle);
                    conv.put("lastMessage", "");
                    conv.put("lastTimestamp", new Date());

                    fs.conversationsCol().add(conv)
                            .addOnSuccessListener(ref -> callback.onReady(ref.getId()))
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }
}
