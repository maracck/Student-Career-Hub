package com.example.studentcareerhub.ui.interview;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Interview;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityEmployerInterviewBinding;
import com.example.studentcareerhub.databinding.ItemInterviewRoundEmployerBinding;
import com.example.studentcareerhub.service.ApplicationStatusRules;
import com.example.studentcareerhub.service.interview.IcsCalendarExporter;
import com.example.studentcareerhub.service.interview.InterviewService;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Employer screen for proposing multi-round interviews, handling reschedule requests, recording
 * private employer feedback, marking individual rounds completed, and exporting {@code .ics} files.
 */
public class EmployerInterviewActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    private ActivityEmployerInterviewBinding binding;
    private String applicationId;
    @Nullable private Application application;
    private final List<Interview> existingRounds = new ArrayList<>();
    private final List<Date> draftProposedSlots = new ArrayList<>();
    @Nullable private Interview rescheduleTargetRound;
    private final SimpleDateFormat slotFormatter =
            new SimpleDateFormat("EEE, MMM d, yyyy 'at' h:mm a", Locale.getDefault());

    public static void start(@NonNull Context context, @NonNull String applicationId) {
        Intent intent = new Intent(context, EmployerInterviewActivity.class);
        intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        if (!(context instanceof android.app.Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEmployerInterviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Manage Interviews");

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        if (TextUtils.isEmpty(applicationId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupModeHints();
        setupScheduleTargetToggle();
        binding.btnAddTimeSlot.setOnClickListener(v -> openDatePickerForSlot());
        binding.btnSubmitProposal.setOnClickListener(v -> submitInterviewProposal());

        loadApplicationAndRounds();
    }

    private void setupModeHints() {
        binding.rgInterviewMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rbModeOnline) {
                binding.tilLocationOrLink.setHint("Meeting link (e.g., Google Meet or Zoom URL)");
            } else if (checkedId == R.id.rbModePhone) {
                binding.tilLocationOrLink.setHint("Phone number or call instructions");
            } else {
                binding.tilLocationOrLink.setHint("Office address / venue");
            }
        });
    }

    private void setupScheduleTargetToggle() {
        binding.rgScheduleTarget.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rbUpdateReschedule && rescheduleTargetRound != null) {
                binding.tvFormTitle.setText(
                        "Propose New Slots for Round " + rescheduleTargetRound.roundNumber);
                prefillFormFromRound(rescheduleTargetRound);
            } else {
                int nextRoundNumber = existingRounds.size() + 1;
                binding.tvFormTitle.setText("Schedule Interview Round " + nextRoundNumber);
            }
        });
    }

    private void loadApplicationAndRounds() {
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

                    String jobTitle = !TextUtils.isEmpty(loaded.jobTitle)
                            ? loaded.jobTitle : "Job Application";
                    binding.tvApplicationSummary.setText(jobTitle);
                    binding.tvApplicationStatus.setText("Application Status: "
                            + AppConstants.getStudentStatusLabel(loaded.status));

                    InterviewService.loadRounds(applicationId, new InterviewService.RoundsCallback() {
                        @Override
                        public void onLoaded(@NonNull List<Interview> interviews) {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            existingRounds.clear();
                            existingRounds.addAll(interviews);
                            renderRounds();
                            configureProposalForm();
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            SnackbarHelper.showLong(binding.getRoot(),
                                    "Failed to load interview rounds: " + exception.getMessage());
                        }
                    });
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to load application: " + e.getMessage());
                });
    }

    private void renderRounds() {
        binding.containerRounds.removeAllViews();
        if (existingRounds.isEmpty()) {
            binding.tvRoundsHeading.setVisibility(View.GONE);
            return;
        }
        binding.tvRoundsHeading.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (Interview round : existingRounds) {
            ItemInterviewRoundEmployerBinding itemBinding =
                    ItemInterviewRoundEmployerBinding.inflate(
                            inflater, binding.containerRounds, false);
            itemBinding.tvRoundTitle.setText("Round " + round.roundNumber
                    + " · " + Interview.getModeLabel(round.mode));
            itemBinding.tvRoundStatus.setText(Interview.getStatusLabel(round.status));

            StringBuilder details = new StringBuilder();
            if (!TextUtils.isEmpty(round.locationOrLink)) {
                details.append("Location / Link: ").append(round.locationOrLink.trim()).append("\n");
            }
            if (!TextUtils.isEmpty(round.contactPerson)) {
                details.append("Contact: ").append(round.contactPerson.trim()).append("\n");
            }
            if (!TextUtils.isEmpty(round.whatToBring)) {
                details.append("What to bring: ").append(round.whatToBring.trim()).append("\n");
            }
            details.append("Duration: ").append(round.getEffectiveDurationMinutes()).append(" minutes");
            itemBinding.tvRoundDetails.setText(details.toString().trim());

            StringBuilder slotsText = new StringBuilder();
            if (round.selectedSlot != null) {
                slotsText.append("Confirmed Slot: ").append(slotFormatter.format(round.selectedSlot));
            } else if (round.proposedSlots != null && !round.proposedSlots.isEmpty()) {
                slotsText.append("Proposed Slots:");
                for (int index = 0; index < round.proposedSlots.size(); index++) {
                    Date slot = round.proposedSlots.get(index);
                    if (slot != null) {
                        slotsText.append("\n• ").append(slotFormatter.format(slot));
                    }
                }
            }
            itemBinding.tvRoundSlots.setText(slotsText.toString());

            if (!TextUtils.isEmpty(round.rescheduleNote)) {
                itemBinding.tvRescheduleNote.setVisibility(View.VISIBLE);
                itemBinding.tvRescheduleNote.setText(
                        "Student Reschedule Request: " + round.rescheduleNote.trim());
            } else {
                itemBinding.tvRescheduleNote.setVisibility(View.GONE);
            }

            String feedbackText = !TextUtils.isEmpty(round.privateEmployerFeedback)
                    ? round.privateEmployerFeedback.trim()
                    : "None recorded yet.";
            itemBinding.tvPrivateFeedback.setText(
                    "Private Employer Feedback (never shown to student):\n" + feedbackText);

            itemBinding.btnEditPrivateFeedback.setOnClickListener(
                    v -> showEditPrivateFeedbackDialog(round));

            if (round.selectedSlot != null && application != null) {
                itemBinding.btnExportIcs.setVisibility(View.VISIBLE);
                itemBinding.btnExportIcs.setOnClickListener(
                        v -> IcsCalendarExporter.exportAndShare(this, application, round));
            } else {
                itemBinding.btnExportIcs.setVisibility(View.GONE);
            }

            if (Interview.STATUS_CONFIRMED.equals(round.status) && application != null) {
                itemBinding.btnMarkRoundComplete.setVisibility(View.VISIBLE);
                itemBinding.btnMarkRoundComplete.setOnClickListener(
                        v -> showCompleteRoundDialog(round));
            } else {
                itemBinding.btnMarkRoundComplete.setVisibility(View.GONE);
            }

            binding.containerRounds.addView(itemBinding.getRoot());
        }
    }

    private void configureProposalForm() {
        if (application == null) return;
        boolean canSchedule = ApplicationStatusRules.canTransition(
                application.status,
                AppConstants.STATUS_INTERVIEW_SCHEDULED,
                AppConstants.ROLE_EMPLOYER)
                || AppConstants.STATUS_INTERVIEW_SCHEDULED.equals(application.status);
        binding.cardProposalForm.setVisibility(canSchedule ? View.VISIBLE : View.GONE);
        if (!canSchedule) return;

        rescheduleTargetRound = null;
        for (int index = existingRounds.size() - 1; index >= 0; index--) {
            Interview round = existingRounds.get(index);
            if (Interview.STATUS_RESCHEDULE_REQUESTED.equals(round.status)) {
                rescheduleTargetRound = round;
                break;
            }
        }

        if (rescheduleTargetRound != null) {
            binding.rgScheduleTarget.setVisibility(View.VISIBLE);
            binding.rbUpdateReschedule.setText(
                    "Propose new slots for Round " + rescheduleTargetRound.roundNumber + " (reschedule)");
            binding.rbCreateNewRound.setText(
                    "Schedule Round " + (existingRounds.size() + 1) + " (new round)");
            binding.rbUpdateReschedule.setChecked(true);
            binding.tvFormTitle.setText(
                    "Propose New Slots for Round " + rescheduleTargetRound.roundNumber);
            prefillFormFromRound(rescheduleTargetRound);
        } else {
            binding.rgScheduleTarget.setVisibility(View.GONE);
            binding.tvFormTitle.setText(
                    "Schedule Interview Round " + (existingRounds.size() + 1));
        }
    }

    private void prefillFormFromRound(@NonNull Interview round) {
        if (Interview.MODE_ONLINE.equals(round.mode)) {
            binding.rbModeOnline.setChecked(true);
        } else if (Interview.MODE_PHONE.equals(round.mode)) {
            binding.rbModePhone.setChecked(true);
        } else {
            binding.rbModeFaceToFace.setChecked(true);
        }
        binding.etLocationOrLink.setText(round.locationOrLink != null ? round.locationOrLink : "");
        binding.etContactPerson.setText(round.contactPerson != null ? round.contactPerson : "");
        binding.etWhatToBring.setText(round.whatToBring != null ? round.whatToBring : "");
        binding.etPrivateFeedback.setText(
                round.privateEmployerFeedback != null ? round.privateEmployerFeedback : "");

        int duration = round.getEffectiveDurationMinutes();
        if (duration == 30) {
            binding.chip30m.setChecked(true);
        } else if (duration == 45) {
            binding.chip45m.setChecked(true);
        } else if (duration == 90) {
            binding.chip90m.setChecked(true);
        } else {
            binding.chip60m.setChecked(true);
        }
    }

    private void openDatePickerForSlot() {
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointForward.now())
                .build();
        MaterialDatePicker<Long> datePicker = MaterialDatePicker.Builder.datePicker()
                .setTitleText("Select Interview Date")
                .setCalendarConstraints(constraints)
                .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
                .build();

        datePicker.addOnPositiveButtonClickListener(selectionUtcMillis -> {
            Calendar utcCalendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            utcCalendar.setTimeInMillis(selectionUtcMillis);
            int year = utcCalendar.get(Calendar.YEAR);
            int month = utcCalendar.get(Calendar.MONTH);
            int dayOfMonth = utcCalendar.get(Calendar.DAY_OF_MONTH);

            MaterialTimePicker timePicker = new MaterialTimePicker.Builder()
                    .setTimeFormat(TimeFormat.CLOCK_12H)
                    .setHour(10)
                    .setMinute(0)
                    .setTitleText("Select Interview Time")
                    .build();

            timePicker.addOnPositiveButtonClickListener(v -> {
                Calendar localSlotCalendar = Calendar.getInstance();
                localSlotCalendar.set(year, month, dayOfMonth,
                        timePicker.getHour(), timePicker.getMinute(), 0);
                localSlotCalendar.set(Calendar.MILLISECOND, 0);
                Date chosenSlot = localSlotCalendar.getTime();
                if (!chosenSlot.after(new Date())) {
                    SnackbarHelper.show(binding.getRoot(),
                            "Please pick a future date and time for the interview.");
                    return;
                }
                for (Date existingSlot : draftProposedSlots) {
                    if (existingSlot.getTime() == chosenSlot.getTime()) {
                        SnackbarHelper.show(binding.getRoot(), "That time slot is already added.");
                        return;
                    }
                }
                draftProposedSlots.add(chosenSlot);
                Collections.sort(draftProposedSlots);
                renderProposedSlotChips();
            });
            timePicker.show(getSupportFragmentManager(), "interview_time_picker");
        });
        datePicker.show(getSupportFragmentManager(), "interview_date_picker");
    }

    private void renderProposedSlotChips() {
        binding.cgProposedSlots.removeAllViews();
        binding.tvNoSlotsHint.setVisibility(draftProposedSlots.isEmpty() ? View.VISIBLE : View.GONE);
        for (int index = 0; index < draftProposedSlots.size(); index++) {
            Date slot = draftProposedSlots.get(index);
            Chip chip = new Chip(this);
            chip.setText(slotFormatter.format(slot));
            chip.setCloseIconVisible(true);
            final int slotIndex = index;
            chip.setOnCloseIconClickListener(v -> {
                draftProposedSlots.remove(slotIndex);
                renderProposedSlotChips();
            });
            binding.cgProposedSlots.addView(chip);
        }
    }

    private void submitInterviewProposal() {
        if (application == null) return;

        String locationOrLink = binding.etLocationOrLink.getText() != null
                ? binding.etLocationOrLink.getText().toString().trim() : "";
        String contactPerson = binding.etContactPerson.getText() != null
                ? binding.etContactPerson.getText().toString().trim() : "";
        String whatToBring = binding.etWhatToBring.getText() != null
                ? binding.etWhatToBring.getText().toString().trim() : "";
        String privateFeedback = binding.etPrivateFeedback.getText() != null
                ? binding.etPrivateFeedback.getText().toString().trim() : "";

        if (TextUtils.isEmpty(locationOrLink)) {
            binding.tilLocationOrLink.setError("Please enter a location, link, or phone number.");
            return;
        }
        binding.tilLocationOrLink.setError(null);

        if (TextUtils.isEmpty(contactPerson)) {
            binding.tilContactPerson.setError("Please enter a contact person.");
            return;
        }
        binding.tilContactPerson.setError(null);

        if (draftProposedSlots.isEmpty()) {
            SnackbarHelper.show(binding.getRoot(), "Add at least one proposed time slot.");
            return;
        }

        Interview interviewDraft = new Interview();
        interviewDraft.mode = resolveSelectedMode();
        interviewDraft.locationOrLink = locationOrLink;
        interviewDraft.contactPerson = contactPerson;
        interviewDraft.whatToBring = whatToBring;
        interviewDraft.durationMinutes = resolveSelectedDurationMinutes();
        interviewDraft.proposedSlots = new ArrayList<>(draftProposedSlots);
        interviewDraft.privateEmployerFeedback = !TextUtils.isEmpty(privateFeedback)
                ? privateFeedback : null;

        boolean updatingReschedule = rescheduleTargetRound != null
                && binding.rgScheduleTarget.getVisibility() == View.VISIBLE
                && binding.rbUpdateReschedule.isChecked();

        setFormEnabled(false);
        binding.progressBar.setVisibility(View.VISIBLE);

        InterviewService.ActionCallback callback = new InterviewService.ActionCallback() {
            @Override
            public void onSuccess() {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                setFormEnabled(true);
                draftProposedSlots.clear();
                renderProposedSlotChips();
                SnackbarHelper.show(binding.getRoot(), "Interview proposal sent to student.");
                loadApplicationAndRounds();
            }

            @Override
            public void onError(@NonNull Exception exception) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                setFormEnabled(true);
                SnackbarHelper.showLong(binding.getRoot(),
                        exception.getMessage() != null
                                ? exception.getMessage()
                                : getString(R.string.error_generic));
            }
        };

        if (updatingReschedule) {
            InterviewService.updateRescheduledRound(
                    application, rescheduleTargetRound, interviewDraft, callback);
        } else {
            interviewDraft.roundNumber = existingRounds.size() + 1;
            InterviewService.proposeNewRound(application, interviewDraft, callback);
        }
    }

    private void showEditPrivateFeedbackDialog(@NonNull Interview round) {
        EditText feedbackInput = new EditText(this);
        feedbackInput.setHint("Private notes for your hiring team");
        feedbackInput.setText(round.privateEmployerFeedback != null ? round.privateEmployerFeedback : "");
        int paddingPx = (int) (16 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(feedbackInput);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Private Feedback — Round " + round.roundNumber)
                .setMessage("This feedback is private to you and is never shown to the student.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Save", (dialog, which) -> {
                    String feedback = feedbackInput.getText() != null
                            ? feedbackInput.getText().toString().trim() : "";
                    InterviewService.savePrivateFeedback(
                            applicationId,
                            round.interviewId,
                            feedback,
                            new InterviewService.ActionCallback() {
                                @Override
                                public void onSuccess() {
                                    if (isFinishing() || isDestroyed()) return;
                                    SnackbarHelper.show(binding.getRoot(), "Private feedback saved.");
                                    loadApplicationAndRounds();
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    if (isFinishing() || isDestroyed()) return;
                                    SnackbarHelper.showLong(binding.getRoot(),
                                            "Failed to save feedback: " + exception.getMessage());
                                }
                            });
                })
                .show();
    }

    private void showCompleteRoundDialog(@NonNull Interview round) {
        if (application == null) return;
        EditText feedbackInput = new EditText(this);
        feedbackInput.setHint("Optional private feedback for this round");
        feedbackInput.setText(round.privateEmployerFeedback != null ? round.privateEmployerFeedback : "");
        int paddingPx = (int) (16 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(feedbackInput);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Complete Round " + round.roundNumber)
                .setMessage("Mark Round " + round.roundNumber
                        + " completed? The application stays in Interview so you can schedule Round "
                        + (existingRounds.size() + 1)
                        + ", or use \"Mark interview done\" on the applicant screen when all rounds are finished.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Complete Round", (dialog, which) -> {
                    String feedback = feedbackInput.getText() != null
                            ? feedbackInput.getText().toString().trim() : "";
                    InterviewService.markSingleRoundCompleted(
                            application,
                            round,
                            feedback,
                            new InterviewService.ActionCallback() {
                                @Override
                                public void onSuccess() {
                                    if (isFinishing() || isDestroyed()) return;
                                    SnackbarHelper.show(binding.getRoot(),
                                            "Round " + round.roundNumber + " marked completed.");
                                    loadApplicationAndRounds();
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    if (isFinishing() || isDestroyed()) return;
                                    SnackbarHelper.showLong(binding.getRoot(),
                                            "Failed to update round: " + exception.getMessage());
                                }
                            });
                })
                .show();
    }

    @NonNull
    private String resolveSelectedMode() {
        int checkedId = binding.rgInterviewMode.getCheckedRadioButtonId();
        if (checkedId == R.id.rbModeOnline) {
            return Interview.MODE_ONLINE;
        }
        if (checkedId == R.id.rbModePhone) {
            return Interview.MODE_PHONE;
        }
        return Interview.MODE_FACE_TO_FACE;
    }

    private int resolveSelectedDurationMinutes() {
        int checkedId = binding.cgDuration.getCheckedChipId();
        if (checkedId == R.id.chip30m) return 30;
        if (checkedId == R.id.chip45m) return 45;
        if (checkedId == R.id.chip90m) return 90;
        return 60;
    }

    private void setFormEnabled(boolean enabled) {
        binding.btnAddTimeSlot.setEnabled(enabled);
        binding.btnSubmitProposal.setEnabled(enabled);
    }
}
