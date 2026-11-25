package com.example.studentcareerhub.data.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Room entity for locally saved/bookmarked jobs.
 */
@Entity(tableName = "saved_jobs")
public class JobEntity {

    @PrimaryKey
    @NonNull
    public String jobId;

    public String title;
    public String description;
    public double salary;
    public String scheduleText;
    public String location;
    public String category;
    public String employerId;
    public String employerName;
    public boolean isVerified;
    public String status;
    public long createdAtMillis;
    public double latitude;
    public double longitude;

    public JobEntity() {}
}
