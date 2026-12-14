package com.example.studentcareerhub.ui.student;

import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionJobDetailApplyBinding;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.ProfileCompletionUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Apply section of {@link JobDetailActivity} (owned by Track B).
 */
public class JobDetailApplySection {

    private final AppCompatActivity activity;
    private final SectionJobDetailApplyBinding binding;
    private final View rootView;

    @Nullable private Job currentJob;
    @Nullable private Student currentStudent;

    public JobDetailApplySection(
            @NonNull AppCompatActivity activity,
            @NonNull SectionJobDetailApplyBinding binding,
            @NonNull View rootView) {
        this.activity = activity;
        this.binding = binding;
        this.rootView = rootView;
    }

    public void setCurrentJob(@Nullable Job job) {
        this.currentJob = job;
    }

    public void setCurrentStudent(@Nullable Student student) {
        this.currentStudent = student;
    }

    public void setupApplyButton() {
        binding.btnApply.setOnClickListener(v -> {
            if (currentJob == null) return;

            if (!AuthHelper.isLoggedIn()) {
                SnackbarHelper.show(rootView, "Please sign in to apply.");
                return;
            }

            if (!ProfileCompletionUtil.isComplete(currentStudent)) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Complete Your Profile")
                        .setMessage(ProfileCompletionUtil.getMissingFieldsMessage(currentStudent))
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            if (!currentJob.isVerified) {
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Unverified Employer")
                        .setMessage(
                                "This employer has not been verified yet. Please exercise caution and verify job details before sharing sensitive information.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Proceed Anyway", (dialog, which) -> submitApplication())
                        .show();
                return;
            }

            submitApplication();
        });
    }

    private void submitApplication() {
        String uid = AuthHelper.getCurrentUid();
        if (uid == null || currentJob == null || currentJob.jobId == null) return;

        binding.btnApply.setEnabled(false);

        FirestoreHelper.getInstance().applicationsCol()
                .whereEqualTo("jobId", currentJob.jobId)
                .whereEqualTo("studentId", uid)
                .get()
                .addOnSuccessListener(query -> {
                    if (!query.isEmpty()) {
                        Toast.makeText(activity, "You have already applied for this job.", Toast.LENGTH_SHORT).show();
                        binding.btnApply.setText(R.string.already_applied);
                        return;
                    }

                    Application application = new Application();
                    application.jobId = currentJob.jobId;
                    application.jobTitle = currentJob.title;
                    application.employerName = currentJob.employerName;
                    application.studentId = uid;
                    application.employerId = currentJob.employerId;
                    application.status = AppConstants.STATUS_PENDING;
                    application.copyScheduleSnapshotFrom(currentJob);

                    FirestoreHelper.getInstance().applicationsCol()
                            .add(application)
                            .addOnSuccessListener(ref -> {
                                Toast.makeText(activity, R.string.application_submitted, Toast.LENGTH_SHORT).show();
                                binding.btnApply.setText(R.string.already_applied);
                                binding.btnApply.setEnabled(false);
                            })
                            .addOnFailureListener(e -> {
                                SnackbarHelper.show(rootView, activity.getString(R.string.error_generic));
                                binding.btnApply.setEnabled(true);
                            });
                })
                .addOnFailureListener(e -> {
                    SnackbarHelper.show(rootView, activity.getString(R.string.error_generic));
                    binding.btnApply.setEnabled(true);
                });
    }
}
