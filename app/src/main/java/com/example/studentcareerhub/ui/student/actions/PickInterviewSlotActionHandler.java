package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.ui.interview.StudentInterviewActivity;

/**
 * Track F student action handler: opens {@link StudentInterviewActivity} to
 * review interview
 * rounds, inspect schedule conflict warnings, pick a slot, set reminders, and
 * export {@code .ics}.
 */
public class PickInterviewSlotActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Pick interview slot";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_STUDENT.equals(role) || application == null) {
            return false;
        }
        if (!AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status)) {
            return false;
        }
        return !ApplicationStatusRules.isFinalStatus(application.status);
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        if (TextUtils.isEmpty(application.applicationId)) {
            return;
        }
        StudentInterviewActivity.start(context, application.applicationId);
    }
}
