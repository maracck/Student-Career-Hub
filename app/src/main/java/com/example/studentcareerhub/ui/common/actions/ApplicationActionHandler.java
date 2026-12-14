package com.example.studentcareerhub.ui.common.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.model.Application;

/**
 * Contract for per-action handler classes registered in
 * {@code ApplicantActionRegistry} and {@code StudentApplicationActionRegistry}.
 * Each handler lives in its own file owned by its assigned track.
 */
public interface ApplicationActionHandler {

    @NonNull
    String label();

    boolean isAvailable(@Nullable Application application, @NonNull String role);

    void perform(@NonNull Context context, @NonNull Application application);
}
