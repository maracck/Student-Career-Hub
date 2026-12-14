package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.ConversationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

/**
 * Read-only view of a student's profile for employers reviewing applicants.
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_student_profile_view);

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        studentId = getIntent().getStringExtra(EXTRA_STUDENT_ID);
        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        jobTitle = getIntent().getStringExtra(EXTRA_JOB_TITLE);
        employerName = getIntent().getStringExtra(EXTRA_EMPLOYER_NAME);

        if (studentId == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (!TextUtils.isEmpty(applicationId)) {
            com.example.studentcareerhub.service.ApplicationService.getInstance()
                    .markUnderReviewIfPending(applicationId);
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        ToolbarHelper.setupSecondaryToolbar(this, toolbar, toolbar);

        MaterialButton btnMessage = findViewById(R.id.btnMessageStudent);
        if (btnMessage != null && !TextUtils.isEmpty(jobId)) {
            btnMessage.setVisibility(View.VISIBLE);
            btnMessage.setOnClickListener(v -> openChat());
        }

        loadProfile(studentId);
    }

    private void loadProfile(String studentId) {
        // Load user info (name & photo)
        FirestoreHelper.getInstance().userDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    User user = doc.toObject(User.class);
                    if (user != null) {
                        if (user.name != null && !user.name.trim().isEmpty()) {
                            studentName = user.name.trim();
                            TextView tvName = findViewById(R.id.tvStudentName);
                            if (tvName != null) tvName.setText(studentName);
                        }
                        ImageView ivPhoto = findViewById(R.id.ivStudentPhoto);
                        if (ivPhoto != null) {
                            AvatarLoader.load(ivPhoto, user.photoBase64, user.photoUrl);
                        }
                    }
                });

        // Load student profile
        FirestoreHelper.getInstance().studentDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    Student student = doc.toObject(Student.class);
                    if (student == null) {
                        SnackbarHelper.show(this, "Profile not found.");
                        return;
                    }

                    TextView tvSchool = findViewById(R.id.tvSchool);
                    TextView tvCourse = findViewById(R.id.tvCourse);
                    TextView tvYearLevel = findViewById(R.id.tvYearLevel);
                    TextView tvResumeStatus = findViewById(R.id.tvResumeStatus);
                    MaterialButton btnOpenResume = findViewById(R.id.btnOpenResume);
                    ChipGroup cgSkills = findViewById(R.id.cgSkills);
                    ChipGroup cgSchedule = findViewById(R.id.cgSchedule);

                    if (tvSchool != null) tvSchool.setText(!TextUtils.isEmpty(student.school) ? student.school : "—");
                    if (tvCourse != null) tvCourse.setText(student.course != null ? student.course : "—");
                    if (tvYearLevel != null) tvYearLevel.setText(student.yearLevel != null ? student.yearLevel : "—");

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

                    if (tvResumeStatus != null) {
                        boolean hasResume = !TextUtils.isEmpty(student.resumeUrl);
                        tvResumeStatus.setText(hasResume ? "Resume uploaded" : "No resume uploaded");
                        tvResumeStatus.setTextColor(getColor(hasResume ? R.color.secondary_dark : R.color.text_secondary));
                        if (btnOpenResume != null) {
                            btnOpenResume.setVisibility(hasResume ? View.VISIBLE : View.GONE);
                            if (hasResume) {
                                btnOpenResume.setOnClickListener(v ->
                                        com.example.studentcareerhub.ui.common.DocumentViewerActivity.open(
                                                this, student.resumeUrl, "Applicant Resume"));
                            }
                        }
                    }
                })
                .addOnFailureListener(e ->
                        SnackbarHelper.show(this, getString(R.string.error_generic)));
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
        if (employerId == null || jobId == null) return;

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
