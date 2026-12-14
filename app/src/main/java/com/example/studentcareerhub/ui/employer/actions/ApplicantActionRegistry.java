package com.example.studentcareerhub.ui.employer.actions;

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
 * Frozen Stage 0 registry of all employer-side application action handlers.
 * Tracks implement their own handler files; this registry is not edited by feature tracks.
 */
public final class ApplicantActionRegistry {

    private static final List<ApplicationActionHandler> HANDLERS = Collections.unmodifiableList(Arrays.asList(
            new ViewProfileActionHandler(),
            new EmployerMessageActionHandler(),
            new ShortlistActionHandler(),
            new PutOnHoldActionHandler(),
            new ScheduleInterviewActionHandler(),
            new CancelInterviewActionHandler(),
            new MarkInterviewDoneActionHandler(),
            new MarkNoShowActionHandler(),
            new SendOfferActionHandler(),
            new RescindOfferActionHandler(),
            new ConfirmHireActionHandler(),
            new MarkStartedActionHandler(),
            new CancelHireActionHandler(),
            new EndEmploymentActionHandler(),
            new ReopenSlotActionHandler(),
            new RejectActionHandler(),
            new EmployerReportProblemActionHandler()
    ));

    private ApplicantActionRegistry() {}

    @NonNull
    public static List<ApplicationActionHandler> getAllHandlers() {
        return HANDLERS;
    }

    @NonNull
    public static List<ApplicationActionHandler> getAvailableHandlers(@Nullable Application application) {
        List<ApplicationActionHandler> available = new ArrayList<>();
        if (application == null) return available;
        for (ApplicationActionHandler handler : HANDLERS) {
            if (handler.isAvailable(application, AppConstants.ROLE_EMPLOYER)) {
                available.add(handler);
            }
        }
        return available;
    }
}
