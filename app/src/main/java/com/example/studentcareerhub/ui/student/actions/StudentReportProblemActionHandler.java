package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.support.ProblemThreadActivity;

/**
 * Student-side "Report a problem" application action handler (Track P).
 * Opens {@link ProblemThreadActivity} prefilled with the application, job, and employer context.
 */
public class StudentReportProblemActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Report a problem";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        return application != null
                && AppConstants.ROLE_STUDENT.equals(role)
                && application.applicationId != null
                && !application.applicationId.trim().isEmpty();
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        ProblemThreadActivity.startForApplication(context, null, application);
    }
}
