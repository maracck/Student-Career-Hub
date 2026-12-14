package com.example.studentcareerhub.util;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.StatusHistoryEntry;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stage 0 migration, seed, and self-check helper.
 * Runs from {@link com.example.studentcareerhub.ui.admin.Stage0ToolsActivity} using the admin session.
 */
public final class Stage0SeedHelper {

    public interface LogCallback {
        void onLog(@NonNull String line);
        void onComplete(boolean success, @NonNull String summary);
    }

    public static final String SEED_STUDENT_VERIFIED_UID   = "seed_student_verified";
    public static final String SEED_STUDENT_UNVERIFIED_UID = "seed_student_unverified";
    public static final String SEED_STUDENT_AGE16_UID      = "seed_student_age16";
    public static final String SEED_STUDENT_AGE14_UID      = "seed_student_age14";
    public static final String SEED_EMPLOYER_UID           = "seed_employer_verified";
    public static final String SEED_ADMIN_UID              = "seed_admin";

    private Stage0SeedHelper() {}

    /**
     * One-time migration:
     * 1. Converts legacy {@code ACCEPTED} applications to {@code INTERVIEW_SCHEDULED}
     *    (and {@code VIEWED} to {@code UNDER_REVIEW}).
     * 2. Deletes unmigrated test jobs that lack {@code jobState}.
     */
    public static void runOneTimeMigration(@NonNull LogCallback callback) {
        FirestoreHelper helper = FirestoreHelper.getInstance();
        FirebaseFirestore db = helper.getDb();

        callback.onLog("Starting one-time data migration...");
        Task<com.google.firebase.firestore.QuerySnapshot> appsTask = helper.applicationsCol().get();
        Task<com.google.firebase.firestore.QuerySnapshot> jobsTask = helper.jobsCol().get();

        Tasks.whenAllComplete(appsTask, jobsTask)
                .addOnSuccessListener(tasks -> {
                    WriteBatch batch = db.batch();
                    int migratedApps = 0;
                    int deletedOldJobs = 0;

                    if (appsTask.isSuccessful() && appsTask.getResult() != null) {
                        for (DocumentSnapshot doc : appsTask.getResult().getDocuments()) {
                            String status = doc.getString("status");
                            String target = null;
                            if (AppConstants.STATUS_ACCEPTED.equals(status)) {
                                target = AppConstants.STATUS_INTERVIEW_SCHEDULED;
                            } else if (AppConstants.STATUS_VIEWED.equals(status)) {
                                target = AppConstants.STATUS_UNDER_REVIEW;
                            }
                            if (target != null) {
                                batch.update(doc.getReference(), "status", target);
                                StatusHistoryEntry history = new StatusHistoryEntry(
                                        doc.getId(),
                                        AppConstants.ACTOR_SYSTEM,
                                        AppConstants.ACTOR_SYSTEM,
                                        status,
                                        target,
                                        "Stage 0 one-time status migration",
                                        new Date());
                                batch.set(helper.statusHistoryCol(doc.getId()).document(), history);
                                migratedApps++;
                            }
                        }
                    }

                    if (jobsTask.isSuccessful() && jobsTask.getResult() != null) {
                        for (DocumentSnapshot doc : jobsTask.getResult().getDocuments()) {
                            String jobState = doc.getString("jobState");
                            if (TextUtils.isEmpty(jobState)) {
                                batch.delete(doc.getReference());
                                deletedOldJobs++;
                            }
                        }
                    }

                    final int finalApps = migratedApps;
                    final int finalJobs = deletedOldJobs;
                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                String msg = "Migration complete: " + finalApps
                                        + " application(s) migrated, "
                                        + finalJobs + " unmigrated job(s) removed.";
                                callback.onLog(msg);
                                callback.onComplete(true, msg);
                            })
                            .addOnFailureListener(e -> callback.onComplete(false,
                                    "Migration commit failed: " + e.getMessage()));
                })
                .addOnFailureListener(e -> callback.onComplete(false,
                        "Migration read failed: " + e.getMessage()));
    }

    /**
     * Seeds the 6 test personas, enriches any existing Student/Employer/Admin accounts found in
     * {@code /users}, creates 6 Active sample jobs with varied schedules/safeguards, and creates
     * one test application in every one of the 18 Stage 0 statuses.
     */
    public static void seedSampleData(@NonNull LogCallback callback) {
        FirestoreHelper helper = FirestoreHelper.getInstance();
        callback.onLog("Discovering existing test accounts in /users...");

        helper.usersCol().get()
                .addOnSuccessListener(userSnapshots -> {
                    String discoveredStudentUid = null;
                    String discoveredEmployerUid = null;
                    String discoveredAdminUid = AuthHelper.getCurrentUid();

                    for (DocumentSnapshot doc : userSnapshots.getDocuments()) {
                        String uid = doc.getId();
                        if (uid.startsWith("seed_")) continue;
                        String role = doc.getString("role");
                        if (AppConstants.ROLE_STUDENT.equals(role) && discoveredStudentUid == null) {
                            discoveredStudentUid = uid;
                        } else if (AppConstants.ROLE_EMPLOYER.equals(role) && discoveredEmployerUid == null) {
                            discoveredEmployerUid = uid;
                        } else if (AppConstants.ROLE_ADMIN.equals(role) && discoveredAdminUid == null) {
                            discoveredAdminUid = uid;
                        }
                    }

                    String activeStudentUid = discoveredStudentUid != null
                            ? discoveredStudentUid : SEED_STUDENT_VERIFIED_UID;
                    String activeEmployerUid = discoveredEmployerUid != null
                            ? discoveredEmployerUid : SEED_EMPLOYER_UID;

                    callback.onLog("Using Student UID: " + activeStudentUid);
                    callback.onLog("Using Employer UID: " + activeEmployerUid);
                    if (discoveredAdminUid != null) {
                        callback.onLog("Using Admin UID: " + discoveredAdminUid);
                    }

                    writeSeedBatch(activeStudentUid, activeEmployerUid, discoveredAdminUid, callback);
                })
                .addOnFailureListener(e -> callback.onComplete(false,
                        "Failed to inspect /users: " + e.getMessage()));
    }

    private static void writeSeedBatch(
            @NonNull String activeStudentUid,
            @NonNull String activeEmployerUid,
            @Nullable String activeAdminUid,
            @NonNull LogCallback callback) {
        FirestoreHelper helper = FirestoreHelper.getInstance();
        WriteBatch batch = helper.getDb().batch();
        Date now = new Date();

        // ── 1. Seed / enrich all 6 account personas ──
        seedStudentAccount(batch, helper, activeStudentUid, "Test Student (Verified)",
                "student.verified@test.local", yearsAgo(20), true,
                AppConstants.STUDENT_VERIFICATION_APPROVED, now);

        seedStudentAccount(batch, helper, SEED_STUDENT_UNVERIFIED_UID, "Test Student (Unverified)",
                "student.unverified@test.local", yearsAgo(20), false,
                AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED, now);

        seedStudentAccount(batch, helper, SEED_STUDENT_AGE16_UID, "Test Minor Student (16yo)",
                "student.age16@test.local", yearsAgo(16), true,
                AppConstants.STUDENT_VERIFICATION_APPROVED, now);

        seedStudentAccount(batch, helper, SEED_STUDENT_AGE14_UID, "Test Underage Student (14yo)",
                "student.age14@test.local", yearsAgo(14), true,
                AppConstants.STUDENT_VERIFICATION_APPROVED, now);

        seedEmployerAccount(batch, helper, activeEmployerUid, "Daet Bean & Brew Cafe",
                "employer@test.local", now);

        if (activeAdminUid != null) {
            Map<String, Object> adminPatch = new HashMap<>();
            adminPatch.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
            batch.set(helper.userDoc(activeAdminUid), adminPatch, SetOptions.merge());
        } else {
            User seedAdmin = new User(SEED_ADMIN_UID, "Test Admin", "admin@test.local", AppConstants.ROLE_ADMIN, "");
            seedAdmin.accountState = AppConstants.ACCOUNT_STATE_ACTIVE;
            batch.set(helper.userDoc(SEED_ADMIN_UID), seedAdmin, SetOptions.merge());
        }

        // ── 2. Seed 6 freshly constructed Active jobs with new Stage 0 fields ──
        List<Job> sampleJobs = buildSampleJobs(activeEmployerUid, "Daet Bean & Brew Cafe", now);
        for (Job job : sampleJobs) {
            batch.set(helper.jobDoc(job.jobId), job);
        }

        // ── 3. Seed one test application in every one of the 18 Stage 0 statuses ──
        int statusIndex = 0;
        for (String status : AppConstants.ALL_APPLICATION_STATUSES) {
            Job targetJob = sampleJobs.get(statusIndex % sampleJobs.size());
            String appId = "seed_app_" + status.toLowerCase(java.util.Locale.US);

            Application application = new Application();
            application.applicationId = appId;
            application.jobId = targetJob.jobId;
            application.jobTitle = targetJob.title;
            application.employerName = targetJob.employerName;
            application.studentId = activeStudentUid;
            application.employerId = activeEmployerUid;
            application.status = status;
            application.appliedAt = new Date(now.getTime() - (18L - statusIndex) * 3600_000L);
            application.coverLetter = "Seeded application for testing status " + status + ".";
            application.availability = "MWF Morning / Weekends";
            application.expectedRate = targetJob.payAmount;
            application.contactNumber = "09171234567";
            application.consentAcceptedAt = application.appliedAt;
            application.copyScheduleSnapshotFrom(targetJob);

            if (!AppConstants.STATUS_PENDING.equals(status)) {
                application.viewedAt = new Date(application.appliedAt.getTime() + 1800_000L);
            }
            if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                    || AppConstants.STATUS_INTERVIEW_DONE.equals(status)) {
                application.interviewDate = daysFromNow(2);
            }
            if (AppConstants.STATUS_OFFERED.equals(status)
                    || AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                    || AppConstants.STATUS_OFFER_DECLINED.equals(status)
                    || AppConstants.STATUS_OFFER_RESCINDED.equals(status)
                    || AppConstants.STATUS_HIRED.equals(status)
                    || AppConstants.STATUS_ACTIVE.equals(status)
                    || AppConstants.STATUS_ENDED.equals(status)
                    || AppConstants.STATUS_HIRE_CANCELLED.equals(status)) {
                application.offer = buildSampleOffer(targetJob, daysFromNow(AppConstants.OFFER_DEFAULT_EXPIRY_DAYS), now);
            } else if (AppConstants.STATUS_OFFER_EXPIRED.equals(status)) {
                application.offer = buildSampleOffer(targetJob, daysFromNow(-1), now);
            }

            if (AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                    || AppConstants.STATUS_HIRED.equals(status)
                    || AppConstants.STATUS_ACTIVE.equals(status)
                    || AppConstants.STATUS_ENDED.equals(status)) {
                application.offer.studentAcceptedAt = now;
            }
            if (AppConstants.STATUS_HIRED.equals(status)
                    || AppConstants.STATUS_ACTIVE.equals(status)
                    || AppConstants.STATUS_ENDED.equals(status)) {
                application.hiredAt = now;
                application.offer.employerConfirmedAt = now;
                application.confirmedOfferRecord = application.offer;
            }
            if (AppConstants.STATUS_ACTIVE.equals(status) || AppConstants.STATUS_ENDED.equals(status)) {
                application.startedAt = daysFromNow(-5);
            }
            if (AppConstants.STATUS_ENDED.equals(status)) {
                application.endedAt = now;
                application.endReason = AppConstants.END_REASON_CONTRACT_COMPLETED;
            } else if (AppConstants.STATUS_REJECTED.equals(status)) {
                application.rejectionReason = "Schedule mismatch";
            } else if (AppConstants.STATUS_WITHDRAWN.equals(status)) {
                application.withdrawReason = "Accepted a different schedule";
            } else if (AppConstants.STATUS_OFFER_RESCINDED.equals(status)
                    || AppConstants.STATUS_HIRE_CANCELLED.equals(status)
                    || AppConstants.STATUS_JOB_CLOSED.equals(status)) {
                application.closeReason = "Seeded exit test state";
            }

            batch.set(helper.applicationDoc(appId), application);

            StatusHistoryEntry history = new StatusHistoryEntry(
                    appId,
                    activeEmployerUid,
                    AppConstants.ROLE_EMPLOYER,
                    AppConstants.STATUS_PENDING,
                    status,
                    "Seeded for Stage 0 test matrix",
                    now);
            batch.set(helper.statusHistoryCol(appId).document("seed_history_0"), history);
            statusIndex++;
        }

        // Write one AuditLogger entry in the same flow
        AuditLogger.addToBatch(
                batch,
                activeAdminUid != null ? activeAdminUid : SEED_ADMIN_UID,
                AppConstants.ROLE_ADMIN,
                AppConstants.AUDIT_JOB_APPROVED,
                "SEED_BATCH",
                "stage0_seed",
                "Seeded 6 personas, 6 active jobs, and 18 status applications");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    String summary = "Seeded 6 account personas, " + sampleJobs.size()
                            + " active jobs, and " + AppConstants.ALL_APPLICATION_STATUSES.size()
                            + " applications (one per status).";
                    callback.onLog(summary);
                    callback.onComplete(true, summary);
                })
                .addOnFailureListener(e -> callback.onComplete(false,
                        "Seed commit failed: " + e.getMessage()));
    }

    /**
     * Generates a synthetic test JPEG and verifies single + multi-chunk uploads under
     * {@code PRIVATE_VERIFICATION} and {@code AuditLogger.log(...)}.
     */
    public static void runUploadAndAuditSelfTest(@NonNull LogCallback callback) {
        String uid = AuthHelper.getCurrentUid();
        if (uid == null) {
            callback.onComplete(false, "Sign in as a user first.");
            return;
        }

        callback.onLog("Generating synthetic verification image...");
        Bitmap bitmap = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.rgb(238, 242, 246));
        Paint paint = new Paint();
        paint.setColor(Color.rgb(79, 70, 229));
        paint.setTextSize(32f);
        canvas.drawText("Student Career Hub - Verification Test", 30f, 180f, paint);

        ByteArrayOutputStream jpegStream = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, jpegStream);
        bitmap.recycle();
        byte[] imageBytes = jpegStream.toByteArray();

        DocumentUploadHelper.uploadImageBytes(
                uid,
                "stage0_test_id.jpg",
                "image/jpeg",
                imageBytes,
                DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, com.example.studentcareerhub.data.model.VerificationFileDoc metadata) {
                        callback.onLog("Uploaded PRIVATE_VERIFICATION image: " + fileReference
                                + " (chunks=" + metadata.chunkCount + ", bytes=" + metadata.byteSize + ")");
                        DocumentUploadHelper.loadFile(fileReference, new DocumentUploadHelper.LoadFileCallback() {
                            @Override
                            public void onImageLoaded(Bitmap loadedBitmap, String fileName) {
                                callback.onLog("Reloaded bitmap successfully ("
                                        + loadedBitmap.getWidth() + "x" + loadedBitmap.getHeight() + ")");
                                loadedBitmap.recycle();
                                AuditLogger.log(uid, AppConstants.ROLE_ADMIN,
                                        AppConstants.AUDIT_VERIFICATION_SUBMITTED,
                                        "VERIFICATION_TEST", fileReference,
                                        "Stage 0 self-test upload + audit log")
                                        .addOnSuccessListener(ref -> {
                                            String ok = "Upload + viewer load + AuditLogger passed (" + ref.getId() + ").";
                                            callback.onLog(ok);
                                            callback.onComplete(true, ok);
                                        })
                                        .addOnFailureListener(e -> callback.onComplete(false,
                                                "AuditLogger failed: " + e.getMessage()));
                            }

                            @Override
                            public void onExternalUrlLoaded(String externalUrl, String mimeType, String fileName) {
                                callback.onComplete(false, "Unexpected external URL for bitmap test.");
                            }

                            @Override
                            public void onError(Exception exception) {
                                callback.onComplete(false, "Load failed: " + exception.getMessage());
                            }
                        });
                    }

                    @Override
                    public void onError(Exception exception) {
                        callback.onComplete(false, "Upload failed: " + exception.getMessage());
                    }
                });
    }

    private static void seedStudentAccount(
            WriteBatch batch,
            FirestoreHelper helper,
            String uid,
            String name,
            String email,
            Date birthDate,
            boolean isVerified,
            String verificationStatus,
            Date now) {
        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("uid", uid);
        userUpdates.put("role", AppConstants.ROLE_STUDENT);
        userUpdates.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        if (uid.startsWith("seed_")) {
            userUpdates.put("name", name);
            userUpdates.put("email", email);
            userUpdates.put("createdAt", now);
        }
        batch.set(helper.userDoc(uid), userUpdates, SetOptions.merge());

        Map<String, Object> studentUpdates = new HashMap<>();
        studentUpdates.put("birthDate", birthDate);
        studentUpdates.put("isVerified", isVerified);
        studentUpdates.put("verificationStatus", verificationStatus);
        studentUpdates.put("maxHoursPerWeek", 20);
        studentUpdates.put("mobileNumber", "09171234567");
        if (uid.startsWith("seed_")) {
            studentUpdates.put("school", "Camarines Norte State College (CNSC)");
            studentUpdates.put("course", "BS Computer Science");
            studentUpdates.put("yearLevel", "3rd Year");
            studentUpdates.put("skills", Arrays.asList("Customer Service", "Cashier / POS", "Microsoft Office"));
            studentUpdates.put("scheduleAvailable", Arrays.asList("MWF Morning", "Saturday", "Sunday"));
            studentUpdates.put("classSchedule", Collections.singletonList(
                    new Student.ScheduleBlock("TUE", "08:00", "12:00", "CS 301 Class")));
        }
        batch.set(helper.studentDoc(uid), studentUpdates, SetOptions.merge());
    }

    private static void seedEmployerAccount(
            WriteBatch batch,
            FirestoreHelper helper,
            String uid,
            String companyName,
            String email,
            Date now) {
        Map<String, Object> userUpdates = new HashMap<>();
        userUpdates.put("uid", uid);
        userUpdates.put("role", AppConstants.ROLE_EMPLOYER);
        userUpdates.put("accountState", AppConstants.ACCOUNT_STATE_ACTIVE);
        if (uid.startsWith("seed_")) {
            userUpdates.put("name", companyName);
            userUpdates.put("email", email);
            userUpdates.put("createdAt", now);
        }
        batch.set(helper.userDoc(uid), userUpdates, SetOptions.merge());

        Map<String, Object> employerUpdates = new HashMap<>();
        employerUpdates.put("companyName", companyName);
        employerUpdates.put("isVerified", true);
        employerUpdates.put("pendingVerification", false);
        employerUpdates.put("verificationStatus", AppConstants.VERIFICATION_VERIFIED);
        employerUpdates.put("addressBarangay", "Brgy. Lag-on");
        employerUpdates.put("addressCity", "Daet");
        employerUpdates.put("addressProvince", "Camarines Norte");
        if (uid.startsWith("seed_")) {
            employerUpdates.put("businessName", companyName);
            employerUpdates.put("description", "Friendly student-oriented local cafe in Daet.");
            employerUpdates.put("contactNumber", "09181234567");
            employerUpdates.put("verifiedAt", now);
        }
        batch.set(helper.employerDoc(uid), employerUpdates, SetOptions.merge());
    }

    private static List<Job> buildSampleJobs(String employerUid, String employerName, Date now) {
        List<Job> jobs = new ArrayList<>();

        jobs.add(makeJob("seed_job_barista", "Part-Time Cafe Barista",
                "Food & Beverage", AppConstants.JOB_TYPE_PART_TIME, AppConstants.PAY_TYPE_DAILY,
                420.0, Arrays.asList("MON", "WED", "FRI"), "08:00", "12:00", 12.0,
                "MWF Morning", 15, null, false, 2, employerUid, employerName, now));

        jobs.add(makeJob("seed_job_tutor", "Afternoon Campus Tutor (Overlapping)",
                "Tutoring / Education", AppConstants.JOB_TYPE_PART_TIME, AppConstants.PAY_TYPE_HOURLY,
                120.0, Arrays.asList("MON", "WED", "FRI"), "10:00", "14:00", 12.0,
                "MWF Morning,MWF Afternoon", 15, null, false, 2, employerUid, employerName, now));

        jobs.add(makeJob("seed_job_cashier", "Weekend Retail Cashier (Non-Overlapping)",
                "Retail / Sales", AppConstants.JOB_TYPE_PART_TIME, AppConstants.PAY_TYPE_DAILY,
                450.0, Arrays.asList("SAT", "SUN"), "09:00", "17:00", 16.0,
                "Saturday,Sunday", 15, null, false, 2, employerUid, employerName, now));

        jobs.add(makeJob("seed_job_night_store", "Night Shift Convenience Clerk (18+)",
                "Retail / Sales", AppConstants.JOB_TYPE_PART_TIME, AppConstants.PAY_TYPE_DAILY,
                500.0, Arrays.asList("MON", "TUE", "WED", "THU", "FRI"), "22:00", "06:00", 40.0,
                "MWF Evening,TTh Evening", 18, null, false, 1, employerUid, employerName, now));

        jobs.add(makeJob("seed_job_warehouse", "Warehouse Heavy Lifting (Hazardous 18+)",
                "Construction / Labor", AppConstants.JOB_TYPE_PROJECT_BASED, AppConstants.PAY_TYPE_DAILY,
                520.0, Arrays.asList("TUE", "THU"), "08:00", "16:00", 16.0,
                "TTh Morning,TTh Afternoon", 18, null, true, 2, employerUid, employerName, now));

        jobs.add(makeJob("seed_job_spes", "SPES Municipal Office Assistant",
                "Admin / Office Work", AppConstants.JOB_TYPE_SPES, AppConstants.PAY_TYPE_DAILY,
                400.0, Arrays.asList("MON", "TUE", "WED", "THU", "FRI"), "08:00", "17:00", 40.0,
                "Weekdays (Flexible)", AppConstants.MINIMUM_WORKING_AGE, AppConstants.SPES_MAXIMUM_AGE,
                false, 3, employerUid, employerName, now));

        return jobs;
    }

    private static Job makeJob(
            String jobId,
            String title,
            String category,
            String jobType,
            String payType,
            double payAmount,
            List<String> workDays,
            String startTime,
            String endTime,
            double hoursPerWeek,
            String scheduleText,
            int minimumAge,
            @Nullable Integer maximumAge,
            boolean isHazardous,
            int slotsNeeded,
            String employerUid,
            String employerName,
            Date now) {
        Job job = new Job();
        job.jobId = jobId;
        job.title = title;
        job.category = category;
        job.jobType = jobType;
        job.payType = payType;
        job.payAmount = payAmount;
        job.salary = payAmount;
        job.description = "Sample active job seeded for Stage 0 schedule, age, and hiring lifecycle verification.";
        job.qualifications = "Enrolled student; punctual and willing to learn.";
        job.responsibilities = "Assist daily operations and coordinate with supervisor.";
        job.workDays = workDays;
        job.startTime = startTime;
        job.endTime = endTime;
        job.hoursPerWeek = hoursPerWeek;
        job.scheduleText = scheduleText;
        job.minimumAge = minimumAge;
        job.maximumAge = maximumAge;
        job.isHazardous = isHazardous;
        job.region = AppConstants.DEFAULT_REGION;
        job.location = "Daet, Camarines Norte";
        job.latitude = AppConstants.DEFAULT_LAT;
        job.longitude = AppConstants.DEFAULT_LNG;
        job.slotsNeeded = slotsNeeded;
        job.slotsFilled = 0;
        job.jobState = AppConstants.JOB_STATE_ACTIVE;
        job.status = AppConstants.JOB_ACTIVE;
        job.isVerified = true;
        job.employerId = employerUid;
        job.employerName = employerName;
        job.applicationDeadline = daysFromNow(30);
        job.startDate = daysFromNow(7);
        job.endDate = daysFromNow(67);
        job.createdAt = now;
        return job;
    }

    private static Application.Offer buildSampleOffer(Job job, Date expiresAt, Date now) {
        Application.Offer offer = new Application.Offer();
        offer.position = job.title;
        offer.payType = job.payType;
        offer.payRate = job.payAmount;
        offer.workDays = job.workDays != null ? new ArrayList<>(job.workDays) : new ArrayList<>();
        offer.startTime = job.startTime;
        offer.endTime = job.endTime;
        offer.hoursPerWeek = job.hoursPerWeek;
        offer.responsibilities = job.responsibilities;
        offer.workplaceAddress = job.location;
        offer.startDate = job.startDate;
        offer.expiresAt = expiresAt;
        offer.offeredAt = now;
        return offer;
    }

    private static Date yearsAgo(int years) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.YEAR, -years);
        return cal.getTime();
    }

    private static Date daysFromNow(int days) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, days);
        return cal.getTime();
    }
}
