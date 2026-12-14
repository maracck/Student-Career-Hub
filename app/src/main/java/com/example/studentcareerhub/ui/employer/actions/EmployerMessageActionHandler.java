package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;
import com.example.studentcareerhub.util.ConversationHelper;

/**
 * Track F employer action handler: opens or creates the matching conversation
 * (linked with
 * {@code applicationId}) in the existing {@code ChatActivity}.
 */
public class EmployerMessageActionHandler implements ApplicationActionHandler {

    @NonNull
    @Override
    public String label() {
        return "Message";
    }

    @Override
    public boolean isAvailable(@Nullable Application application, @NonNull String role) {
        if (!AppConstants.ROLE_EMPLOYER.equals(role) || application == null) {
            return false;
        }
        if (isBlank(application.studentId) || isBlank(application.jobId)) {
            return false;
        }
        return !ApplicationStatusRules.isFinalStatus(application.status);
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }

    @Override
    public void perform(@NonNull Context context, @NonNull Application application) {
        ConversationHelper.openConversationForApplication(context, application);
    }
}
