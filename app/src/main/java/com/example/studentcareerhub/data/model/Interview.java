package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.List;

/**
 * Interview round stored under {@code /applications/{id}/interviews}.
 */
public class Interview {
    @DocumentId
    public String interviewId;
    public int roundNumber = 1;
    public String mode;             // FACE_TO_FACE, ONLINE, PHONE
    public String locationOrLink;
    public String contactPerson;
    public String whatToBring;
    public List<Date> proposedSlots;
    public Date selectedSlot;
    public String status;           // PROPOSED, CONFIRMED, RESCHEDULE_REQUESTED, COMPLETED, CANCELLED, NO_SHOW
    public String privateEmployerFeedback;
    @ServerTimestamp
    public Date createdAt;

    public Interview() {}
}
