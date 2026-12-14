package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.support.ProblemThreadActivity;

/**
 * Employer-side "Report a problem" application action handler (Track P).
 * Opens {@link ProblemThreadActivity} prefilled with the application, job, and student context.
 */
public class EmployerReportProblemActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Report a problem";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        return application != null
                && AppConstants.ROLE_EMPLOYER.equals(role)
                && application.applicationId != null
                && !application.applicationId.trim().isEmpty();
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        ProblemThreadActivity.startForApplication(context, null, application);
    }
}
