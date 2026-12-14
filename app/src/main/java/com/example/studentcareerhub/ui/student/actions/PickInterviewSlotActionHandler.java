package com.example.studentcareerhub.ui.student.actions;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;

/**
 * Stage 0 stub handler (owned by Track F). Returns false from {@code isAvailable} until Track F implements it.
 */
public class PickInterviewSlotActionHandler implements ApplicationActionHandler {
    @NonNull @Override public String label() { return "Pick interview slot"; }
    @Override public boolean isAvailable(@Nullable Application application, @NonNull String role) { return false; }
    @Override public void perform(@NonNull Context context, @NonNull Application application) {}
}
