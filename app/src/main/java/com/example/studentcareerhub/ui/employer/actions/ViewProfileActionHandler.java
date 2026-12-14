package com.example.studentcareerhub.ui.employer.actions;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;

/**
 * Stage 0 stub handler (owned by Track B). Returns false from {@code isAvailable} until Track B implements it.
 */
public class ViewProfileActionHandler implements ApplicationActionHandler {
    @NonNull @Override public String label() { return "View Profile"; }
    @Override public boolean isAvailable(@Nullable Application application, @NonNull String role) { return false; }
    @Override public void perform(@NonNull Context context, @NonNull Application application) {}
}
