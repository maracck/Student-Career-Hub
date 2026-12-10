package com.example.studentcareerhub.ui.employer;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityApplicantsBinding;
import com.example.studentcareerhub.ui.adapter.ApplicantAdapter;
import com.example.studentcareerhub.util.ConversationHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shows all applicants for a specific job. Employer can mark VIEWED, ACCEPTED (with interview date),
 * REJECTED, or HIRED.
 */
public class ApplicantsActivity extends AppCompatActivity implements ApplicantAdapter.OnApplicantActionListener {

    public static final String EXTRA_JOB_ID = "extra_job_id";
    public static final String EXTRA_JOB_TITLE = "extra_job_title";

    private ActivityApplicantsBinding binding;
    private ApplicantAdapter adapter;
    private final List<Application> applicants = new ArrayList<>();
    private final Map<String, String> studentNames = new HashMap<>();
    private String jobId;
    private String jobTitle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityApplicantsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        jobTitle = getIntent().getStringExtra(EXTRA_JOB_TITLE);

        if (jobId == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        if (jobTitle != null && !jobTitle.isEmpty()) {
            binding.tvJobTitle.setText(jobTitle);
        }

        adapter = new ApplicantAdapter(this);
        binding.rvApplicants.setLayoutManager(new LinearLayoutManager(this));
        binding.rvApplicants.setAdapter(adapter);

        loadApplicants();
    }

    private void loadApplicants() {
        if (jobId == null) return;
        binding.progressBar.setVisibility(View.VISIBLE);

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("jobId", jobId)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    binding.progressBar.setVisibility(View.GONE);
                    applicants.clear();
                    int pending = 0, accepted = 0, hired = 0;

                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app != null) {
                            applicants.add(app);
                            if (AppConstants.STATUS_PENDING.equals(app.status)) pending++;
                            else if (AppConstants.STATUS_ACCEPTED.equals(app.status)) accepted++;
                            else if (AppConstants.STATUS_HIRED.equals(app.status)) hired++;
                        }
                    }

                    // Sort: pending first, then accepted, then rest
                    applicants.sort((a, b) -> {
                        int rankA = statusRank(a.status);
                        int rankB = statusRank(b.status);
                        return Integer.compare(rankA, rankB);
                    });

                    binding.tvStatPending.setText(String.valueOf(pending));
                    binding.tvStatAccepted.setText(String.valueOf(accepted));
                    binding.tvStatHired.setText(String.valueOf(hired));

                    adapter.setApplicants(applicants);
                    binding.tvEmpty.setVisibility(applicants.isEmpty() ? View.VISIBLE : View.GONE);
                    binding.rvApplicants.setVisibility(applicants.isEmpty() ? View.GONE : View.VISIBLE);

                    // Fetch student names & auto-mark PENDING as VIEWED
                    for (Application app : applicants) {
                        if (app.studentId != null && !studentNames.containsKey(app.studentId)) {
                            FirestoreHelper.getInstance().userDoc(app.studentId).get()
                                    .addOnSuccessListener(userDoc -> {
                                        String name = userDoc.getString("name");
                                        if (name != null && !name.trim().isEmpty()) {
                                            studentNames.put(app.studentId, name.trim());
                                            adapter.setStudentName(app.studentId, name.trim());
                                        }
                                    });
                        }
                        if (AppConstants.STATUS_PENDING.equals(app.status) && app.applicationId != null) {
                            updateStatus(app, AppConstants.STATUS_VIEWED, null);
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private int statusRank(String status) {
        if (AppConstants.STATUS_PENDING.equals(status)) return 0;
        if (AppConstants.STATUS_VIEWED.equals(status)) return 1;
        if (AppConstants.STATUS_ACCEPTED.equals(status)) return 2;
        if (AppConstants.STATUS_HIRED.equals(status)) return 3;
        return 4; // REJECTED last
    }

    @Override
    public void onViewProfile(Application application) {
        if (application == null || application.studentId == null) return;
        Intent intent = new Intent(this, StudentProfileViewActivity.class);
        intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, application.studentId);
        startActivity(intent);
    }

    @Override
    public void onAccept(Application application) {
        if (application == null || application.applicationId == null) return;

        // Show date + time picker for interview
        Calendar cal = Calendar.getInstance();
        new DatePickerDialog(this, (view, year, month, day) -> {
            new TimePickerDialog(this, (timeView, hour, minute) -> {
                Calendar interview = Calendar.getInstance();
                interview.set(year, month, day, hour, minute, 0);
                interview.set(Calendar.MILLISECOND, 0);
                updateStatus(application, AppConstants.STATUS_ACCEPTED, interview.getTime());
                Toast.makeText(this, "Accepted — interview date set.", Toast.LENGTH_SHORT).show();
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    @Override
    public void onReject(Application application) {
        if (application == null || application.applicationId == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Reject Applicant")
                .setMessage("Are you sure you want to reject this applicant?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (d, w) -> {
                    updateStatus(application, AppConstants.STATUS_REJECTED, null);
                    Toast.makeText(this, "Applicant rejected.", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    @Override
    public void onHire(Application application) {
        if (application == null || application.applicationId == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Mark as Hired")
                .setMessage("Confirm that you are hiring this applicant?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.confirm, (d, w) -> {
                    updateStatus(application, AppConstants.STATUS_HIRED, null);
                    Toast.makeText(this, "Marked as hired!", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void updateStatus(Application application, String newStatus, Date interviewDate) {
        if (application.applicationId == null) return;

        java.util.Map<String, Object> updates = new java.util.HashMap<>();
        updates.put("status", newStatus);
        if (interviewDate != null) {
            updates.put("interviewDate", interviewDate);
        }

        FirestoreHelper.getInstance().applicationsCol()
                .document(application.applicationId)
                .update(updates)
                .addOnSuccessListener(unused -> {
                    // Update local list and refresh
                    for (Application a : applicants) {
                        if (application.applicationId.equals(a.applicationId)) {
                            a.status = newStatus;
                            if (interviewDate != null) {
                                a.interviewDate = interviewDate;
                            }
                            break;
                        }
                    }
                    adapter.setApplicants(applicants);

                    // Auto-create conversation on VIEWED or ACCEPTED
                    if ((AppConstants.STATUS_VIEWED.equals(newStatus) || AppConstants.STATUS_ACCEPTED.equals(newStatus))
                            && application.studentId != null && application.employerId != null && application.jobId != null) {
                        String sName = studentNames.getOrDefault(application.studentId, "Student");
                        String eName = application.employerName != null ? application.employerName : "Employer";
                        String jTitle = application.jobTitle != null ? application.jobTitle : jobTitle;
                        ConversationHelper.getOrCreateConversation(
                                application.studentId, sName,
                                application.employerId, eName,
                                application.jobId, jTitle,
                                new ConversationHelper.OnConversationReadyCallback() {
                                    @Override public void onReady(String conversationId) {}
                                    @Override public void onError(Exception e) {}
                                });
                    }

                    // Write in-app notification for student on key status changes
                    if ((AppConstants.STATUS_ACCEPTED.equals(newStatus)
                            || AppConstants.STATUS_REJECTED.equals(newStatus)
                            || AppConstants.STATUS_HIRED.equals(newStatus))
                            && application.studentId != null) {
                        Map<String, Object> notif = new HashMap<>();
                        notif.put("userId", application.studentId);
                        notif.put("type", "STATUS_CHANGE");
                        notif.put("title", "Application " + newStatus);
                        String jTitle = application.jobTitle != null ? application.jobTitle : "your application";
                        notif.put("body", "Your application for " + jTitle + " is now " + newStatus + ".");
                        notif.put("read", false);
                        notif.put("createdAt", new Date());
                        FirestoreHelper.getInstance().notificationsCol().add(notif);
                    }
                })
                .addOnFailureListener(e -> {
                    // Silently fail on auto-view; show for explicit actions
                    if (!AppConstants.STATUS_VIEWED.equals(newStatus)) {
                        Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                    }
                });
    }
}
