package com.example.studentcareerhub.ui.offer;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityOfferDetailBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.service.offer.OfferHiringPolicy;
import com.example.studentcareerhub.service.offer.OfferHiringService;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.StudentScheduleLoader;
import com.example.studentcareerhub.ui.employer.actions.ConfirmHireActionHandler;
import com.example.studentcareerhub.ui.employer.actions.RescindOfferActionHandler;
import com.example.studentcareerhub.ui.student.StudentMainActivity;
import com.example.studentcareerhub.ui.support.ProblemThreadActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Displays a written job offer for review (Accept / Decline / Request changes for students;
 * Revise / Rescind / Confirm hire for employers) or the read-only Offer Confirmation Record
 * once a hire is confirmed.
 * Fixed Stage 0 public signature: {@link #start(Context, String)}.
 */
public class OfferDetailActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    private ActivityOfferDetailBinding binding;
    private String applicationId;
    @Nullable private Application currentApplication;
    @Nullable private Job currentJob;

    public static void start(@NonNull Context context, @NonNull String applicationId) {
        Intent intent = new Intent(context, OfferDetailActivity.class);
        intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOfferDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (!AuthHelper.isLoggedIn()) {
            finish();
            return;
        }

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Written Job Offer");

        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        if (TextUtils.isEmpty(applicationId)) {
            finish();
            return;
        }

        binding.swipeRefresh.setOnRefreshListener(this::loadOffer);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!TextUtils.isEmpty(applicationId)) {
            loadOffer();
        }
    }

    public void loadOffer() {
        if (TextUtils.isEmpty(applicationId)) return;
        if (!binding.swipeRefresh.isRefreshing()) {
            binding.progressBar.setVisibility(View.VISIBLE);
        }

        FirestoreHelper.getInstance().applicationDoc(applicationId).get()
                .addOnSuccessListener(appDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    Application application = FirestoreHelper.safeToObject(appDoc, Application.class);
                    if (application == null) {
                        binding.progressBar.setVisibility(View.GONE);
                        binding.swipeRefresh.setRefreshing(false);
                        SnackbarHelper.show(binding.getRoot(), "Offer record not found.");
                        return;
                    }
                    application.applicationId = appDoc.getId();
                    currentApplication = application;

                    if (TextUtils.isEmpty(application.jobId)) {
                        syncAndBind(application, null);
                        return;
                    }

                    FirestoreHelper.getInstance().jobDoc(application.jobId).get()
                            .addOnSuccessListener(jobDoc -> {
                                if (isFinishing() || isDestroyed()) return;
                                Job job = FirestoreHelper.safeToObject(jobDoc, Job.class);
                                if (job != null) job.jobId = jobDoc.getId();
                                currentJob = job;
                                syncAndBind(application, job);
                            })
                            .addOnFailureListener(e -> {
                                if (isFinishing() || isDestroyed()) return;
                                syncAndBind(application, null);
                            });
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void syncAndBind(@NonNull Application application, @Nullable Job job) {
        OfferHiringService.syncAutomaticEmploymentTransitions(
                application,
                job,
                new OfferHiringService.AutoTransitionCallback() {
                    @Override
                    public void onChanged(@NonNull String newStatus) {
                        if (isFinishing() || isDestroyed()) return;
                        loadOffer();
                    }

                    @Override
                    public void onNoChange() {
                        if (isFinishing() || isDestroyed()) return;
                        binding.progressBar.setVisibility(View.GONE);
                        binding.swipeRefresh.setRefreshing(false);
                        bindOfferScreen(application, job);
                    }
                });
    }

    @NonNull
    public static String resolveViewerMode(
            @Nullable String currentUid,
            @Nullable Application application) {
        if (currentUid == null || currentUid.trim().isEmpty() || application == null) {
            return "READ_ONLY";
        }
        if (currentUid.equals(application.studentId)) {
            return AppConstants.ROLE_STUDENT;
        }
        if (currentUid.equals(application.employerId)) {
            return AppConstants.ROLE_EMPLOYER;
        }
        return "READ_ONLY";
    }

    private void bindOfferScreen(@NonNull Application application, @Nullable Job job) {
        String currentUid = AuthHelper.getCurrentUid();
        String viewerMode = resolveViewerMode(currentUid, application);
        boolean isStudentViewer = AppConstants.ROLE_STUDENT.equals(viewerMode);
        boolean isEmployerViewer = AppConstants.ROLE_EMPLOYER.equals(viewerMode);
        Date now = new Date();

        boolean hasConfirmedRecord = OfferHiringPolicy.hasOfferConfirmationRecord(application);
        Application.Offer displayTerms = hasConfirmedRecord
                ? application.confirmedOfferRecord
                : application.offer;

        if (hasConfirmedRecord) {
            binding.toolbar.setTitle("Offer Confirmation Record");
            binding.chipOfferMode.setText("Confirmed Record (Read-Only)");
            binding.chipOfferMode.setChipBackgroundColor(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.secondary_dark)));
        } else {
            binding.toolbar.setTitle("Written Job Offer");
            String status = application.status != null ? application.status : AppConstants.STATUS_OFFERED;
            binding.chipOfferMode.setText(AppConstants.getStudentStatusLabel(status));
            binding.chipOfferMode.setChipBackgroundColor(
                    ColorStateList.valueOf(resolveStatusColor(status)));
        }

        binding.tvOfferJobTitle.setText(!TextUtils.isEmpty(application.jobTitle)
                ? application.jobTitle
                : (displayTerms != null && !TextUtils.isEmpty(displayTerms.position) ? displayTerms.position : "Job Offer"));
        binding.tvOfferEmployerName.setText(!TextUtils.isEmpty(application.employerName)
                ? application.employerName
                : "");

        binding.tvOfferTimestamps.setText(buildTimestampSummary(application, displayTerms, hasConfirmedRecord));

        String closeReason = !TextUtils.isEmpty(application.closeReason)
                ? application.closeReason
                : application.withdrawReason;
        if (!TextUtils.isEmpty(closeReason) && !hasConfirmedRecord) {
            binding.tvOfferCloseReason.setVisibility(View.VISIBLE);
            binding.tvOfferCloseReason.setText("Reason: " + closeReason);
        } else {
            binding.tvOfferCloseReason.setVisibility(View.GONE);
        }

        boolean isUnexpiredOffered = AppConstants.STATUS_OFFERED.equals(application.status)
                && !application.isOfferExpired(now);

        if (isUnexpiredOffered && displayTerms != null && !TextUtils.isEmpty(displayTerms.changeRequestNote)) {
            binding.cardChangeRequest.setVisibility(View.VISIBLE);
            binding.tvChangeRequestNote.setText(displayTerms.changeRequestNote.trim());
        } else {
            binding.cardChangeRequest.setVisibility(View.GONE);
        }

        bindTermsCard(application, job, displayTerms);

        binding.cardStudentGateBanner.setVisibility(View.GONE);
        binding.layoutStudentOfferActions.setVisibility(View.GONE);
        binding.layoutEmployerOfferActions.setVisibility(View.GONE);
        binding.tvReadOnlyRecordNote.setVisibility(hasConfirmedRecord ? View.VISIBLE : View.GONE);

        if (isStudentViewer && isUnexpiredOffered) {
            binding.layoutStudentOfferActions.setVisibility(View.VISIBLE);
            binding.btnAcceptOffer.setOnClickListener(v -> startAcceptFlow(application, job));
            binding.btnRequestChanges.setOnClickListener(v -> showRequestChangesDialog(application));
            binding.btnDeclineOffer.setOnClickListener(v -> showDeclineOfferDialog(application));
            loadStudentGatePreview(application, job);
        } else if (isEmployerViewer && isUnexpiredOffered) {
            binding.layoutEmployerOfferActions.setVisibility(View.VISIBLE);
            binding.btnEmployerPrimary.setText("Revise & Resend Offer");
            binding.btnEmployerPrimary.setOnClickListener(v ->
                    OfferComposerDialog.show(this, application, this::loadOffer));
            binding.btnEmployerRescind.setVisibility(View.VISIBLE);
            binding.btnEmployerRescind.setOnClickListener(v ->
                    new RescindOfferActionHandler().perform(this, application));
        } else if (isEmployerViewer && AppConstants.STATUS_OFFER_ACCEPTED.equals(application.status)) {
            binding.layoutEmployerOfferActions.setVisibility(View.VISIBLE);
            binding.btnEmployerPrimary.setText("Confirm Hire");
            binding.btnEmployerPrimary.setOnClickListener(v ->
                    new ConfirmHireActionHandler().perform(this, application));
            binding.btnEmployerRescind.setVisibility(View.VISIBLE);
            binding.btnEmployerRescind.setOnClickListener(v ->
                    new RescindOfferActionHandler().perform(this, application));
        }
    }

    private void bindTermsCard(
            @NonNull Application application,
            @Nullable Job job,
            @Nullable Application.Offer offerTerms) {
        if (offerTerms == null) {
            binding.tvTermPosition.setText(!TextUtils.isEmpty(application.jobTitle) ? application.jobTitle : "Not specified");
            binding.tvTermPay.setText("Not specified");
            binding.tvTermSchedule.setText(OfferHiringPolicy.formatScheduleSummary(
                    application.workDays, application.startTime, application.endTime, application.hoursPerWeek));
            binding.tvTermDates.setText(formatDatesLine(application.startDate, OfferHiringPolicy.effectiveEndDate(application, job)));
            binding.tvTermAddress.setText(job != null && !TextUtils.isEmpty(job.location) ? job.location : "Not specified");
            binding.tvTermResponsibilities.setText(job != null && !TextUtils.isEmpty(job.responsibilities)
                    ? job.responsibilities : "Not specified");
            return;
        }

        binding.tvTermPosition.setText(!TextUtils.isEmpty(offerTerms.position) ? offerTerms.position : "Not specified");
        binding.tvTermPay.setText(OfferHiringPolicy.formatPay(offerTerms.payType, offerTerms.payRate));
        binding.tvTermSchedule.setText(OfferHiringPolicy.formatScheduleSummary(
                offerTerms.workDays, offerTerms.startTime, offerTerms.endTime, offerTerms.hoursPerWeek));
        Date start = offerTerms.startDate != null ? offerTerms.startDate : application.startDate;
        binding.tvTermDates.setText(formatDatesLine(start, OfferHiringPolicy.effectiveEndDate(application, job)));
        binding.tvTermAddress.setText(!TextUtils.isEmpty(offerTerms.workplaceAddress)
                ? offerTerms.workplaceAddress : "Not specified");
        binding.tvTermResponsibilities.setText(!TextUtils.isEmpty(offerTerms.responsibilities)
                ? offerTerms.responsibilities : "Not specified");
    }

    private void loadStudentGatePreview(@NonNull Application application, @Nullable Job job) {
        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) return;

        StudentScheduleLoader.loadForStudent(studentUid, (student, studentApplications) -> {
            if (isFinishing() || isDestroyed()) return;
            Date now = new Date();
            expireOtherExpiredOffers(studentApplications, now);

            ScheduleConflictChecker.Result conflictResult = ScheduleConflictChecker.checkOfferAcceptance(
                    student, application, studentApplications, now);
            MinorSafeguardChecker.SafeguardResult safeguardResult = MinorSafeguardChecker.checkOfferTerms(
                    student, job, application.offer, now);
            OfferHiringPolicy.AcceptanceGateOutcome gate =
                    OfferHiringPolicy.evaluateAcceptanceGate(conflictResult, safeguardResult);

            if (gate.blocked) {
                binding.cardStudentGateBanner.setVisibility(View.VISIBLE);
                binding.cardStudentGateBanner.setCardBackgroundColor(
                        ContextCompat.getColor(this, R.color.warning_banner_bg));
                binding.cardStudentGateBanner.setStrokeColor(
                        ContextCompat.getColor(this, R.color.error));
                binding.tvStudentGateTitle.setTextColor(ContextCompat.getColor(this, R.color.error));
                binding.tvStudentGateBody.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                binding.tvStudentGateTitle.setText("Acceptance Blocked Until Resolved");
                binding.tvStudentGateBody.setText(formatBullets(gate.blockingReasons));
            } else if (!gate.softNotices.isEmpty()) {
                binding.cardStudentGateBanner.setVisibility(View.VISIBLE);
                binding.cardStudentGateBanner.setCardBackgroundColor(
                        ContextCompat.getColor(this, R.color.primary_light));
                binding.cardStudentGateBanner.setStrokeColor(
                        ContextCompat.getColor(this, R.color.primary));
                binding.tvStudentGateTitle.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
                binding.tvStudentGateBody.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                binding.tvStudentGateTitle.setText("Schedule & Eligibility Notices");
                binding.tvStudentGateBody.setText(formatBullets(gate.softNotices));
            } else {
                binding.cardStudentGateBanner.setVisibility(View.GONE);
            }
        });
    }

    private void startAcceptFlow(@NonNull Application application, @Nullable Job job) {
        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) {
            Toast.makeText(this, "Please sign in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        Date now = new Date();
        if (application.isOfferExpired(now)) {
            ApplicationService.getInstance().expireOfferIfPast(application);
            Toast.makeText(this, "This offer has expired.", Toast.LENGTH_SHORT).show();
            loadOffer();
            return;
        }

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnAcceptOffer.setEnabled(false);

        StudentScheduleLoader.loadForStudent(studentUid, new StudentScheduleLoader.LoadCallback() {
            @Override
            public void onLoaded(@Nullable Student student, @NonNull List<Application> studentApplications) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                binding.btnAcceptOffer.setEnabled(true);

                Date checkNow = new Date();
                if (application.isOfferExpired(checkNow)) {
                    ApplicationService.getInstance().expireOfferIfPast(application);
                    Toast.makeText(OfferDetailActivity.this, "This offer has expired.", Toast.LENGTH_SHORT).show();
                    loadOffer();
                    return;
                }

                expireOtherExpiredOffers(studentApplications, checkNow);

                ScheduleConflictChecker.Result conflictResult = ScheduleConflictChecker.checkOfferAcceptance(
                        student, application, studentApplications, checkNow);
                MinorSafeguardChecker.SafeguardResult safeguardResult = MinorSafeguardChecker.checkOfferTerms(
                        student, job, application.offer, checkNow);
                OfferHiringPolicy.AcceptanceGateOutcome gate =
                        OfferHiringPolicy.evaluateAcceptanceGate(conflictResult, safeguardResult);

                if (gate.blocked) {
                    showBlockedAcceptanceDialog(application, gate, studentApplications);
                } else {
                    showAcceptConfirmationDialog(application, studentUid, gate);
                }
            }

            @Override
            public void onError(@NonNull Exception exception) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                binding.btnAcceptOffer.setEnabled(true);
                SnackbarHelper.show(binding.getRoot(), "Could not verify your schedule. Please try again.");
            }
        });
    }

    private void showBlockedAcceptanceDialog(
            @NonNull Application application,
            @NonNull OfferHiringPolicy.AcceptanceGateOutcome gate,
            @NonNull List<Application> studentApplications) {
        int paddingPx = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout contentLayout = new LinearLayout(this);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);

        android.widget.TextView tvReasons = new android.widget.TextView(this);
        tvReasons.setText(formatBullets(gate.blockingReasons));
        tvReasons.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvReasons.setTextSize(14f);
        contentLayout.addView(tvReasons);

        AlertDialog blockedDialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Cannot Accept Offer Yet")
                .setView(contentLayout)
                .setNegativeButton("Close", null)
                .create();

        if (gate.showEditSchedule) {
            MaterialButton btnEditSchedule = new MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnEditSchedule.setText("Edit my schedule");
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = paddingPx;
            btnEditSchedule.setLayoutParams(params);
            btnEditSchedule.setOnClickListener(v -> {
                blockedDialog.dismiss();
                Intent intent = new Intent(this, StudentMainActivity.class);
                intent.putExtra(StudentMainActivity.EXTRA_OPEN_PROFILE, true);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
            });
            contentLayout.addView(btnEditSchedule);
        }

        if (gate.showDeclineOtherOffer) {
            MaterialButton btnDeclineOther = new MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDeclineOther.setText("Decline the other offer");
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = paddingPx / 2;
            btnDeclineOther.setLayoutParams(params);
            btnDeclineOther.setOnClickListener(v -> {
                blockedDialog.dismiss();
                showDeclineConflictingOfferFlow(gate.conflictingOpenOfferIds, studentApplications);
            });
            contentLayout.addView(btnDeclineOther);
        }

        if (gate.showDeclineThisOffer) {
            MaterialButton btnDeclineThis = new MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnDeclineThis.setText("Decline this offer");
            btnDeclineThis.setTextColor(ContextCompat.getColor(this, R.color.error));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = paddingPx / 2;
            btnDeclineThis.setLayoutParams(params);
            btnDeclineThis.setOnClickListener(v -> {
                blockedDialog.dismiss();
                showDeclineOfferDialog(application);
            });
            contentLayout.addView(btnDeclineThis);
        }

        if (gate.showReportProblem) {
            MaterialButton btnReportProblem = new MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnReportProblem.setText("Report a problem");
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = paddingPx / 2;
            btnReportProblem.setLayoutParams(params);
            btnReportProblem.setOnClickListener(v -> {
                blockedDialog.dismiss();
                ProblemThreadActivity.start(
                        OfferDetailActivity.this,
                        AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT,
                        application.applicationId);
            });
            contentLayout.addView(btnReportProblem);
        }

        blockedDialog.show();
    }

    private void showDeclineConflictingOfferFlow(
            @NonNull List<String> conflictingOfferIds,
            @NonNull List<Application> studentApplications) {
        Map<String, Application> byId = new HashMap<>();
        for (Application app : studentApplications) {
            if (app != null && app.applicationId != null) {
                byId.put(app.applicationId, app);
            }
        }
        List<Application> conflictingOffers = new ArrayList<>();
        for (String id : conflictingOfferIds) {
            Application match = byId.get(id);
            if (match != null) {
                conflictingOffers.add(match);
            }
        }
        if (conflictingOffers.isEmpty()) {
            SnackbarHelper.show(binding.getRoot(), "Could not locate the conflicting offer.");
            return;
        }
        if (conflictingOffers.size() == 1) {
            confirmDeclineSpecificOtherOffer(conflictingOffers.get(0));
            return;
        }

        String[] labels = new String[conflictingOffers.size()];
        for (int i = 0; i < conflictingOffers.size(); i++) {
            Application offerApp = conflictingOffers.get(i);
            String title = !TextUtils.isEmpty(offerApp.jobTitle) ? offerApp.jobTitle : "Job Offer";
            String employer = !TextUtils.isEmpty(offerApp.employerName) ? offerApp.employerName : "";
            labels[i] = employer.isEmpty() ? title : title + " — " + employer;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Choose Offer to Decline")
                .setItems(labels, (dialog, which) -> confirmDeclineSpecificOtherOffer(conflictingOffers.get(which)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmDeclineSpecificOtherOffer(@NonNull Application otherOffer) {
        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) return;
        String otherTitle = !TextUtils.isEmpty(otherOffer.jobTitle) ? otherOffer.jobTitle : "the other job";

        new MaterialAlertDialogBuilder(this)
                .setTitle("Decline Other Offer")
                .setMessage("Decline the overlapping offer for \"" + otherTitle + "\" so you can accept this offer?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Decline Other Offer", (d, w) -> {
                    binding.progressBar.setVisibility(View.VISIBLE);
                    OfferHiringService.declineOffer(
                            otherOffer,
                            studentUid,
                            "Declined due to schedule overlap with another offer",
                            new OfferHiringService.OfferActionCallback() {
                                @Override
                                public void onSuccess() {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.progressBar.setVisibility(View.GONE);
                                    Toast.makeText(OfferDetailActivity.this,
                                            "Declined \"" + otherTitle + "\". You can now accept this offer.",
                                            Toast.LENGTH_LONG).show();
                                    loadOffer();
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.progressBar.setVisibility(View.GONE);
                                    SnackbarHelper.show(binding.getRoot(),
                                            exception.getMessage() != null
                                                    ? exception.getMessage()
                                                    : getString(R.string.error_generic));
                                }
                            });
                })
                .show();
    }

    private void showAcceptConfirmationDialog(
            @NonNull Application application,
            @NonNull String studentUid,
            @NonNull OfferHiringPolicy.AcceptanceGateOutcome gate) {
        StringBuilder message = new StringBuilder(
                "Accepting this written offer signals that you commit to these terms. The employer will then confirm your hire to finalize your slot.");
        if (!gate.softNotices.isEmpty()) {
            message.append("\n\nNotices:\n").append(formatBullets(gate.softNotices));
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle("Accept Job Offer")
                .setMessage(message.toString())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Accept Offer", (d, w) -> {
                    binding.progressBar.setVisibility(View.VISIBLE);
                    OfferHiringService.acceptOffer(application, studentUid, new OfferHiringService.OfferActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            Toast.makeText(OfferDetailActivity.this,
                                    "Offer accepted! Waiting for employer confirmation.",
                                    Toast.LENGTH_LONG).show();
                            loadOffer();
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            SnackbarHelper.show(binding.getRoot(),
                                    exception.getMessage() != null
                                            ? exception.getMessage()
                                            : getString(R.string.error_generic));
                        }
                    });
                })
                .show();
    }

    private void showRequestChangesDialog(@NonNull Application application) {
        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) return;

        EditText noteInput = new EditText(this);
        noteInput.setHint("Describe the schedule, pay, or start date change you want");
        noteInput.setMinLines(3);
        int paddingPx = (int) (16 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(noteInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Request Offer Changes")
                .setMessage("Your note will be sent to the employer while the offer stays open.")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Send Request", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String note = noteInput.getText() != null ? noteInput.getText().toString().trim() : "";
            if (note.isEmpty()) {
                Toast.makeText(this, "Please enter your requested changes.", Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            binding.progressBar.setVisibility(View.VISIBLE);
            OfferHiringService.requestOfferChanges(application, studentUid, note,
                    new OfferHiringService.OfferActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            Toast.makeText(OfferDetailActivity.this,
                                    "Change request sent to employer.", Toast.LENGTH_SHORT).show();
                            loadOffer();
                        }

                        @Override
                        public void onError(@NonNull Exception exception) {
                            if (isFinishing() || isDestroyed()) return;
                            binding.progressBar.setVisibility(View.GONE);
                            SnackbarHelper.show(binding.getRoot(),
                                    exception.getMessage() != null
                                            ? exception.getMessage()
                                            : getString(R.string.error_generic));
                        }
                    });
        }));
        dialog.show();
    }

    private void showDeclineOfferDialog(@NonNull Application application) {
        String studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(studentUid)) return;

        EditText reasonInput = new EditText(this);
        reasonInput.setHint("Optional reason (e.g., Accepted another role)");
        int paddingPx = (int) (16 * getResources().getDisplayMetrics().density);
        FrameLayout container = new FrameLayout(this);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(reasonInput);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Decline Offer")
                .setMessage("Are you sure you want to decline this job offer?")
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Decline Offer", (d, w) -> {
                    String reason = reasonInput.getText() != null
                            ? reasonInput.getText().toString().trim() : "";
                    binding.progressBar.setVisibility(View.VISIBLE);
                    OfferHiringService.declineOffer(application, studentUid, reason,
                            new OfferHiringService.OfferActionCallback() {
                                @Override
                                public void onSuccess() {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.progressBar.setVisibility(View.GONE);
                                    Toast.makeText(OfferDetailActivity.this,
                                            "Offer declined.", Toast.LENGTH_SHORT).show();
                                    loadOffer();
                                }

                                @Override
                                public void onError(@NonNull Exception exception) {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.progressBar.setVisibility(View.GONE);
                                    SnackbarHelper.show(binding.getRoot(),
                                            exception.getMessage() != null
                                                    ? exception.getMessage()
                                                    : getString(R.string.error_generic));
                                }
                            });
                })
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(this, R.color.error)));
        dialog.show();
    }

    private static void expireOtherExpiredOffers(@NonNull List<Application> applications, @NonNull Date now) {
        for (Application app : applications) {
            if (app != null && AppConstants.STATUS_OFFERED.equals(app.status) && app.isOfferExpired(now)) {
                ApplicationService.getInstance().expireOfferIfPast(app);
            }
        }
    }

    @NonNull
    private static String buildTimestampSummary(
            @NonNull Application application,
            @Nullable Application.Offer offerTerms,
            boolean hasConfirmedRecord) {
        List<String> lines = new ArrayList<>();
        if (offerTerms != null && offerTerms.offeredAt != null) {
            lines.add("Offered: " + DateUtil.formatDate(offerTerms.offeredAt)
                    + " · " + DateUtil.getShortTime(offerTerms.offeredAt));
        }
        Date acceptedAt = offerTerms != null && offerTerms.studentAcceptedAt != null
                ? offerTerms.studentAcceptedAt
                : null;
        if (acceptedAt != null) {
            lines.add("Student accepted: " + DateUtil.formatDate(acceptedAt)
                    + " · " + DateUtil.getShortTime(acceptedAt));
        }
        Date confirmedAt = offerTerms != null && offerTerms.employerConfirmedAt != null
                ? offerTerms.employerConfirmedAt
                : application.hiredAt;
        if (hasConfirmedRecord && confirmedAt != null) {
            lines.add("Employer confirmed: " + DateUtil.formatDate(confirmedAt)
                    + " · " + DateUtil.getShortTime(confirmedAt));
        }
        if (!hasConfirmedRecord && offerTerms != null && offerTerms.expiresAt != null
                && AppConstants.STATUS_OFFERED.equals(application.status)) {
            lines.add("Expires: " + DateUtil.formatDate(offerTerms.expiresAt)
                    + " · " + DateUtil.getShortTime(offerTerms.expiresAt));
        }
        return TextUtils.join("\n", lines);
    }

    @NonNull
    private static String formatDatesLine(@Nullable Date startDate, @Nullable Date endDate) {
        String startText = startDate != null ? DateUtil.formatDate(startDate) : "TBD";
        if (endDate != null) {
            return "Starts " + startText + " · Ends " + DateUtil.formatDate(endDate);
        }
        return "Starts " + startText;
    }

    @NonNull
    private static String formatBullets(@NonNull List<String> items) {
        StringBuilder builder = new StringBuilder();
        for (String item : items) {
            if (item == null || item.trim().isEmpty()) continue;
            if (builder.length() > 0) builder.append("\n");
            builder.append("• ").append(item.trim());
        }
        return builder.toString();
    }

    private int resolveStatusColor(@Nullable String status) {
        if (status == null) {
            return ContextCompat.getColor(this, R.color.text_secondary);
        }
        switch (status) {
            case AppConstants.STATUS_OFFERED:
                return ContextCompat.getColor(this, R.color.primary);
            case AppConstants.STATUS_OFFER_ACCEPTED:
            case AppConstants.STATUS_HIRED:
            case AppConstants.STATUS_ACTIVE:
                return ContextCompat.getColor(this, R.color.secondary_dark);
            case AppConstants.STATUS_OFFER_DECLINED:
            case AppConstants.STATUS_OFFER_EXPIRED:
            case AppConstants.STATUS_OFFER_RESCINDED:
            case AppConstants.STATUS_HIRE_CANCELLED:
                return ContextCompat.getColor(this, R.color.error);
            default:
                return ContextCompat.getColor(this, R.color.text_secondary);
        }
    }
}
