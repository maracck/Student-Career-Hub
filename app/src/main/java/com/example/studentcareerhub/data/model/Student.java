package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import java.util.List;

public class Student {
    @DocumentId
    public String uid;
    public String school;
    public String course;
    public String yearLevel;
    public List<String> skills;
    public List<String> scheduleAvailable;
    public String resumeUrl;

    public Student() {}
}
