package com.example.studentcareerhub.ui.employer;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

/**
 * Read-only view of a student's profile for employers reviewing applicants.
 */
public class StudentProfileViewActivity extends AppCompatActivity {

    public static final String EXTRA_STUDENT_ID = "extra_student_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_student_profile_view);

        String studentId = getIntent().getStringExtra(EXTRA_STUDENT_ID);
        if (studentId == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        loadProfile(studentId);
    }

    private void loadProfile(String studentId) {
        // Load user info (name)
        FirestoreHelper.getInstance().userDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    User user = doc.toObject(User.class);
                    if (user != null && user.name != null) {
                        TextView tvName = findViewById(R.id.tvStudentName);
                        if (tvName != null) tvName.setText(user.name);
                    }
                });

        // Load student profile
        FirestoreHelper.getInstance().studentDoc(studentId).get()
                .addOnSuccessListener(doc -> {
                    Student student = doc.toObject(Student.class);
                    if (student == null) {
                        Toast.makeText(this, "Profile not found.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    TextView tvCourse = findViewById(R.id.tvCourse);
                    TextView tvYearLevel = findViewById(R.id.tvYearLevel);
                    TextView tvResumeStatus = findViewById(R.id.tvResumeStatus);
                    ChipGroup cgSkills = findViewById(R.id.cgSkills);
                    ChipGroup cgSchedule = findViewById(R.id.cgSchedule);

                    if (tvCourse != null) tvCourse.setText(student.course != null ? student.course : "—");
                    if (tvYearLevel != null) tvYearLevel.setText(student.yearLevel != null ? student.yearLevel : "—");

                    if (cgSkills != null) {
                        cgSkills.removeAllViews();
                        if (student.skills != null) {
                            for (String skill : student.skills) {
                                Chip chip = new Chip(this);
                                chip.setText(skill);
                                chip.setClickable(false);
                                chip.setCheckable(false);
                                cgSkills.addView(chip);
                            }
                        }
                    }

                    if (cgSchedule != null) {
                        cgSchedule.removeAllViews();
                        if (student.scheduleAvailable != null) {
                            for (String tag : student.scheduleAvailable) {
                                Chip chip = new Chip(this);
                                chip.setText(tag);
                                chip.setClickable(false);
                                chip.setCheckable(false);
                                cgSchedule.addView(chip);
                            }
                        }
                    }

                    if (tvResumeStatus != null) {
                        boolean hasResume = !TextUtils.isEmpty(student.resumeUrl);
                        tvResumeStatus.setText(hasResume ? "Resume uploaded" : "No resume uploaded");
                        tvResumeStatus.setTextColor(getColor(hasResume ? R.color.secondary : R.color.text_placeholder));
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show());
    }
}
