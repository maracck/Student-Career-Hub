package com.example.studentcareerhub.ui.interview;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityStudentInterviewBinding;
import com.example.studentcareerhub.databinding.ItemInterviewRoundStudentBinding;
import com.example.studentcareerhub.service.interview.IcsCalendarExporter;
import com.example.studentcareerhub.service.interview.InterviewReminderScheduler;
import com.example.studentcareerhub.service.interview.InterviewService;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.StudentScheduleLoader;
import com.example.studentcareerhub.ui.student.actions.DeclineInterviewActionHandler;
import com.example.studentcareerhub.ui.student.actions.RequestRescheduleActionHandler;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Student screen for reviewing multi-round interview details, checking schedule conflicts when
 * picking a proposed slot, scheduling local WorkManager reminders, exporting {@code .ics} files,
 * requesting a reschedule, or declining the interview. Never displays {@code privateEmployerFeedback}.
 */
public class StudentInterviewActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    private ActivityStudentInterviewBinding binding;
    private String applicationId;
    @Nullable private Application application;
    @Nullable private Student currentStudent;
    private final List<Application> studentApplications = new ArrayList<>();
    private final List<ScheduleConflictChecker.InterviewSlot> otherInterviewSlots = new ArrayList<>();
    private final List<Interview> rounds = new ArrayList<>();
    private final SimpleDateFormat slotFormatter =
            new SimpleDateFormat("EEE, MMM d, yyyy 'at' h:mm a", Locale.getDefault());

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (!granted) {
                            SnackbarHelper.showLong(binding.getRoot(),
                                    "Notification permission denied. You can still export the interview to your calendar (.ics).");
                        }
                    });

    public static void start(@NonNull Context context, @NonNull String applicationId) {
        Intent intent = new Intent(context, StudentInterviewActivity.class);
        intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityStudentInterviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Interview Details");

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        if (TextUtils.isEmpty(applicationId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.btnRequestReschedule.setOnClickListener(v -> {
            if (application != null) {
                new RequestRescheduleActionHandler().perform(this, application);
            }
        });
        binding.btnDeclineInterview.setOnClickListener(v -> {
            if (application != null) {
                new DeclineInterviewActionHandler().perform(this, application);
            }
        });

        loadAllInterviewData();
    }

    public void refreshInterviewScreen() {
        loadAllInterviewData();
    }

    private void loadAllInterviewData() {
        binding.progressBar.setVisibility(View.VISIBLE);
        FirestoreHelper.getInstance().applicationDoc(applicationId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    Application loaded = doc.toObject(Application.class);
                    if (loaded == null) {
                        binding.progressBar.setVisibility(View.GONE);
                        Toast.makeText(this, "Application not found.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    loaded.applicationId = doc.getId();
                    this.application = loaded;

                    binding.tvApplicationSummary.setText(
                            !TextUtils.isEmpty(loaded.jobTitle) ? loaded.jobTitle : "Job Interview");
                    String employerLabel = !TextUtils.isEmpty(loaded.employerName)
                            ? loaded.employerName + " · " : "";
                    binding.tvApplicationSubtitle.setText(employerLabel
                            + AppConstants.getStudentStatusLabel(loaded.status));

                    boolean isInterviewActive = AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(loaded.status);
                    binding.layoutBottomActions.setVisibility(isInterviewActive ? View.VISIBLE : View.GONE);

                    loadRoundsAndStudentConflicts();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to load application: " + e.getMessage());
                });
    }

    private void loadRoundsAndStudentConflicts() {
        InterviewService.loadRounds(applicationId, new InterviewService.RoundsCallback() {
            @Override
            public void onLoaded(@NonNull List<Interview> loadedRounds) {
                if (isFinishing() || isDestroyed()) return;
                rounds.clear();
                rounds.addAll(loadedRounds);

                StudentScheduleLoader.loadForCurrentStudent(new StudentScheduleLoader.LoadCallback() {
                    @Override
                    public void onLoaded(
                            @Nullable Student student,
                            @NonNull List<Application> applications) {
                        if (isFinishing() || isDestroyed()) return;
                        currentStudent = student;
                        studentApplications.clear();
                        studentApplications.addAll(applications);

                        InterviewService.loadOtherBookedInterviewSlots(
                                applicationId,
                                studentApplications,
                                otherSlots -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.progressBar.setVisibility(View.GONE);
                                    otherInterviewSlots.clear();
                                    otherInterviewSlots.addAll(otherSlots);
                                    renderRounds();
                                });
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        renderRounds();
                    }
                });
            }

            @Override
            public void onError(@NonNull Exception exception) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                SnackbarHelper.showLong(binding.getRoot(),
                        "Failed to load interview rounds: " + exception.getMessage());
            }
        });
    }

    private void renderRounds() {
        binding.containerRounds.removeAllViews();
        if (rounds.isEmpty()) {
            binding.tvEmptyRounds.setVisibility(View.VISIBLE);
            return;
        }
        binding.tvEmptyRounds.setVisibility(View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (Interview round : rounds) {
            ItemInterviewRoundStudentBinding itemBinding =
                    ItemInterviewRoundStudentBinding.inflate(
                            inflater, binding.containerRounds, false);

            itemBinding.tvRoundTitle.setText("Round " + round.roundNumber
                    + " · " + Interview.getModeLabel(round.mode));
            itemBinding.tvRoundStatus.setText(Interview.getStatusLabel(round.status));

            StringBuilder details = new StringBuilder();
            if (!TextUtils.isEmpty(round.locationOrLink)) {
                details.append("Location / Link: ").append(round.locationOrLink.trim()).append("\n");
            }
            if (!TextUtils.isEmpty(round.contactPerson)) {
                details.append("Contact Person: ").append(round.contactPerson.trim()).append("\n");
            }
            if (!TextUtils.isEmpty(round.whatToBring)) {
                details.append("What to Bring: ").append(round.whatToBring.trim()).append("\n");
            }
            details.append("Duration: ").append(round.getEffectiveDurationMinutes()).append(" minutes");
            itemBinding.tvRoundDetails.setText(details.toString().trim());

            if (!TextUtils.isEmpty(round.rescheduleNote)) {
                itemBinding.tvRescheduleNote.setVisibility(View.VISIBLE);
                itemBinding.tvRescheduleNote.setText(
                        "Your Reschedule Note: " + round.rescheduleNote.trim());
            } else {
                itemBinding.tvRescheduleNote.setVisibility(View.GONE);
            }

            boolean showSlotPicker = Interview.STATUS_PROPOSED.equals(round.status)
                    && round.proposedSlots != null
                    && !round.proposedSlots.isEmpty()
                    && application != null
                    && AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status);

            if (showSlotPicker) {
                itemBinding.layoutSlotPicker.setVisibility(View.VISIBLE);
                populateSlotPicker(itemBinding, round);
            } else {
                itemBinding.layoutSlotPicker.setVisibility(View.GONE);
            }

            if (round.selectedSlot != null && application != null) {
                itemBinding.layoutConfirmedSlot.setVisibility(View.VISIBLE);
                itemBinding.tvConfirmedSlotTime.setText(
                        "Confirmed: " + slotFormatter.format(round.selectedSlot));

                boolean isFutureConfirmed = Interview.STATUS_CONFIRMED.equals(round.status)
                        && round.selectedSlot.after(new Date());
                itemBinding.tvReminderBadge.setVisibility(isFutureConfirmed ? View.VISIBLE : View.GONE);
                itemBinding.btnRefreshReminder.setVisibility(isFutureConfirmed ? View.VISIBLE : View.GONE);
                itemBinding.btnRefreshReminder.setOnClickListener(v -> {
                    requestNotificationPermissionIfNeeded();
                    boolean scheduled = InterviewReminderScheduler.scheduleReminder(
                            this, application, round);
                    SnackbarHelper.show(binding.getRoot(),
                            scheduled
                                    ? "Interview reminder scheduled (1 hour before)."
                                    : "This interview time has already passed.");
                });
                itemBinding.btnExportIcs.setOnClickListener(
                        v -> IcsCalendarExporter.exportAndShare(this, application, round));
            } else {
                itemBinding.layoutConfirmedSlot.setVisibility(View.GONE);
            }

            binding.containerRounds.addView(itemBinding.getRoot());
        }
    }

    private void populateSlotPicker(
            @NonNull ItemInterviewRoundStudentBinding itemBinding,
            @NonNull Interview round) {
        itemBinding.rgProposedSlots.removeAllViews();
        List<Date> proposedSlots = round.proposedSlots;
        if (proposedSlots == null || proposedSlots.isEmpty()) return;

        final List<ScheduleConflictChecker.Result> conflictResults = new ArrayList<>();
        final int[] radioIds = new int[proposedSlots.size()];
        Date now = new Date();

        for (int index = 0; index < proposedSlots.size(); index++) {
            Date slot = proposedSlots.get(index);
            ScheduleConflictChecker.Result conflictResult =
                    ScheduleConflictChecker.checkInterviewSlot(
                            currentStudent,
                            applicationId,
                            slot,
                            round.getEffectiveDurationMinutes(),
                            studentApplications,
                            otherInterviewSlots,
                            now);
            conflictResults.add(conflictResult);

            RadioButton radioButton = new RadioButton(this);
            int id = View.generateViewId();
            radioButton.setId(id);
            radioIds[index] = id;
            radioButton.setText(slotFormatter.format(slot));
            radioButton.setTag(index);
            if (index == 0) {
                radioButton.setChecked(true);
            }
            itemBinding.rgProposedSlots.addView(radioButton);

            if (conflictResult.hasAnyFindings()) {
                TextView conflictView = new TextView(this);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                int leftMargin = (int) (32 * getResources().getDisplayMetrics().density);
                int bottomMargin = (int) (8 * getResources().getDisplayMetrics().density);
                params.setMargins(leftMargin, 2, 0, bottomMargin);
                conflictView.setLayoutParams(params);
                conflictView.setPadding(16, 10, 16, 10);
                conflictView.setText(conflictResult.describe());
                conflictView.setTextSize(12f);
                conflictView.setBackgroundColor(ContextCompat.getColor(this, R.color.warning_banner_bg));
                conflictView.setTextColor(ContextCompat.getColor(
                        this,
                        conflictResult.hasStrongWarnings()
                                ? R.color.error
                                : R.color.warning_banner_text));
                itemBinding.rgProposedSlots.addView(conflictView);
            }
        }

        itemBinding.btnConfirmSlot.setOnClickListener(v -> {
            int checkedId = itemBinding.rgProposedSlots.getCheckedRadioButtonId();
            int selectedIndex = -1;
            for (int index = 0; index < radioIds.length; index++) {
                if (radioIds[index] == checkedId) {
                    selectedIndex = index;
                    break;
                }
            }
            if (selectedIndex < 0 || selectedIndex >= proposedSlots.size()) {
                SnackbarHelper.show(binding.getRoot(), "Please choose a time slot first.");
                return;
            }
            Date chosenSlot = proposedSlots.get(selectedIndex);
            ScheduleConflictChecker.Result chosenConflicts = conflictResults.get(selectedIndex);

            if (chosenConflicts.hasAnyFindings()) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Schedule Overlap Warning")
                        .setMessage(chosenConflicts.describe()
                                + "\n\nDo you still want to confirm this interview slot?")
                        .setNegativeButton("Pick Another Slot", null)
                        .setPositiveButton("Confirm Anyway",
                                (dialog, which) -> performSlotConfirmation(round, chosenSlot))
                        .show();
            } else {
                performSlotConfirmation(round, chosenSlot);
            }
        });
    }

    private void performSlotConfirmation(@NonNull Interview round, @NonNull Date chosenSlot) {
        if (application == null) return;
        requestNotificationPermissionIfNeeded();
        binding.progressBar.setVisibility(View.VISIBLE);

        InterviewService.confirmSlot(
                this,
                application,
                round,
                chosenSlot,
                new InterviewService.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.show(binding.getRoot(),
                                "Interview slot confirmed and reminder scheduled.");
                        loadAllInterviewData();
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Failed to confirm slot: " + exception.getMessage());
                    }
                });
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }
}
