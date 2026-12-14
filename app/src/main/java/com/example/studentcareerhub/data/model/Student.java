package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.DocumentId;

import java.util.Date;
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

    // ── Stage 0 extended student fields ──
    public Date birthDate;          // required at registration; locked once isVerified == true
    public String mobileNumber;
    public List<ScheduleBlock> classSchedule;
    public List<ScheduleBlock> availability;
    public int maxHoursPerWeek;
    public String schoolIdRef;      // firestore://verificationDocs/{uid}/files/{fileId}
    public boolean isVerified;
    public String verificationStatus = AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED;
    public String verificationRejectedReason;

    public Student() {}

    public static class ScheduleBlock {
        public String dayOfWeek;    // e.g. "MON", "TUE", ...
        public String startTime;    // HH:mm
        public String endTime;      // HH:mm
        public String label;        // optional class or slot label

        public ScheduleBlock() {}

        public ScheduleBlock(String dayOfWeek, String startTime, String endTime, String label) {
            this.dayOfWeek = dayOfWeek;
            this.startTime = startTime;
            this.endTime = endTime;
            this.label = label;
        }
    }
}
