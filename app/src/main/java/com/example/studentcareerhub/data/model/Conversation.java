package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;
import java.util.List;
import java.util.Map;

public class Conversation {
    @DocumentId
    public String conversationId;
    public List<String> participants;        // [studentId, employerId]
    public Map<String, String> participantNames; // uid -> display name
    public String jobId;
    public String jobTitle;
    public String applicationId; // optional link to the originating application
    public String lastMessage;
    @ServerTimestamp
    public Date lastTimestamp;

    public Conversation() {}

    /** Returns the name of the other party given the current user's uid. */
    public String getOtherPartyName(String currentUid) {
        if (participants == null || participantNames == null || currentUid == null) return null;
        for (String uid : participants) {
            if (!uid.equals(currentUid)) {
                return participantNames.get(uid);
            }
        }
        return null;
    }
}
