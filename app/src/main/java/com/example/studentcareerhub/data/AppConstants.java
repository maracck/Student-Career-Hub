package com.example.studentcareerhub.data;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    // ── Application Statuses (Stage 0 Lifecycle) ──
    public static final String STATUS_PENDING             = "PENDING";
    public static final String STATUS_UNDER_REVIEW        = "UNDER_REVIEW";
    public static final String STATUS_SHORTLISTED         = "SHORTLISTED";
    public static final String STATUS_ON_HOLD             = "ON_HOLD";
    public static final String STATUS_INTERVIEW_SCHEDULED = "INTERVIEW_SCHEDULED";
    public static final String STATUS_INTERVIEW_DONE      = "INTERVIEW_DONE";
    public static final String STATUS_OFFERED             = "OFFERED";
    public static final String STATUS_OFFER_ACCEPTED      = "OFFER_ACCEPTED";
    public static final String STATUS_HIRED               = "HIRED";
    public static final String STATUS_ACTIVE              = "ACTIVE";
    public static final String STATUS_ENDED               = "ENDED";

    // Exits (final, cannot be reopened)
    public static final String STATUS_REJECTED            = "REJECTED";
    public static final String STATUS_WITHDRAWN           = "WITHDRAWN";
    public static final String STATUS_OFFER_DECLINED      = "OFFER_DECLINED";
    public static final String STATUS_OFFER_EXPIRED       = "OFFER_EXPIRED";
    public static final String STATUS_OFFER_RESCINDED     = "OFFER_RESCINDED";
    public static final String STATUS_HIRE_CANCELLED      = "HIRE_CANCELLED";
    public static final String STATUS_JOB_CLOSED          = "JOB_CLOSED";

    /**
     * @deprecated Legacy aliases retained only so unedited Stage 1 track files continue compiling
     * until their owning track updates them. Use {@link #STATUS_UNDER_REVIEW} and
     * {@link #STATUS_INTERVIEW_SCHEDULED}.
     */
    @Deprecated public static final String STATUS_VIEWED   = "VIEWED";
    @Deprecated public static final String STATUS_ACCEPTED = "ACCEPTED";

    public static final List<String> ALL_APPLICATION_STATUSES = Collections.unmodifiableList(Arrays.asList(
            STATUS_PENDING,
            STATUS_UNDER_REVIEW,
            STATUS_SHORTLISTED,
            STATUS_ON_HOLD,
            STATUS_INTERVIEW_SCHEDULED,
            STATUS_INTERVIEW_DONE,
            STATUS_OFFERED,
            STATUS_OFFER_ACCEPTED,
            STATUS_HIRED,
            STATUS_ACTIVE,
            STATUS_ENDED,
            STATUS_REJECTED,
            STATUS_WITHDRAWN,
            STATUS_OFFER_DECLINED,
            STATUS_OFFER_EXPIRED,
            STATUS_OFFER_RESCINDED,
            STATUS_HIRE_CANCELLED,
            STATUS_JOB_CLOSED
    ));

    public static final List<String> FINAL_APPLICATION_STATUSES = Collections.unmodifiableList(Arrays.asList(
            STATUS_ENDED,
            STATUS_REJECTED,
            STATUS_WITHDRAWN,
            STATUS_OFFER_DECLINED,
            STATUS_OFFER_EXPIRED,
            STATUS_OFFER_RESCINDED,
            STATUS_HIRE_CANCELLED,
            STATUS_JOB_CLOSED
    ));

    public static final List<String> REAPPLIABLE_EXIT_STATUSES = Collections.unmodifiableList(Arrays.asList(
            STATUS_REJECTED,
            STATUS_WITHDRAWN,
            STATUS_OFFER_DECLINED,
            STATUS_OFFER_EXPIRED,
            STATUS_OFFER_RESCINDED,
            STATUS_JOB_CLOSED
    ));

    public static String getStudentStatusLabel(String status) {
        if (status == null) return "Pending";
        switch (status) {
            case STATUS_PENDING:             return "Pending";
            case STATUS_UNDER_REVIEW:        return "Under review";
            case STATUS_VIEWED:              return "Under review";
            case STATUS_SHORTLISTED:         return "Shortlisted";
            case STATUS_ON_HOLD:             return "On hold";
            case STATUS_INTERVIEW_SCHEDULED: return "Interview";
            case STATUS_ACCEPTED:            return "Interview";
            case STATUS_INTERVIEW_DONE:      return "Interview done";
            case STATUS_OFFERED:             return "Offer received";
            case STATUS_OFFER_ACCEPTED:      return "Offer accepted";
            case STATUS_HIRED:               return "Hired";
            case STATUS_ACTIVE:              return "Working";
            case STATUS_ENDED:               return "Ended";
            case STATUS_REJECTED:            return "Rejected";
            case STATUS_WITHDRAWN:           return "Withdrawn";
            case STATUS_OFFER_DECLINED:      return "Offer declined";
            case STATUS_OFFER_EXPIRED:       return "Offer expired";
            case STATUS_OFFER_RESCINDED:     return "Offer rescinded";
            case STATUS_HIRE_CANCELLED:      return "Hire cancelled";
            case STATUS_JOB_CLOSED:          return "Job closed";
            default:                         return status;
        }
    }

    // ── Job Types ──
    public static final String JOB_TYPE_PART_TIME     = "PART_TIME";
    public static final String JOB_TYPE_OJT           = "OJT_INTERNSHIP";
    public static final String JOB_TYPE_SPES          = "SPES";
    public static final String JOB_TYPE_PROJECT_BASED = "PROJECT_BASED";

    public static final List<String> JOB_TYPES = Collections.unmodifiableList(Arrays.asList(
            JOB_TYPE_PART_TIME,
            JOB_TYPE_OJT,
            JOB_TYPE_SPES,
            JOB_TYPE_PROJECT_BASED
    ));

    // ── Pay Types ──
    public static final String PAY_TYPE_HOURLY  = "HOURLY";
    public static final String PAY_TYPE_DAILY   = "DAILY";
    public static final String PAY_TYPE_MONTHLY = "MONTHLY";

    public static final List<String> PAY_TYPES = Collections.unmodifiableList(Arrays.asList(
            PAY_TYPE_HOURLY,
            PAY_TYPE_DAILY,
            PAY_TYPE_MONTHLY
    ));

    // ── Job States ──
    public static final String JOB_STATE_DRAFT            = "DRAFT";
    public static final String JOB_STATE_PENDING_REVIEW   = "PENDING_REVIEW";
    public static final String JOB_STATE_ACTIVE           = "ACTIVE";
    public static final String JOB_STATE_PAUSED           = "PAUSED";
    public static final String JOB_STATE_FILLED           = "FILLED";
    public static final String JOB_STATE_CLOSED           = "CLOSED";
    public static final String JOB_STATE_REMOVED_BY_ADMIN = "REMOVED_BY_ADMIN";
    public static final String JOB_STATE_REJECTED         = "REJECTED";

    public static final List<String> JOB_STATES = Collections.unmodifiableList(Arrays.asList(
            JOB_STATE_DRAFT,
            JOB_STATE_PENDING_REVIEW,
            JOB_STATE_ACTIVE,
            JOB_STATE_PAUSED,
            JOB_STATE_FILLED,
            JOB_STATE_CLOSED,
            JOB_STATE_REMOVED_BY_ADMIN,
            JOB_STATE_REJECTED
    ));

    /**
     * @deprecated Legacy aliases retained for unedited Track C/D screens. Use {@link #JOB_STATE_ACTIVE}
     * and {@link #JOB_STATE_CLOSED}.
     */
    @Deprecated public static final String JOB_ACTIVE = "ACTIVE";
    @Deprecated public static final String JOB_CLOSED = "CLOSED";

    // ── User Roles & System Actor ──
    public static final String ROLE_STUDENT  = "STUDENT";
    public static final String ROLE_EMPLOYER = "EMPLOYER";
    public static final String ROLE_ADMIN    = "ADMIN";
    public static final String ACTOR_SYSTEM  = "SYSTEM";

    // ── Account States ──
    public static final String ACCOUNT_STATE_ACTIVE    = "ACTIVE";
    public static final String ACCOUNT_STATE_SUSPENDED = "SUSPENDED";

    // ── Employer Verification Statuses ──
    public static final String VERIFICATION_UNVERIFIED = "UNVERIFIED";
    public static final String VERIFICATION_PENDING    = "PENDING";
    public static final String VERIFICATION_VERIFIED   = "VERIFIED";
    public static final String VERIFICATION_REJECTED   = "REJECTED";

    // ── Student Verification States ──
    public static final String STUDENT_VERIFICATION_NOT_SUBMITTED = "NOT_SUBMITTED";
    public static final String STUDENT_VERIFICATION_PENDING       = "PENDING";
    public static final String STUDENT_VERIFICATION_APPROVED      = "APPROVED";
    public static final String STUDENT_VERIFICATION_REJECTED      = "REJECTED";

    // ── Conflict Tiers ──
    public static final String CONFLICT_TIER_COMMITTED       = "COMMITTED";
    public static final String CONFLICT_TIER_OPEN_OFFER      = "OPEN_OFFER";
    public static final String CONFLICT_TIER_INTERVIEW_STAGE = "INTERVIEW_STAGE";
    public static final String CONFLICT_TIER_PENDING         = "PENDING";
    public static final String CONFLICT_TIER_NONE            = "NONE";

    // ── Offer Expiry Limits ──
    public static final int OFFER_DEFAULT_EXPIRY_DAYS = 3;
    public static final int OFFER_MAX_EXPIRY_DAYS     = 14;

    // ── Rejection, Hire-Cancel & End Reasons ──
    public static final String REJECT_REASON_QUALIFICATION = "Did not meet a required qualification";
    public static final String REJECT_REASON_NO_SHOW       = "Did not attend the interview";

    public static final List<String> REJECTION_REASONS = Collections.unmodifiableList(Arrays.asList(
            REJECT_REASON_QUALIFICATION,
            "Schedule mismatch",
            "Position filled by another candidate",
            REJECT_REASON_NO_SHOW,
            "Insufficient availability",
            "Other"
    ));

    public static final List<String> HIRE_CANCEL_REASONS = Collections.unmodifiableList(Arrays.asList(
            "Failed pre-employment requirements",
            "Did not report on the first day",
            "Position cancelled",
            "Other"
    ));

    public static final String END_REASON_CONTRACT_COMPLETED = "CONTRACT_COMPLETED";
    public static final String END_REASON_RESIGNED           = "RESIGNED";
    public static final String END_REASON_TERMINATED         = "TERMINATED";
    public static final String END_REASON_ABANDONED_WORK     = "ABANDONED_WORK";

    public static final List<String> END_REASONS = Collections.unmodifiableList(Arrays.asList(
            END_REASON_CONTRACT_COMPLETED,
            END_REASON_RESIGNED,
            END_REASON_TERMINATED,
            END_REASON_ABANDONED_WORK
    ));

    // ── Report Target Types, Categories & Outcomes ──
    public static final String REPORT_TARGET_JOB          = "JOB";
    public static final String REPORT_TARGET_EMPLOYER     = "EMPLOYER";
    public static final String REPORT_TARGET_STUDENT      = "STUDENT";
    public static final String REPORT_TARGET_CONVERSATION = "CONVERSATION";

    public static final String REPORT_CAT_FAKE_JOB            = "FAKE_JOB_ADVERTISEMENT";
    public static final String REPORT_CAT_SUSPICIOUS_EMPLOYER = "SUSPICIOUS_EMPLOYER";
    public static final String REPORT_CAT_UNPAID_COMPENSATION = "UNPAID_COMPENSATION";
    public static final String REPORT_CAT_HARASSMENT          = "HARASSMENT";
    public static final String REPORT_CAT_MISLEADING_JOB      = "MISLEADING_JOB_DESCRIPTION";
    public static final String REPORT_CAT_FAKE_APPLICANT      = "FAKE_OR_ABUSIVE_APPLICANT";
    public static final String REPORT_CAT_OTHER               = "OTHER";

    public static final List<String> REPORT_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            "Fake job advertisement",
            "Suspicious employer",
            "Unpaid compensation",
            "Harassment",
            "Misleading job description",
            "Fake or abusive applicant",
            "Other"
    ));

    public static final String REPORT_OUTCOME_NO_VIOLATION      = "NO_VIOLATION";
    public static final String REPORT_OUTCOME_WARNING_ISSUED    = "WARNING_ISSUED";
    public static final String REPORT_OUTCOME_JOB_REMOVED       = "JOB_REMOVED";
    public static final String REPORT_OUTCOME_ACCOUNT_SUSPENDED = "ACCOUNT_SUSPENDED";
    public static final String REPORT_OUTCOME_DISMISSED         = "DISMISSED";

    public static final List<String> REPORT_OUTCOMES = Collections.unmodifiableList(Arrays.asList(
            REPORT_OUTCOME_NO_VIOLATION,
            REPORT_OUTCOME_WARNING_ISSUED,
            REPORT_OUTCOME_JOB_REMOVED,
            REPORT_OUTCOME_ACCOUNT_SUSPENDED,
            REPORT_OUTCOME_DISMISSED
    ));

    // ── Ticket Statuses & Problem Categories ──
    public static final String TICKET_STATUS_OPEN      = "OPEN";
    public static final String TICKET_STATUS_IN_REVIEW = "IN_REVIEW";
    public static final String TICKET_STATUS_RESOLVED  = "RESOLVED";

    public static final String PROBLEM_CAT_SCHEDULE_CONFLICT = "Schedule conflict";
    public static final String PROBLEM_CAT_APPEAL_SUSPENSION = "Appeal suspension";
    public static final String PROBLEM_CAT_DATA_REQUEST      = "Data request";

    public static final List<String> STUDENT_PROBLEM_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            "Employer not responding",
            "Stuck or wrong status",
            "Interview problem",
            "Offer or pay dispute",
            "Upload or app issue",
            PROBLEM_CAT_SCHEDULE_CONFLICT,
            PROBLEM_CAT_APPEAL_SUSPENSION,
            PROBLEM_CAT_DATA_REQUEST,
            "Other"
    ));

    public static final List<String> EMPLOYER_PROBLEM_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            "Student no-show",
            "Unresponsive applicant",
            "Inappropriate messages",
            "Incorrect profile information",
            "Upload or app issue",
            PROBLEM_CAT_APPEAL_SUSPENSION,
            PROBLEM_CAT_DATA_REQUEST,
            "Other"
    ));

    // ── Age, Minor, Hazardous, Minimum Wage & SPES Limits ──
    // NOTE (Legal / Policy Confirmation Required):
    // - Minor limits below reflect RA 9231 summaries for workers aged 15 to 17 and MUST be
    //   confirmed with DOLE before production release.
    // - Adult working-student hour limits are intentionally NOT included until confirmed with
    //   DOLE or PESO.
    // - SPES_MAXIMUM_AGE = 30 and SPES_MIN/MAX_WORKING_DAYS are partial checks only; full SPES
    //   eligibility also includes family income and enrollment status and MUST be confirmed with PESO.
    public static final int MINIMUM_WORKING_AGE           = 15;
    public static final int MINOR_AGE_THRESHOLD           = 18; // Hazardous jobs are also 18+
    public static final int SPES_MAXIMUM_AGE              = 30;
    public static final int MINOR_MAX_HOURS_PER_DAY       = 8;
    public static final int MINOR_MAX_HOURS_PER_WEEK      = 40;
    public static final int MINOR_NIGHT_WINDOW_START_HOUR = 22; // 10:00 PM
    public static final int MINOR_NIGHT_WINDOW_END_HOUR   = 6;  // 6:00 AM
    public static final int SPES_MIN_WORKING_DAYS         = 20;
    public static final int SPES_MAX_WORKING_DAYS         = 78;

    public static final String DEFAULT_REGION = "Region V (Bicol)";

    /**
     * Placeholder regional daily minimum wages (PHP/day) used only as a soft warning.
     * Values MUST be confirmed with the DOLE National Wages and Productivity Commission (NWPC)
     * and the respective Regional Tripartite Wages and Productivity Boards.
     */
    public static final Map<String, Double> REGIONAL_DAILY_MINIMUM_WAGE;
    static {
        Map<String, Double> wages = new LinkedHashMap<>();
        wages.put("NCR (Metro Manila)", 645.0);
        wages.put("CAR (Cordillera)", 430.0);
        wages.put("Region I (Ilocos)", 435.0);
        wages.put("Region II (Cagayan Valley)", 450.0);
        wages.put("Region III (Central Luzon)", 500.0);
        wages.put("Region IV-A (CALABARZON)", 520.0);
        wages.put("Region IV-B (MIMAROPA)", 395.0);
        wages.put("Region V (Bicol)", 395.0);
        wages.put("Region VI (Western Visayas)", 480.0);
        wages.put("Region VII (Central Visayas)", 468.0);
        wages.put("Region VIII (Eastern Visayas)", 405.0);
        wages.put("Region IX (Zamboanga Peninsula)", 381.0);
        wages.put("Region X (Northern Mindanao)", 438.0);
        wages.put("Region XI (Davao)", 481.0);
        wages.put("Region XII (SOCCSKSARGEN)", 403.0);
        wages.put("Region XIII (Caraga)", 385.0);
        wages.put("BARMM", 361.0);
        REGIONAL_DAILY_MINIMUM_WAGE = Collections.unmodifiableMap(wages);
    }

    public static final List<String> PH_REGIONS = Collections.unmodifiableList(
            Arrays.asList(REGIONAL_DAILY_MINIMUM_WAGE.keySet().toArray(new String[0])));

    // ── Firestore Collections & Subcollections ──
    public static final String COL_USERS                = "users";
    public static final String COL_STUDENTS             = "students";
    public static final String COL_EMPLOYERS            = "employers";
    public static final String COL_JOBS                 = "jobs";
    public static final String COL_APPLICATIONS         = "applications";
    public static final String COL_CONVERSATIONS        = "conversations";
    public static final String COL_NOTIFICATIONS        = "notifications";
    public static final String COL_ADMIN_INVITES        = "adminInvites";
    public static final String COL_VERIFICATION_HISTORY = "verificationHistory";
    public static final String COL_REPORTS              = "reports";
    public static final String COL_PROBLEMS             = "problems";
    public static final String COL_AUDIT_LOGS           = "auditLogs";
    public static final String COL_VERIFICATION_DOCS    = "verificationDocs";
    public static final String COL_SHARED_UPLOADS       = "sharedUploads";

    public static final String SUBCOL_STATUS_HISTORY     = "statusHistory";
    public static final String SUBCOL_INTERVIEWS         = "interviews";
    public static final String SUBCOL_PROBLEM_MESSAGES   = "messages";
    public static final String SUBCOL_VERIFICATION_FILES = "files";
    public static final String SUBCOL_USER_PRIVATE       = "private";
    public static final String DOC_USER_MFA              = "mfa";

    // ── Audit Action Constants (Non-Status Changes) ──
    public static final String AUDIT_SIGN_UP                = "SIGN_UP";
    public static final String AUDIT_EMAIL_VERIFIED         = "EMAIL_VERIFIED";
    public static final String AUDIT_MFA_ENROLLED           = "MFA_ENROLLED";
    public static final String AUDIT_VERIFICATION_SUBMITTED = "VERIFICATION_SUBMITTED";
    public static final String AUDIT_VERIFICATION_APPROVED  = "VERIFICATION_APPROVED";
    public static final String AUDIT_VERIFICATION_REJECTED  = "VERIFICATION_REJECTED";
    public static final String AUDIT_JOB_SUBMITTED          = "JOB_SUBMITTED";
    public static final String AUDIT_JOB_APPROVED           = "JOB_APPROVED";
    public static final String AUDIT_JOB_REMOVED            = "JOB_REMOVED";
    public static final String AUDIT_JOB_CLOSED             = "JOB_CLOSED";
    public static final String AUDIT_JOB_EDIT_SUBMITTED     = "JOB_EDIT_SUBMITTED";
    public static final String AUDIT_JOB_EDIT_APPROVED      = "JOB_EDIT_APPROVED";
    public static final String AUDIT_JOB_EDIT_REJECTED      = "JOB_EDIT_REJECTED";
    public static final String AUDIT_HIRING_CLOSED          = "HIRING_CLOSED";
    public static final String AUDIT_SLOT_REOPENED          = "SLOT_REOPENED";
    public static final String AUDIT_APPLICATION_SUBMITTED  = "APPLICATION_SUBMITTED";
    public static final String AUDIT_OFFER_SENT             = "OFFER_SENT";
    public static final String AUDIT_OFFER_ACCEPTED         = "OFFER_ACCEPTED";
    public static final String AUDIT_OFFER_DECLINED         = "OFFER_DECLINED";
    public static final String AUDIT_REPORT_FILED           = "REPORT_FILED";
    public static final String AUDIT_REPORT_RESOLVED        = "REPORT_RESOLVED";
    public static final String AUDIT_ACCOUNT_SUSPENDED      = "ACCOUNT_SUSPENDED";
    public static final String AUDIT_ACCOUNT_RESTORED       = "ACCOUNT_RESTORED";
    public static final String AUDIT_SUSPENSION_APPEALED    = "SUSPENSION_APPEALED";
    public static final String AUDIT_DATA_DELETION_REQUESTED = "DATA_DELETION_REQUESTED";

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
