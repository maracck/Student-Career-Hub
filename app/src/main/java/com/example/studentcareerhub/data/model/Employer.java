package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;

public class Employer {
    @DocumentId
    public String uid;
    public String businessName;
    public String logoUrl;
    public String photoBase64;
    public String contactPersonName;
    public String contactPersonRole;
    public String address;
    public boolean isVerified;
    public boolean pendingVerification;
    public String contactNumber;
    public String evidenceUrl;

    public Employer() {}
}
