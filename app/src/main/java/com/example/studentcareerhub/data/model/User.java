package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class User {
    @DocumentId
    public String uid;
    public String name;
    public String email;
    public String role;       // "STUDENT" or "EMPLOYER"
    public String photoUrl;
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
