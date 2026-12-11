package com.example.studentcareerhub.data;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class AppConstants {
    private AppConstants() {}

    // ── Job Categories ──
    public static final List<String> JOB_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            "Food & Beverage",
            "Retail / Sales",
            "Tutoring / Education",
            "Delivery / Logistics",
            "Admin / Office Work",
            "Agriculture",
            "Construction / Labor",
            "Freelance / Online",
            "Events / Promotions",
            "Other"
    ));

    // ── Schedule Tags ──
    public static final List<String> SCHEDULE_TAGS = Collections.unmodifiableList(Arrays.asList(
            "MWF Morning",
            "MWF Afternoon",
            "MWF Evening",
            "TTh Morning",
            "TTh Afternoon",
            "TTh Evening",
            "Saturday",
            "Sunday",
            "Weekdays (Flexible)",
            "Weekends (Flexible)"
    ));

    // ── Predefined Schools (Camarines Norte + Other) ──
    public static final String SCHOOL_OTHER = "Other (type your own)";
    public static final List<String> SCHOOLS = Collections.unmodifiableList(Arrays.asList(
            "Camarines Norte State College (CNSC)",
            "Mabini Colleges",
            "La Consolacion College of Daet",
            "Our Lady of Lourdes College Foundation",
            "STI College Daet",
            "AMA Computer Learning Center (ACLC) Daet",
            "Jose Panganiban National High School / Senior High",
            "Vinzons Pilot High School / Senior High",
            SCHOOL_OTHER
    ));

    // ── Employer Contact Roles ──
    public static final List<String> EMPLOYER_ROLES = Collections.unmodifiableList(Arrays.asList(
            "Owner",
            "Manager",
            "HR",
            "Staff",
            "Other"
    ));

    // ── Predefined Courses / Programs ──
    public static final List<String> COURSES = Collections.unmodifiableList(Arrays.asList(
            "BS Computer Science",
            "BS Information Technology",
            "BS Accountancy",
            "BS Business Administration",
            "BS Hospitality Management",
            "BS Tourism Management",
            "BS Education",
            "BS Civil Engineering",
            "BS Electrical Engineering",
            "BS Nursing",
            "BS Agriculture",
            "BS Criminology",
            "BA Communication"
    ));

    // ── Predefined Common Skills ──
    public static final List<String> COMMON_SKILLS = Collections.unmodifiableList(Arrays.asList(
            "Customer Service",
            "Cashier / POS",
            "Food Preparation",
            "Barista / Beverage",
            "Microsoft Office",
            "Data Entry",
            "Social Media",
            "Graphic Design",
            "Tutoring",
            "Delivery / Driving",
            "Sales / Marketing",
            "Bookkeeping",
            "Event Staffing",
            "Cleaning / Maintenance"
    ));

    // ── Application Status ──
    public static final String STATUS_PENDING  = "PENDING";
    public static final String STATUS_VIEWED   = "VIEWED";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_HIRED    = "HIRED";

    // ── Job Status ──
    public static final String JOB_ACTIVE = "ACTIVE";
    public static final String JOB_CLOSED = "CLOSED";

    // ── User Roles ──
    public static final String ROLE_STUDENT  = "STUDENT";
    public static final String ROLE_EMPLOYER = "EMPLOYER";
    public static final String ROLE_ADMIN    = "ADMIN";

    // ── Employer Verification Statuses ──
    public static final String VERIFICATION_UNVERIFIED = "UNVERIFIED";
    public static final String VERIFICATION_PENDING    = "PENDING";
    public static final String VERIFICATION_VERIFIED   = "VERIFIED";
    public static final String VERIFICATION_REJECTED   = "REJECTED";

    // ── Firestore Collections ──
    public static final String COL_USERS                = "users";
    public static final String COL_STUDENTS             = "students";
    public static final String COL_EMPLOYERS            = "employers";
    public static final String COL_JOBS                 = "jobs";
    public static final String COL_APPLICATIONS         = "applications";
    public static final String COL_CONVERSATIONS        = "conversations";
    public static final String COL_NOTIFICATIONS        = "notifications";
    public static final String COL_ADMIN_INVITES        = "adminInvites";
    public static final String COL_VERIFICATION_HISTORY = "verificationHistory";

    // ── Map Defaults (Daet, Camarines Norte) ──
    public static final double DEFAULT_LAT = 14.1122;
    public static final double DEFAULT_LNG = 122.9553;
    public static final double DEFAULT_MAP_ZOOM = 12.0;
    public static final double PICKER_MAP_ZOOM = 15.0;
    public static final double DETAIL_MAP_ZOOM = 16.0;
    public static final double DEFAULT_RADIUS_KM = 25.0;

    // ── SharedPreferences Keys ──
    public static final String PREF_NAME = "app_prefs";
    public static final String PREF_ONBOARDING_COMPLETE = "onboarding_complete";
    public static final String PREF_DARK_MODE = "dark_mode_enabled";
}
