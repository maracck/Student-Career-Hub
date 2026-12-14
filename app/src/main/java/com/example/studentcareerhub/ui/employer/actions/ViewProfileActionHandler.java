package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.employer.StudentProfileViewActivity;

/**
 * Employer action handler (owned by Track B) that opens {@link StudentProfileViewActivity}
 * for the selected applicant, triggering {@code markUnderReviewIfPending} and displaying
 * application content, verified badge, resume, status timeline, and report option.
 */
public class ViewProfileActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "View Profile";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        return application != null
                && AppConstants.ROLE_EMPLOYER.equals(role)
                && application.studentId != null
                && !application.studentId.trim().isEmpty();
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (application.studentId == null || application.studentId.trim().isEmpty()) {
            return;
        }
        Intent intent = new Intent(context, StudentProfileViewActivity.class);
        intent.putExtra(StudentProfileViewActivity.EXTRA_APPLICATION_ID, application.applicationId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, application.studentId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_ID, application.jobId);
        intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_TITLE, application.jobTitle);
        intent.putExtra(StudentProfileViewActivity.EXTRA_EMPLOYER_NAME, application.employerName);
        context.startActivity(intent);
    }
}
