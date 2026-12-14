package com.example.studentcareerhub.ui.student.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.ui.common.actions.ApplicationActionHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Frozen Stage 0 registry of all student-side application action handlers.
 * Tracks implement their own handler files; this registry is not edited by feature tracks.
 */
public final class StudentApplicationActionRegistry {

    private static final List<ApplicationActionHandler> HANDLERS = Collections.unmodifiableList(Arrays.asList(
            new StudentMessageActionHandler(),
            new PickInterviewSlotActionHandler(),
            new RequestRescheduleActionHandler(),
            new DeclineInterviewActionHandler(),
            new ViewOfferActionHandler(),
            new ViewOfferRecordActionHandler(),
            new BackOutBeforeStartActionHandler(),
            new ResignActionHandler(),
            new AskForUpdateActionHandler(),
            new WithdrawActionHandler(),
            new StudentReportProblemActionHandler()
    ));

    private StudentApplicationActionRegistry() {}

    @NonNull
    public static List<ApplicationActionHandler> getAllHandlers() {
        return HANDLERS;
    }

    @NonNull
    public static List<ApplicationActionHandler> getAvailableHandlers(@Nullable Application application) {
        List<ApplicationActionHandler> available = new ArrayList<>();
        if (application == null) return available;
        for (ApplicationActionHandler handler : HANDLERS) {
            if (handler.isAvailable(application, AppConstants.ROLE_STUDENT)) {
                available.add(handler);
            }
        }
        return available;
    }
}
