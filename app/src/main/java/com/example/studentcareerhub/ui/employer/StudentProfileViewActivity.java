package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.ui.common.StatusTimelineView;
import com.example.studentcareerhub.ui.student.ApplyPreflightHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.ConversationHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.firestore.DocumentReference;

import java.text.NumberFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Read-only view of a student's profile and application content for employers
 * reviewing applicants.
 * Marks {@code PENDING} applications as {@code UNDER_REVIEW} via
 * {@link ApplicationService},
 * displays application details, verified student badge, Track A's
 * {@link StatusTimelineView},
 * and a Report Applicant button, while never exposing private student
 * verification files or
 * student-only schedule conflict flags.
 */
public class StudentProfileViewActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";
    public static final String EXTRA_STUDENT_ID = "extra_student_id";
    public static final String EXTRA_JOB_ID = "extra_job_id";
    public static final String EXTRA_JOB_TITLE = "extra_job_title";
    public static final String EXTRA_EMPLOYER_NAME = "extra_employer_name";

    private String applicationId;
    private String studentId;
    private String studentName = "Student";
    private String jobId;
    private String jobTitle;
    private String employerName;

    @Nullable
    private Application currentApplication;
    @Nullable
    private Student currentStudent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_student_profile_view);

        if (!AuthHelper.isLoggedIn()) {
            finish();
            return;
        }

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        studentId = getIntent().getStringExtra(EXTRA_STUDENT_ID);
        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        jobTitle = getIntent().getStringExtra(EXTRA_JOB_TITLE);
        employerName = getIntent().getStringExtra(EXTRA_EMPLOYER_NAME);

        if (TextUtils.isEmpty(studentId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        ToolbarHelper.setupSecondaryToolbar(this, toolbar, toolbar);

        MaterialButton btnMessage = findViewById(R.id.btnMessageStudent);
        if (btnMessage != null && !TextUtils.isEmpty(jobId)) {
            btnMessage.setVisibility(View.VISIBLE);
            btnMessage.setOnClickListener(v -> openChat());
        }

        MaterialButton btnReportApplicant = findViewById(R.id.btnReportApplicant);
        if (btnReportApplicant != null && !studentId.equals(AuthHelper.getCurrentUid())) {
            btnReportApplicant.setVisibility(View.VISIBLE);
            btnReportApplicant.setOnClickListener(
                    v -> ReportFormActivity.start(this, AppConstants.REPORT_TARGET_STUDENT, studentId, null));
        }

        loadProfile(studentId);

        if (!TextUtils.isEmpty(applicationId)) {
            View cardTimeline = findViewById(R.id.cardStatusTimeline);
            if (cardTimeline != null)
                cardTimeline.setVisibility(View.VISIBLE);
            ApplicationService.getInstance().markUnderReviewIfPending(
                    applicationId,
                    new ApplicationService.StatusChangeCallback() {
                        @Override
                        public void onSuccess() {
                            if (isFinishing() || isDestroyed())
                                return;
                            loadApplicationAndTimeline();
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            if (isFinishing() || isDestroyed())
                                return;
                            loadApplicationAndTimeline();
                        }
                    });
        }
    }

    private void loadApplicationAndTimeline() {
        if (TextUtils.isEmpty(applicationId))
            return;

        FirestoreHelper.getInstance().applicationDoc(applicationId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    Application application = doc.toObject(Application.class);
                    if (application != null) {
                        application.applicationId = doc.getId();
                        currentApplication = application;
                        bindApplicationContent(application);
                        updateResumeSection();
                        StatusTimelineView timelineView = findViewById(R.id.statusTimelineView);
                        if (timelineView != null) {
                            timelineView.bind(applicationId, application);
                        }
                    } else {
                        StatusTimelineView timelineView = findViewById(R.id.statusTimelineView);
                        if (timelineView != null) {
                            timelineView.bind(applicationId);
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    StatusTimelineView timelineView = findViewById(R.id.statusTimelineView);
                    if (timelineView != null) {
                        timelineView.bind(applicationId);
                    }
                });
    }

    private void bindApplicationContent(@NonNull Application application) {
        View cardApplication = findViewById(R.id.cardApplicationContent);
        if (cardApplication != null) {
            cardApplication.setVisibility(View.VISIBLE);
        }

        TextView tvHeading = findViewById(R.id.tvApplicationHeading);
        TextView tvStatusPill = findViewById(R.id.tvApplicationStatusPill);
        TextView tvAppliedDate = findViewById(R.id.tvAppliedDate);
        TextView tvCoverLetter = findViewById(R.id.tvCoverLetter);
        TextView tvAvailability = findViewById(R.id.tvApplicantAvailability);
        TextView tvExpectedRate = findViewById(R.id.tvExpectedRate);
        TextView tvContactNumber = findViewById(R.id.tvContactNumber);
        TextView tvConsentNote = findViewById(R.id.tvConsentNote);

        String resolvedTitle = !TextUtils.isEmpty(application.jobTitle)
                ? application.jobTitle
                : (!TextUtils.isEmpty(jobTitle) ? jobTitle : "Application Details");
        if (tvHeading != null) {
            tvHeading.setText("Application · " + resolvedTitle);
        }
        if (tvStatusPill != null) {
            tvStatusPill.setText(AppConstants.getStudentStatusLabel(application.status));
        }
        if (tvAppliedDate != null) {
            tvAppliedDate.setText(application.appliedAt != null
                    ? "Submitted on " + DateUtil.formatDate(application.appliedAt)
                    : "Submitted");
        }
        if (tvCoverLetter != null) {
            tvCoverLetter.setText(!TextUtils.isEmpty(application.coverLetter)
                    ? application.coverLetter
                    : "No cover letter provided.");
        }
        if (tvAvailability != null) {
            tvAvailability.setText(!TextUtils.isEmpty(application.availability)
                    ? application.availability
                    : "Not specified");
        }
        if (tvExpectedRate != null) {
            if (application.expectedRate != null && application.expectedRate > 0) {
                NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
                tvExpectedRate.setText("₱" + nf.format(application.expectedRate));
            } else {
                tvExpectedRate.setText("Not specified");
            }
        }
        if (tvContactNumber != null) {
            String contact = !TextUtils.isEmpty(application.contactNumber)
                    ? application.contactNumber
                    : (currentStudent != null && !TextUtils.isEmpty(currentStudent.mobileNumber)
                            ? currentStudent.mobileNumber
                            : "Not provided");
            tvContactNumber.setText(contact);
        }
        if (tvConsentNote != null) {
            if (application.consentAcceptedAt != null) {
                tvConsentNote.setVisibility(View.VISIBLE);
                tvConsentNote.setText("Applicant accepted privacy consent on "
                        + DateUtil.formatDate(application.consentAcceptedAt));
            } else {
                tvConsentNote.setVisibility(View.GONE);
            }
        }

        renderScreeningAnswers(application);
    }

    private void renderScreeningAnswers(@NonNull Application application) {
        TextView tvLabel = findViewById(R.id.tvScreeningAnswersLabel);
        LinearLayout container = findViewById(R.id.layoutScreeningAnswersContainer);
        if (tvLabel == null || container == null)
            return;

        if (application.screeningAnswers == null || application.screeningAnswers.isEmpty()) {
            tvLabel.setVisibility(View.GONE);
            container.setVisibility(View.GONE);
            return;
        }

        tvLabel.setVisibility(View.VISIBLE);
        container.setVisibility(View.VISIBLE);

        String targetJobId = !TextUtils.isEmpty(application.jobId) ? application.jobId : jobId;
        if (TextUtils.isEmpty(targetJobId)) {
            populateScreeningViews(container, application.screeningAnswers, null);
            return;
        }

        FirestoreHelper.getInstance().jobDoc(targetJobId).get()
                .addOnSuccessListener(jobDoc -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    Map<String, String> questionLabels = new LinkedHashMap<>();
                    Job job = jobDoc.toObject(Job.class);
                    if (job != null && job.screeningQuestions != null) {
                        for (int index = 0; index < job.screeningQuestions.size(); index++) {
                            Job.ScreeningQuestion q = job.screeningQuestions.get(index);
                            if (q == null || TextUtils.isEmpty(q.questionText))
                                continue;
                            questionLabels.put(
                                    ApplyPreflightHelper.resolveQuestionKey(q, index),
                                    q.questionText.trim());
                        }
                    }
                    populateScreeningViews(container, application.screeningAnswers, questionLabels);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    populateScreeningViews(container, application.screeningAnswers, null);
                });
    }

    private void populateScreeningViews(
            @NonNull LinearLayout container,
            @NonNull Map<String, String> answers,
            @Nullable Map<String, String> questionLabels) {
        container.removeAllViews();
        float density = getResources().getDisplayMetrics().density;

        for (Map.Entry<String, String> entry : answers.entrySet()) {
            String key = entry.getKey();
            String questionText = questionLabels != null && questionLabels.containsKey(key)
                    ? questionLabels.get(key)
                    : key;
            String answerText = !TextUtils.isEmpty(entry.getValue()) ? entry.getValue().trim() : "—";

            TextView tvQ = new TextView(this);
            tvQ.setText(questionText);
            tvQ.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvQ.setTextSize(12.5f);
            tvQ.setTypeface(null, Typeface.BOLD);

            TextView tvA = new TextView(this);
            tvA.setText(answerText);
            tvA.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvA.setTextSize(13.5f);
            LinearLayout.LayoutParams aParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            aParams.bottomMargin = Math.round(8 * density);
            tvA.setLayoutParams(aParams);

            container.addView(tvQ);
            container.addView(tvA);
        }
    }

    private void loadProfile(String studentId) {
        FirestoreHelper.getInstance().userDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    User user = FirestoreHelper.safeToObject(doc, User.class);
                    if (user != null) {
                        if (user.name != null && !user.name.trim().isEmpty()) {
                            studentName = user.name.trim();
                            TextView tvName = findViewById(R.id.tvStudentName);
                            if (tvName != null)
                                tvName.setText(studentName);
                        }
                        ImageView ivPhoto = findViewById(R.id.ivStudentPhoto);
                        if (ivPhoto != null) {
                            AvatarLoader.load(ivPhoto, user.photoBase64, user.photoUrl);
                        }
                    }
                });

        // Never read or display student.classSchedule, student.maxHoursPerWeek, or
        // student.schoolIdRef
        FirestoreHelper.getInstance().studentDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    Student student = FirestoreHelper.safeToObject(doc, Student.class);
                    if (student == null) {
                        SnackbarHelper.show(this, "Profile not found.");
                        return;
                    }
                    currentStudent = student;

                    bindVerifiedBadge(student);

                    TextView tvSchool = findViewById(R.id.tvSchool);
                    TextView tvCourse = findViewById(R.id.tvCourse);
                    TextView tvYearLevel = findViewById(R.id.tvYearLevel);
                    TextView tvContactNumber = findViewById(R.id.tvContactNumber);
                    ChipGroup cgSkills = findViewById(R.id.cgSkills);
                    ChipGroup cgSchedule = findViewById(R.id.cgSchedule);

                    if (tvSchool != null)
                        tvSchool.setText(!TextUtils.isEmpty(student.school) ? student.school : "—");
                    if (tvCourse != null)
                        tvCourse.setText(!TextUtils.isEmpty(student.course) ? student.course : "—");
                    if (tvYearLevel != null)
                        tvYearLevel.setText(!TextUtils.isEmpty(student.yearLevel) ? student.yearLevel : "—");

                    if (tvContactNumber != null
                            && (currentApplication == null || TextUtils.isEmpty(currentApplication.contactNumber))
                            && !TextUtils.isEmpty(student.mobileNumber)) {
                        tvContactNumber.setText(student.mobileNumber);
                    }

                    if (cgSkills != null) {
                        cgSkills.removeAllViews();
                        if (student.skills != null) {
                            for (String skill : student.skills) {
                                cgSkills.addView(createStaticTagChip(skill));
                            }
                        }
                    }

                    if (cgSchedule != null) {
                        cgSchedule.removeAllViews();
                        if (student.scheduleAvailable != null) {
                            for (String tag : student.scheduleAvailable) {
                                cgSchedule.addView(createStaticTagChip(tag));
                            }
                        }
                    }

                    updateResumeSection();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    SnackbarHelper.show(this, getString(R.string.error_generic));
                });
    }

    private void bindVerifiedBadge(@NonNull Student student) {
        ImageView ivBadge = findViewById(R.id.ivStudentVerifiedIcon);
        TextView tvBadge = findViewById(R.id.tvVerifiedStudentBadge);
        TextView tvExplanation = findViewById(R.id.tvVerifiedStudentExplanation);
        if (tvBadge == null || tvExplanation == null)
            return;

        if (student.isVerified) {
            if (ivBadge != null)
                ivBadge.setVisibility(View.VISIBLE);
            tvBadge.setText("Verified Student");
            tvBadge.setTextColor(ContextCompat.getColor(this, R.color.verified));
            tvBadge.setBackgroundColor(ContextCompat.getColor(this, R.color.primary_light));
            tvExplanation.setText("School ID reviewed by the admin");
            tvExplanation.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
        } else {
            if (ivBadge != null)
                ivBadge.setVisibility(View.GONE);
            tvBadge.setText("Unverified Student");
            tvBadge.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvBadge.setBackgroundColor(ContextCompat.getColor(this, R.color.border));
            tvExplanation.setText("School ID not yet verified");
            tvExplanation.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        }
    }

    public static boolean isAllowedResumeReference(@Nullable String fileReference) {
        if (fileReference == null || fileReference.trim().isEmpty()) {
            return false;
        }
        return !fileReference.contains(AppConstants.COL_VERIFICATION_DOCS);
    }

    private void updateResumeSection() {
        TextView tvResumeStatus = findViewById(R.id.tvResumeStatus);
        MaterialButton btnOpenResume = findViewById(R.id.btnOpenResume);
        if (tvResumeStatus == null || btnOpenResume == null)
            return;

        String resolvedResumeUrl = "";
        if (currentApplication != null && isAllowedResumeReference(currentApplication.resumeUrl)) {
            resolvedResumeUrl = currentApplication.resumeUrl;
        } else if (currentStudent != null && isAllowedResumeReference(currentStudent.resumeUrl)) {
            resolvedResumeUrl = currentStudent.resumeUrl;
        }

        if (TextUtils.isEmpty(resolvedResumeUrl)) {
            tvResumeStatus.setText("No resume uploaded");
            tvResumeStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            btnOpenResume.setVisibility(View.GONE);
            return;
        }

        final String targetUrl = resolvedResumeUrl;
        tvResumeStatus.setText("Resume attached");
        tvResumeStatus.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
        btnOpenResume.setVisibility(View.VISIBLE);
        btnOpenResume.setOnClickListener(v -> DocumentViewerActivity.open(this, targetUrl, studentName + " — Resume"));

        if (targetUrl.startsWith(DocumentUploadHelper.SCHEME_FIRESTORE)) {
            DocumentReference ref = DocumentUploadHelper.parseFileReference(targetUrl);
            if (ref != null) {
                ref.get().addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed() || !doc.exists())
                        return;
                    String fileName = doc.getString("fileName");
                    if (!TextUtils.isEmpty(fileName)) {
                        tvResumeStatus.setText("Resume: " + fileName);
                    }
                });
            }
        }
    }

    private Chip createStaticTagChip(String text) {
        Chip chip = new Chip(this);
        chip.setText(text);
        chip.setClickable(false);
        chip.setFocusable(false);
        chip.setCheckable(false);
        chip.setEnsureMinTouchTargetSize(false);
        chip.setChipStrokeWidth(0f);
        chip.setChipBackgroundColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary_light)));
        chip.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        return chip;
    }

    private void openChat() {
        String employerId = FirestoreHelper.getInstance().getCurrentUid();
        if (employerId == null || jobId == null)
            return;

        ConversationHelper.OnConversationReadyCallback callback = new ConversationHelper.OnConversationReadyCallback() {
            @Override
            public void onReady(String conversationId) {
                Intent intent = new Intent(StudentProfileViewActivity.this, ChatActivity.class);
                intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
                String title = !TextUtils.isEmpty(jobTitle) ? studentName + " · " + jobTitle : studentName;
                intent.putExtra(ChatActivity.EXTRA_CHAT_TITLE, title);
                startActivity(intent);
            }

            @Override
            public void onError(Exception e) {
                SnackbarHelper.show(StudentProfileViewActivity.this, getString(R.string.error_generic));
            }
        };

        if (!TextUtils.isEmpty(employerName)) {
            ConversationHelper.getOrCreateConversation(
                    studentId, studentName,
                    employerId, employerName,
                    jobId, jobTitle != null ? jobTitle : "",
                    callback);
        } else {
            FirestoreHelper.getInstance().employerDoc(employerId).get()
                    .addOnSuccessListener(doc -> {
                        String bName = doc.getString("businessName");
                        String resolved = !TextUtils.isEmpty(bName) ? bName : "Employer";
                        ConversationHelper.getOrCreateConversation(
                                studentId, studentName,
                                employerId, resolved,
                                jobId, jobTitle != null ? jobTitle : "",
                                callback);
                    })
                    .addOnFailureListener(e -> SnackbarHelper.show(this, getString(R.string.error_generic)));
        }
    }
}
