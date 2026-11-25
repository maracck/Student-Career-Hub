package com.example.studentcareerhub.data.model;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;
import java.util.List;

@Entity(tableName = "jobs")
public class Job {
    @PrimaryKey
    @DocumentId
    public String jobId;
    public String title;
    public String description;
    public double salary;
    public String scheduleText;     // stored as comma-separated for Room
    public String location;
    public double latitude;
    public double longitude;
    public String category;
    public String employerId;
    public String employerName;     // denormalised for display
    public boolean isVerified;
    public String status;           // "ACTIVE" or "CLOSED"
    public boolean isSaved;         // local-only bookmark flag
    @ServerTimestamp
    public Date createdAt;

    public Job() {}

    // Helper — not stored in Room, built at display time from scheduleText
    public List<String> getScheduleList() {
        if (scheduleText == null || scheduleText.isEmpty()) return new java.util.ArrayList<>();
        return java.util.Arrays.asList(scheduleText.split(","));
    }
}
