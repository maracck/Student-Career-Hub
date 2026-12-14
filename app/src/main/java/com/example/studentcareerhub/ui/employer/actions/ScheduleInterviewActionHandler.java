package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.interview.EmployerInterviewActivity;

/**
 * Track F employer action handler: opens {@link EmployerInterviewActivity} to
 * propose
 * multi-round interviews, handle reschedule requests, and record private
 * interview feedback.
 */
public class ScheduleInterviewActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Schedule interview";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        if (AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
            return true;
        }
        return ApplicationStatusRules.canTransition(
                application.status,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                role);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }
        EmployerInterviewActivity.start(context, application.applicationId);
    }
}
