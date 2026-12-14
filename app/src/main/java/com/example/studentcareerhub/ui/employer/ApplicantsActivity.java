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
import com.example.studentcareerhub.util.AuthHelper;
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

        com.example.studentcareerhub.util.ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot());
        if (jobTitle != null && !jobTitle.isEmpty()) {
            binding.tvJobTitle.setText("Applicants for " + jobTitle);
        } else {
            binding.tvJobTitle.setText("Applicants");
        }

        adapter = new ApplicantAdapter(this);
        binding.rvApplicants.setLayoutManager(new LinearLayoutManager(this));
        binding.rvApplicants.setAdapter(adapter);

        loadApplicants();
    }

    private void loadApplicants() {
        if (jobId == null) return;
        String uid = AuthHelper.getCurrentUid();
        if (uid == null) {
            com.example.studentcareerhub.util.SnackbarHelper.show(
                    binding.getRoot(), getString(R.string.error_generic));
            return;
        }
        binding.progressBar.setVisibility(View.VISIBLE);

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("jobId", jobId)
                .whereEqualTo("employerId", uid)
                .get()
                .addOnSuccessListener(querySnapshot -> {
                    binding.progressBar.setVisibility(View.GONE);
                    applicants.clear();
                    for (DocumentSnapshot doc : querySnapshot.getDocuments()) {
                        Application app = doc.toObject(Application.class);
                        if (app != null) {
                            applicants.add(app);
                        }
                    }

                    // Sort: pending first, then accepted, then rest
                    applicants.sort((a, b) -> {
                        int rankA = statusRank(a.status);
                        int rankB = statusRank(b.status);
                        return Integer.compare(rankA, rankB);
                    });

                    updateCounters();

                    adapter.setApplicants(applicants);
                    updateCounters();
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
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void updateCounters() {
        int pending = 0, accepted = 0, hired = 0;
        for (Application app : applicants) {
            if (AppConstants.STATUS_PENDING.equals(app.status) || AppConstants.STATUS_VIEWED.equals(app.status)) {
                pending++;
            } else if (AppConstants.STATUS_ACCEPTED.equals(app.status)) {
                accepted++;
            } else if (AppConstants.STATUS_HIRED.equals(app.status)) {
                hired++;
            }
        }
        binding.tvStatPending.setText(String.valueOf(pending));
        binding.tvStatAccepted.setText(String.valueOf(accepted));
        binding.tvStatHired.setText(String.valueOf(hired));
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
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_ID, application.jobId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_TITLE,
                application.jobTitle != null ? application.jobTitle : jobTitle);
        intent.putExtra(StudentProfileViewActivity.EXTRA_EMPLOYER_NAME, application.employerName);
        startActivity(intent);
    }

    @Override
    public void onMessage(Application application) {
        if (application == null || application.studentId == null || application.employerId == null || application.jobId == null) {
            return;
        }
        String sName = studentNames.getOrDefault(application.studentId, "Student");
        String jTitle = application.jobTitle != null ? application.jobTitle : jobTitle;

        ConversationHelper.OnConversationReadyCallback callback = new ConversationHelper.OnConversationReadyCallback() {
            @Override
            public void onReady(String conversationId) {
                Intent intent = new Intent(ApplicantsActivity.this, com.example.studentcareerhub.ui.chat.ChatActivity.class);
                intent.putExtra(com.example.studentcareerhub.ui.chat.ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
                String title = (jTitle != null && !jTitle.isEmpty()) ? sName + " · " + jTitle : sName;
                intent.putExtra(com.example.studentcareerhub.ui.chat.ChatActivity.EXTRA_CHAT_TITLE, title);
                startActivity(intent);
            }

            @Override
            public void onError(Exception e) {
                com.example.studentcareerhub.util.SnackbarHelper.show(
                        binding.getRoot(), getString(R.string.error_generic));
            }
        };

        if (application.employerName != null && !application.employerName.trim().isEmpty()) {
            ConversationHelper.getOrCreateConversation(
                    application.studentId, sName,
                    application.employerId, application.employerName.trim(),
                    application.jobId, jTitle, callback);
        } else {
            FirestoreHelper.getInstance().employerDoc(application.employerId).get()
                    .addOnSuccessListener(empDoc -> {
                        String bName = empDoc.getString("businessName");
                        String resolvedName = (bName != null && !bName.trim().isEmpty()) ? bName.trim() : "Employer";
                        ConversationHelper.getOrCreateConversation(
                                application.studentId, sName,
                                application.employerId, resolvedName,
                                application.jobId, jTitle, callback);
                    })
                    .addOnFailureListener(e -> com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(R.string.error_generic)));
        }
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
                com.example.studentcareerhub.util.SnackbarHelper.show(
                        binding.getRoot(), "Accepted — interview date set.");
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    @Override
    public void onReject(Application application) {
        if (application == null || application.applicationId == null) return;
        android.widget.EditText etReason = new android.widget.EditText(this);
        etReason.setHint("Optional reason (e.g., Schedule mismatch)");
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(etReason);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Reject Applicant")
                .setMessage("Are you sure you want to reject this applicant?")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Reject", (d, w) -> {
                    String reason = etReason.getText() != null ? etReason.getText().toString().trim() : "";
                    updateStatus(application, AppConstants.STATUS_REJECTED, null, reason);
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), "Applicant rejected.");
                })
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.error));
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
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), "Marked as hired!");
                })
                .show();
    }

    private void updateStatus(Application application, String newStatus, Date interviewDate) {
        updateStatus(application, newStatus, interviewDate, null);
    }

    private void updateStatus(Application application, String newStatus, Date interviewDate, String rejectReason) {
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
                    updateCounters();

                    // Auto-create conversation on VIEWED or ACCEPTED
                    if ((AppConstants.STATUS_VIEWED.equals(newStatus) || AppConstants.STATUS_ACCEPTED.equals(newStatus))
                            && application.studentId != null && application.employerId != null && application.jobId != null) {
                        String sName = studentNames.getOrDefault(application.studentId, "Student");
                        String jTitle = application.jobTitle != null ? application.jobTitle : jobTitle;
                        if (application.employerName != null && !application.employerName.trim().isEmpty()) {
                            ConversationHelper.getOrCreateConversation(
                                    application.studentId, sName,
                                    application.employerId, application.employerName.trim(),
                                    application.jobId, jTitle,
                                    new ConversationHelper.OnConversationReadyCallback() {
                                        @Override public void onReady(String conversationId) {}
                                        @Override public void onError(Exception e) {}
                                    });
                        } else {
                            FirestoreHelper.getInstance().employerDoc(application.employerId).get()
                                    .addOnSuccessListener(empDoc -> {
                                        String bName = empDoc.getString("businessName");
                                        String resolvedName = (bName != null && !bName.trim().isEmpty()) ? bName.trim() : "Employer";
                                        ConversationHelper.getOrCreateConversation(
                                                application.studentId, sName,
                                                application.employerId, resolvedName,
                                                application.jobId, jTitle,
                                                new ConversationHelper.OnConversationReadyCallback() {
                                                    @Override public void onReady(String conversationId) {}
                                                    @Override public void onError(Exception e) {}
                                                });
                                    });
                        }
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
                        String body = "Your application for " + jTitle + " is now " + newStatus + ".";
                        if (AppConstants.STATUS_REJECTED.equals(newStatus) && rejectReason != null && !rejectReason.isEmpty()) {
                            body += " Reason: " + rejectReason;
                        }
                        notif.put("body", body);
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
