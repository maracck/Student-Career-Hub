package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

public class User {
    public String uid;
    public String name;
    public String email;
    public String role;       // "STUDENT", "EMPLOYER", or "ADMIN"
    public String photoUrl;
    public String photoBase64;
    public String accountState = AppConstants.ACCOUNT_STATE_ACTIVE;
    public String suspendedReason;
    public String suspendedReportId;
    public boolean mfaEnabled;
    public boolean deletionRequested;
    public Date deletionRequestedAt;
    @ServerTimestamp
    public Date createdAt;

    public User() {}

    public User(String uid, String name, String email, String role, String photoUrl) {
        this.uid = uid;
        this.name = name;
        this.email = email;
        this.role = role;
        this.photoUrl = photoUrl;
    }
}
