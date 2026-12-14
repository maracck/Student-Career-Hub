package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityApplicantsBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.adapter.ApplicantAdapter;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Frozen Stage 0 screen showing applicants for a specific job.
 * Action buttons are populated exclusively via {@code ApplicantActionRegistry}.
 * Opening this list never auto-marks applications as viewed/under-review; that transition
 * occurs in {@link StudentProfileViewActivity} when the employer opens a specific profile.
 */
public class ApplicantsActivity extends AppCompatActivity
        implements ApplicantAdapter.OnApplicantInteractionListener {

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

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot());
        if (jobTitle != null && !jobTitle.isEmpty()) {
            binding.tvJobTitle.setText("Applicants for " + jobTitle);
        } else {
            binding.tvJobTitle.setText("Applicants");
        }

        adapter = new ApplicantAdapter(this);
        binding.rvApplicants.setLayoutManager(new LinearLayoutManager(this));
        binding.rvApplicants.setAdapter(adapter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadApplicants();
    }

    private void loadApplicants() {
        if (jobId == null) return;
        String uid = AuthHelper.getCurrentUid();
        if (uid == null) {
            SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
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
                        Application application = doc.toObject(Application.class);
                        if (application != null) {
                            application.applicationId = doc.getId();
                            applicants.add(application);
                            ApplicationService.getInstance().expireOfferIfPast(application);
                        }
                    }

                    applicants.sort((a, b) -> Integer.compare(statusRank(a.status), statusRank(b.status)));

                    adapter.setApplicants(applicants);
                    updateCounters();
                    binding.tvEmpty.setVisibility(applicants.isEmpty() ? View.VISIBLE : View.GONE);
                    binding.rvApplicants.setVisibility(applicants.isEmpty() ? View.GONE : View.VISIBLE);

                    for (Application application : applicants) {
                        if (application.studentId != null && !studentNames.containsKey(application.studentId)) {
                            FirestoreHelper.getInstance().userDoc(application.studentId).get()
                                    .addOnSuccessListener(userDoc -> {
                                        String name = userDoc.getString("name");
                                        if (name != null && !name.trim().isEmpty()) {
                                            studentNames.put(application.studentId, name.trim());
                                            adapter.setStudentName(application.studentId, name.trim());
                                        }
                                    });
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void updateCounters() {
        int pending = 0;
        int interview = 0;
        int hired = 0;
        for (Application application : applicants) {
            String status = application.status;
            if (AppConstants.STATUS_PENDING.equals(status)
                    || AppConstants.STATUS_UNDER_REVIEW.equals(status)
                    || AppConstants.STATUS_VIEWED.equals(status)
                    || AppConstants.STATUS_SHORTLISTED.equals(status)
                    || AppConstants.STATUS_ON_HOLD.equals(status)) {
                pending++;
            } else if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(status)
                    || AppConstants.STATUS_INTERVIEW_DONE.equals(status)
                    || AppConstants.STATUS_OFFERED.equals(status)
                    || AppConstants.STATUS_OFFER_ACCEPTED.equals(status)
                    || AppConstants.STATUS_ACCEPTED.equals(status)) {
                interview++;
            } else if (AppConstants.STATUS_HIRED.equals(status)
                    || AppConstants.STATUS_ACTIVE.equals(status)) {
                hired++;
            }
        }
        binding.tvStatPending.setText(String.valueOf(pending));
        binding.tvStatAccepted.setText(String.valueOf(interview));
        binding.tvStatHired.setText(String.valueOf(hired));
    }

    private int statusRank(String status) {
        if (status == null) return 99;
        switch (status) {
            case AppConstants.STATUS_PENDING:             return 0;
            case AppConstants.STATUS_UNDER_REVIEW:
            case AppConstants.STATUS_VIEWED:              return 1;
            case AppConstants.STATUS_SHORTLISTED:         return 2;
            case AppConstants.STATUS_ON_HOLD:             return 3;
            case AppConstants.STATUS_INTERVIEW_SCHEDULED:
            case AppConstants.STATUS_ACCEPTED:            return 4;
            case AppConstants.STATUS_INTERVIEW_DONE:      return 5;
            case AppConstants.STATUS_OFFERED:             return 6;
            case AppConstants.STATUS_OFFER_ACCEPTED:      return 7;
            case AppConstants.STATUS_HIRED:               return 8;
            case AppConstants.STATUS_ACTIVE:              return 9;
            case AppConstants.STATUS_ENDED:               return 10;
            default:                                      return 11;
        }
    }

    @Override
    public void onApplicantSelected(@NonNull Application application) {
        if (application.studentId == null) return;
        Intent intent = new Intent(this, StudentProfileViewActivity.class);
        intent.putExtra(StudentProfileViewActivity.EXTRA_APPLICATION_ID, application.applicationId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, application.studentId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_ID, application.jobId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_TITLE,
                application.jobTitle != null ? application.jobTitle : jobTitle);
        intent.putExtra(StudentProfileViewActivity.EXTRA_EMPLOYER_NAME, application.employerName);
        startActivity(intent);
    }
}
