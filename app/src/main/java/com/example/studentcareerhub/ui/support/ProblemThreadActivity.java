package com.example.studentcareerhub.ui.support;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityProblemThreadBinding;
import com.example.studentcareerhub.ui.admin.AdminAppealReviewActivity;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Problem submission and real-time support thread screen (Track P).
 * Supports application-linked reports (including schedule conflict from blocked offers),
 * general help problems, suspension appeals (including for suspended accounts), and admin
 * triage/reply/resolution.
 *
 * <p>Stage 0 fixed signature: {@link #start(Context, String, String)}.</p>
 */
public class ProblemThreadActivity extends AppCompatActivity {

    public static final String EXTRA_CATEGORY = "extra_category";
    public static final String EXTRA_APPLICATION_ID = "extra_application_id";
    public static final String EXTRA_PROBLEM_ID = "extra_problem_id";
    public static final String EXTRA_JOB_ID = "extra_job_id";
    public static final String EXTRA_JOB_TITLE = "extra_job_title";
    public static final String EXTRA_APPLICATION_STATUS = "extra_application_status";
    public static final String EXTRA_COUNTERPARTY_ID = "extra_counterparty_id";
    public static final String EXTRA_COUNTERPARTY_NAME = "extra_counterparty_name";

    private ActivityProblemThreadBinding binding;
    private FirestoreHelper firestoreHelper;
    private ProblemMessageAdapter messageAdapter;

    private String currentUserId;
    private String currentUserRole = AppConstants.ROLE_STUDENT;
    private String currentUserName = "";
    private String currentUserEmail = "";
    private String currentAccountState = AppConstants.ACCOUNT_STATE_ACTIVE;
    @Nullable private String currentSuspendedReason;
    @Nullable private String currentSuspendedReportId;

    @Nullable private String problemId;
    @Nullable private String prefilledCategory;
    @Nullable private String applicationId;
    @Nullable private String jobId;
    @Nullable private String jobTitle;
    @Nullable private String applicationStatusSnapshot;
    @Nullable private String counterpartyId;
    @Nullable private String counterpartyName;

    @Nullable private String pendingAttachmentRef;
    @Nullable private String pendingAttachmentName;
    private boolean isUploadingAttachment = false;
    private boolean forceNewAppealCompose = false;

    @Nullable private ProblemThreadItem activeProblem;
    @Nullable private ListenerRegistration problemListener;
    @Nullable private ListenerRegistration messagesListener;

    private final ActivityResultLauncher<String[]> attachmentPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::uploadSelectedEvidence);

    /**
     * Stage 0 fixed entry point for launching a new problem report or suspension appeal.
     */
    public static void start(
            @NonNull Context context,
            @Nullable String category,
            @Nullable String applicationId) {
        Intent intent = new Intent(context, ProblemThreadActivity.class);
        if (category != null) intent.putExtra(EXTRA_CATEGORY, category);
        if (applicationId != null) intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        context.startActivity(intent);
    }

    /**
     * Opens an existing support/problem thread by Firestore document ID.
     */
    public static void openExisting(@NonNull Context context, @NonNull String problemId) {
        Intent intent = new Intent(context, ProblemThreadActivity.class);
        intent.putExtra(EXTRA_PROBLEM_ID, problemId);
        context.startActivity(intent);
    }

    /**
     * Opens a new problem report prefilled with application, job, and counterparty context.
     */
    public static void startForApplication(
            @NonNull Context context,
            @Nullable String category,
            @NonNull Application application) {
        Intent intent = new Intent(context, ProblemThreadActivity.class);
        if (!TextUtils.isEmpty(category)) {
            intent.putExtra(EXTRA_CATEGORY, category);
        }
        if (!TextUtils.isEmpty(application.applicationId)) {
            intent.putExtra(EXTRA_APPLICATION_ID, application.applicationId);
        }
        if (!TextUtils.isEmpty(application.jobId)) {
            intent.putExtra(EXTRA_JOB_ID, application.jobId);
        }
        if (!TextUtils.isEmpty(application.jobTitle)) {
            intent.putExtra(EXTRA_JOB_TITLE, application.jobTitle);
        }
        if (!TextUtils.isEmpty(application.status)) {
            intent.putExtra(EXTRA_APPLICATION_STATUS, application.status);
        }
        String currentUid = AuthHelper.getCurrentUid();
        if (!TextUtils.isEmpty(currentUid) && currentUid.equals(application.employerId)) {
            if (!TextUtils.isEmpty(application.studentId)) {
                intent.putExtra(EXTRA_COUNTERPARTY_ID, application.studentId);
            }
        } else {
            if (!TextUtils.isEmpty(application.employerId)) {
                intent.putExtra(EXTRA_COUNTERPARTY_ID, application.employerId);
            }
            if (!TextUtils.isEmpty(application.employerName)) {
                intent.putExtra(EXTRA_COUNTERPARTY_NAME, application.employerName);
            }
        }
        context.startActivity(intent);
    }

    /**
     * Convenience entry point for a blocked offer acceptance needing a schedule conflict report.
     */
    public static void startForScheduleConflict(
            @NonNull Context context,
            @NonNull Application application) {
        startForApplication(context, AppConstants.PROBLEM_CAT_SCHEDULE_CONFLICT, application);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityProblemThreadBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Problem Support");

        currentUserId = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUserId)) {
            finish();
            return;
        }
        firestoreHelper = FirestoreHelper.getInstance();

        problemId = getIntent().getStringExtra(EXTRA_PROBLEM_ID);
        prefilledCategory = getIntent().getStringExtra(EXTRA_CATEGORY);
        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        jobTitle = getIntent().getStringExtra(EXTRA_JOB_TITLE);
        applicationStatusSnapshot = getIntent().getStringExtra(EXTRA_APPLICATION_STATUS);
        counterpartyId = getIntent().getStringExtra(EXTRA_COUNTERPARTY_ID);
        counterpartyName = getIntent().getStringExtra(EXTRA_COUNTERPARTY_NAME);

        messageAdapter = new ProblemMessageAdapter(currentUserId, message -> {
            if (!TextUtils.isEmpty(message.attachmentRef)) {
                DocumentViewerActivity.open(
                        this,
                        message.attachmentRef,
                        !TextUtils.isEmpty(message.attachmentName)
                                ? message.attachmentName
                                : "Supporting Evidence");
            }
        });
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        binding.rvMessages.setLayoutManager(layoutManager);
        binding.rvMessages.setAdapter(messageAdapter);

        wireClickListeners();
        loadCurrentUserProfileAndStart();
    }

    @Override
    protected void onDestroy() {
        detachThreadListeners();
        super.onDestroy();
    }

    private void detachThreadListeners() {
        if (problemListener != null) {
            problemListener.remove();
            problemListener = null;
        }
        if (messagesListener != null) {
            messagesListener.remove();
            messagesListener = null;
        }
    }

    private void wireClickListeners() {
        binding.btnComposeAttach.setOnClickListener(v -> launchEvidencePicker());
        binding.btnRemoveComposeAttachment.setOnClickListener(v -> clearPendingAttachment());
        binding.btnSubmitProblem.setOnClickListener(v -> submitNewProblem());

        binding.btnAttachReplyEvidence.setOnClickListener(v -> launchEvidencePicker());
        binding.btnRemoveReplyAttachment.setOnClickListener(v -> clearPendingAttachment());
        binding.btnSendReply.setOnClickListener(v -> sendReply());

        binding.btnAdminInReview.setOnClickListener(v -> markProblemInReview());
        binding.btnAdminResolve.setOnClickListener(v -> showResolveDialog());
        binding.btnAdminReopen.setOnClickListener(v -> reopenProblem());
        binding.btnOpenAppealReview.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(problemId)) {
                AdminAppealReviewActivity.start(this, problemId);
            }
        });

        binding.btnStartNewAppeal.setOnClickListener(v -> {
            forceNewAppealCompose = true;
            problemId = null;
            activeProblem = null;
            detachThreadListeners();
            clearPendingAttachment();
            enterComposeMode();
        });
    }

    private void loadCurrentUserProfileAndStart() {
        binding.progressBar.setVisibility(View.VISIBLE);
        firestoreHelper.userDoc(currentUserId).get()
                .addOnSuccessListener(userSnapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    User user = userSnapshot.toObject(User.class);
                    if (user != null) {
                        currentUserRole = !TextUtils.isEmpty(user.role)
                                ? user.role
                                : AppConstants.ROLE_STUDENT;
                        currentUserName = !TextUtils.isEmpty(user.name) ? user.name.trim() : "";
                        currentUserEmail = !TextUtils.isEmpty(user.email) ? user.email.trim() : "";
                        currentAccountState = !TextUtils.isEmpty(user.accountState)
                                ? user.accountState
                                : AppConstants.ACCOUNT_STATE_ACTIVE;
                        currentSuspendedReason = user.suspendedReason;
                        currentSuspendedReportId = user.suspendedReportId;
                    }

                    if (!TextUtils.isEmpty(problemId)) {
                        enterThreadMode(problemId);
                    } else if (!forceNewAppealCompose
                            && ProblemSupportHelper.isSuspensionAppeal(prefilledCategory)) {
                        checkExistingSuspensionAppealOrCompose();
                    } else {
                        enterComposeMode();
                    }
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to load profile: " + exception.getMessage());
                });
    }

    private void checkExistingSuspensionAppealOrCompose() {
        firestoreHelper.problemsCol()
                .whereEqualTo("reporterId", currentUserId)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (isFinishing() || isDestroyed()) return;
                    List<ProblemThreadItem> userProblems = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        userProblems.add(ProblemThreadItem.fromSnapshot(doc));
                    }
                    ProblemThreadItem existingAppeal =
                            ProblemSupportHelper.findPreferredExistingAppeal(userProblems);
                    if (existingAppeal != null && !TextUtils.isEmpty(existingAppeal.problemId)) {
                        problemId = existingAppeal.problemId;
                        enterThreadMode(existingAppeal.problemId);
                    } else {
                        enterComposeMode();
                    }
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    enterComposeMode();
                });
    }

    private void enterComposeMode() {
        binding.progressBar.setVisibility(View.GONE);
        binding.scrollCompose.setVisibility(View.VISIBLE);
        binding.layoutThreadContainer.setVisibility(View.GONE);
        binding.toolbar.setTitle(ProblemSupportHelper.isSuspensionAppeal(prefilledCategory)
                ? "Appeal Suspension"
                : "Report a Problem");

        List<String> categories = ProblemSupportHelper.getCategoriesForRole(
                currentUserRole, prefilledCategory);
        ArrayAdapter<String> categoryAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, categories);
        binding.actvCategory.setAdapter(categoryAdapter);

        String initialCategory = !TextUtils.isEmpty(prefilledCategory)
                ? prefilledCategory
                : (!categories.isEmpty() ? categories.get(0) : "Other");
        binding.actvCategory.setText(initialCategory, false);

        boolean lockAppealCategory = ProblemSupportHelper.isSuspensionAppeal(initialCategory)
                && AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(currentAccountState);
        binding.actvCategory.setEnabled(!lockAppealCategory);
        binding.tilCategory.setEnabled(!lockAppealCategory);

        updateAttachmentUi();
        renderComposeContext();

        if (!TextUtils.isEmpty(applicationId)) {
            loadApplicationContext(applicationId);
        }
    }

    private void renderComposeContext() {
        boolean isAppeal = ProblemSupportHelper.isSuspensionAppeal(prefilledCategory);
        boolean isScheduleConflict = ProblemSupportHelper.isScheduleConflict(prefilledCategory);
        boolean hasApplicationContext = !TextUtils.isEmpty(applicationId) || !TextUtils.isEmpty(jobId);

        if (!isAppeal && !isScheduleConflict && !hasApplicationContext) {
            binding.cardComposeContext.setVisibility(View.GONE);
            return;
        }

        binding.cardComposeContext.setVisibility(View.VISIBLE);
        if (isAppeal) {
            binding.tvContextTitle.setText("SUSPENSION APPEAL");
            StringBuilder appealDetails = new StringBuilder();
            appealDetails.append("Account Role: ").append(currentUserRole);
            if (!TextUtils.isEmpty(currentSuspendedReason)) {
                appealDetails.append("\nSuspension Reason: ").append(currentSuspendedReason);
            }
            if (!TextUtils.isEmpty(currentSuspendedReportId)) {
                appealDetails.append("\nLinked Report ID: ").append(currentSuspendedReportId);
            }
            binding.tvContextDetails.setText(appealDetails.toString());
            binding.tvContextCallout.setVisibility(View.VISIBLE);
            binding.tvContextCallout.setText(
                    "Explain why your suspension should be reviewed or attach supporting proof. "
                            + "An administrator will reply directly in this thread.");
        } else {
            binding.tvContextTitle.setText("APPLICATION CONTEXT ATTACHED");
            binding.tvContextDetails.setText(buildApplicationContextSummary());
            if (isScheduleConflict) {
                binding.tvContextCallout.setVisibility(View.VISIBLE);
                binding.tvContextCallout.setText(
                        "Schedule Conflict: Describe the overlapping schedule or offer block so an "
                                + "admin can review your active commitments and advise.");
            } else {
                binding.tvContextCallout.setVisibility(View.GONE);
            }
        }
    }

    @NonNull
    private String buildApplicationContextSummary() {
        List<String> lines = new ArrayList<>();
        if (!TextUtils.isEmpty(jobTitle)) {
            lines.add("Job: " + jobTitle);
        } else if (!TextUtils.isEmpty(jobId)) {
            lines.add("Job ID: " + jobId);
        }
        if (!TextUtils.isEmpty(counterpartyName)) {
            lines.add("Counterparty: " + counterpartyName);
        }
        if (!TextUtils.isEmpty(applicationStatusSnapshot)) {
            lines.add("Current Status: " + AppConstants.getStudentStatusLabel(applicationStatusSnapshot));
        }
        if (!TextUtils.isEmpty(applicationId)) {
            lines.add("Application ID: " + applicationId);
        }
        return TextUtils.join("\n", lines);
    }

    private void loadApplicationContext(@NonNull String targetApplicationId) {
        firestoreHelper.applicationDoc(targetApplicationId).get()
                .addOnSuccessListener(appSnapshot -> {
                    if (isFinishing() || isDestroyed() || !appSnapshot.exists()) return;
                    Application application = appSnapshot.toObject(Application.class);
                    if (application == null) return;
                    if (TextUtils.isEmpty(jobId)) jobId = application.jobId;
                    if (TextUtils.isEmpty(jobTitle)) jobTitle = application.jobTitle;
                    if (TextUtils.isEmpty(applicationStatusSnapshot)) {
                        applicationStatusSnapshot = application.status;
                    }

                    boolean currentIsEmployer = currentUserId.equals(application.employerId);
                    if (TextUtils.isEmpty(counterpartyId)) {
                        counterpartyId = currentIsEmployer ? application.studentId : application.employerId;
                    }
                    if (!currentIsEmployer && TextUtils.isEmpty(counterpartyName)) {
                        counterpartyName = application.employerName;
                    }
                    renderComposeContext();

                    if (TextUtils.isEmpty(jobTitle) && !TextUtils.isEmpty(jobId)) {
                        firestoreHelper.jobDoc(jobId).get()
                                .addOnSuccessListener(jobDoc -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    Job job = jobDoc.toObject(Job.class);
                                    if (job != null && !TextUtils.isEmpty(job.title)) {
                                        jobTitle = job.title;
                                        renderComposeContext();
                                    }
                                });
                    }
                    if (TextUtils.isEmpty(counterpartyName) && !TextUtils.isEmpty(counterpartyId)) {
                        firestoreHelper.userDoc(counterpartyId).get()
                                .addOnSuccessListener(userDoc -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    String name = userDoc.getString("name");
                                    if (!TextUtils.isEmpty(name)) {
                                        counterpartyName = name.trim();
                                        renderComposeContext();
                                    }
                                });
                    }
                });
    }

    private void launchEvidencePicker() {
        if (isUploadingAttachment) {
            SnackbarHelper.show(binding.getRoot(), "Please wait for the current upload to finish.");
            return;
        }
        attachmentPickerLauncher.launch(new String[]{"image/*", "application/pdf"});
    }

    private void uploadSelectedEvidence(@Nullable Uri selectedUri) {
        if (selectedUri == null) return;

        DocumentUploadHelper.Visibility visibility = AppConstants.ROLE_ADMIN.equals(currentUserRole)
                ? DocumentUploadHelper.Visibility.APPLICATION_SHARED
                : DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION;

        isUploadingAttachment = true;
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnSubmitProblem.setEnabled(false);
        binding.btnSendReply.setEnabled(false);

        DocumentUploadHelper.uploadFile(
                this,
                selectedUri,
                visibility,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        if (isFinishing() || isDestroyed()) return;
                        isUploadingAttachment = false;
                        binding.progressBar.setVisibility(View.GONE);
                        binding.btnSubmitProblem.setEnabled(true);
                        binding.btnSendReply.setEnabled(true);
                        pendingAttachmentRef = fileReference;
                        pendingAttachmentName = metadata != null && !TextUtils.isEmpty(metadata.fileName)
                                ? metadata.fileName
                                : "Supporting Evidence";
                        updateAttachmentUi();
                        SnackbarHelper.show(binding.getRoot(), "Evidence attached: " + pendingAttachmentName);
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        isUploadingAttachment = false;
                        binding.progressBar.setVisibility(View.GONE);
                        binding.btnSubmitProblem.setEnabled(true);
                        binding.btnSendReply.setEnabled(true);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Upload failed: " + exception.getMessage());
                    }
                });
    }

    private void clearPendingAttachment() {
        pendingAttachmentRef = null;
        pendingAttachmentName = null;
        updateAttachmentUi();
    }

    private void updateAttachmentUi() {
        boolean hasAttachment = !TextUtils.isEmpty(pendingAttachmentRef);
        String label = !TextUtils.isEmpty(pendingAttachmentName)
                ? pendingAttachmentName
                : "Attached Evidence";

        binding.layoutComposeAttachment.setVisibility(hasAttachment ? View.VISIBLE : View.GONE);
        binding.tvComposeAttachmentName.setText(label);

        binding.layoutReplyAttachment.setVisibility(hasAttachment ? View.VISIBLE : View.GONE);
        binding.tvReplyAttachmentName.setText(label);
    }

    private void submitNewProblem() {
        if (isUploadingAttachment) {
            SnackbarHelper.show(binding.getRoot(), "Please wait for the evidence upload to finish.");
            return;
        }
        String selectedCategory = binding.actvCategory.getText() != null
                ? binding.actvCategory.getText().toString().trim()
                : "";
        if (TextUtils.isEmpty(selectedCategory)) {
            binding.tilCategory.setError("Select a category.");
            return;
        }
        binding.tilCategory.setError(null);

        String descriptionText = binding.etDescription.getText() != null
                ? binding.etDescription.getText().toString().trim()
                : "";
        if (TextUtils.isEmpty(descriptionText) && TextUtils.isEmpty(pendingAttachmentRef)) {
            binding.tilDescription.setError("Describe the issue or attach supporting evidence.");
            return;
        }
        binding.tilDescription.setError(null);

        String messageText = !TextUtils.isEmpty(descriptionText)
                ? descriptionText
                : "[Attached evidence: " + pendingAttachmentName + "]";
        String previewText = ProblemSupportHelper.buildPreview(descriptionText, pendingAttachmentName);
        String uploadedRef = pendingAttachmentRef;
        String uploadedName = pendingAttachmentName;

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnSubmitProblem.setEnabled(false);

        DocumentReference problemRef = firestoreHelper.problemsCol().document();
        String newProblemId = problemRef.getId();
        Date now = new Date();

        Map<String, Object> problemFields = new HashMap<>();
        problemFields.put("problemId", newProblemId);
        problemFields.put("reporterId", currentUserId);
        problemFields.put("reporterRole", currentUserRole);
        if (!TextUtils.isEmpty(currentUserName)) {
            problemFields.put("reporterName", currentUserName);
        }
        if (!TextUtils.isEmpty(currentUserEmail)) {
            problemFields.put("reporterEmail", currentUserEmail);
        }
        if (!TextUtils.isEmpty(applicationId)) {
            problemFields.put("applicationId", applicationId);
        }
        if (!TextUtils.isEmpty(jobId)) {
            problemFields.put("jobId", jobId);
        }
        if (!TextUtils.isEmpty(jobTitle)) {
            problemFields.put("jobTitle", jobTitle);
        }
        if (!TextUtils.isEmpty(applicationStatusSnapshot)) {
            problemFields.put("applicationStatusSnapshot", applicationStatusSnapshot);
        }
        if (!TextUtils.isEmpty(counterpartyId)) {
            problemFields.put("counterpartyId", counterpartyId);
        }
        if (!TextUtils.isEmpty(counterpartyName)) {
            problemFields.put("counterpartyName", counterpartyName);
        }
        problemFields.put("category", selectedCategory);
        problemFields.put("status", AppConstants.TICKET_STATUS_OPEN);
        problemFields.put("latestMessagePreview", previewText);
        problemFields.put("createdAt", now);
        problemFields.put("updatedAt", now);

        // Two-step creation: /problems/{id} MUST exist before /problems/{id}/messages/{msgId}
        // is written so Firestore rules' get() check succeeds for students and employers.
        problemRef.set(problemFields)
                .addOnSuccessListener(unused -> {
                    WriteBatch followUpBatch = firestoreHelper.getDb().batch();

                    Map<String, Object> initialMessage = new HashMap<>();
                    initialMessage.put("senderId", currentUserId);
                    initialMessage.put("senderRole", currentUserRole);
                    initialMessage.put("senderName", !TextUtils.isEmpty(currentUserName)
                            ? currentUserName
                            : currentUserRole);
                    initialMessage.put("text", messageText);
                    if (!TextUtils.isEmpty(uploadedRef)) {
                        initialMessage.put("attachmentRef", uploadedRef);
                    }
                    if (!TextUtils.isEmpty(uploadedName)) {
                        initialMessage.put("attachmentName", uploadedName);
                    }
                    initialMessage.put("createdAt", now);
                    followUpBatch.set(
                            firestoreHelper.problemMessagesCol(newProblemId).document(),
                            initialMessage);

                    String auditAction = ProblemSupportHelper.resolveCreationAuditAction(selectedCategory);
                    String auditDetails = "Submitted " + selectedCategory
                            + (!TextUtils.isEmpty(applicationId) ? " for application " + applicationId : "");
                    AuditLogger.addToBatch(
                            followUpBatch,
                            currentUserId,
                            currentUserRole,
                            auditAction,
                            "PROBLEM",
                            newProblemId,
                            auditDetails);

                    followUpBatch.commit()
                            .addOnSuccessListener(batchUnused -> {
                                if (isFinishing() || isDestroyed()) return;
                                binding.progressBar.setVisibility(View.GONE);
                                binding.btnSubmitProblem.setEnabled(true);
                                clearPendingAttachment();
                                binding.etDescription.setText("");

                                String adminTitle = ProblemSupportHelper.isSuspensionAppeal(selectedCategory)
                                        ? "New Suspension Appeal"
                                        : "New Support Problem: " + selectedCategory;
                                String senderLabel = !TextUtils.isEmpty(currentUserName)
                                        ? currentUserName
                                        : currentUserRole;
                                ProblemSupportHelper.notifyAdminsOfProblemEvent(
                                        newProblemId,
                                        selectedCategory,
                                        adminTitle,
                                        senderLabel + " (" + currentUserRole + "): " + previewText,
                                        null);

                                problemId = newProblemId;
                                forceNewAppealCompose = false;
                                SnackbarHelper.show(binding.getRoot(), "Support thread created.");
                                enterThreadMode(newProblemId);
                            })
                            .addOnFailureListener(exception -> {
                                if (isFinishing() || isDestroyed()) return;
                                binding.progressBar.setVisibility(View.GONE);
                                binding.btnSubmitProblem.setEnabled(true);
                                SnackbarHelper.showLong(binding.getRoot(),
                                        "Thread created, but initial message failed: " + exception.getMessage());
                            });
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnSubmitProblem.setEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not submit problem: " + exception.getMessage());
                });
    }

    private void enterThreadMode(@NonNull String targetProblemId) {
        problemId = targetProblemId;
        binding.scrollCompose.setVisibility(View.GONE);
        binding.layoutThreadContainer.setVisibility(View.VISIBLE);
        binding.progressBar.setVisibility(View.VISIBLE);

        detachThreadListeners();

        problemListener = firestoreHelper.problemDoc(targetProblemId)
                .addSnapshotListener((snapshot, error) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (error != null) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Failed to load thread: " + error.getMessage());
                        return;
                    }
                    if (snapshot == null || !snapshot.exists()) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(), "Problem thread not found.");
                        return;
                    }
                    activeProblem = ProblemThreadItem.fromSnapshot(snapshot);
                    bindThreadHeader(activeProblem);
                });

        messagesListener = firestoreHelper.problemMessagesCol(targetProblemId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshots, error) -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    if (error != null || snapshots == null) {
                        return;
                    }
                    List<ProblemMessageItem> items = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        items.add(ProblemMessageItem.fromSnapshot(doc));
                    }
                    messageAdapter.setMessages(items);
                    binding.tvEmptyMessages.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                    if (!items.isEmpty()) {
                        binding.rvMessages.scrollToPosition(items.size() - 1);
                    }
                });
    }

    private void bindThreadHeader(@NonNull ProblemThreadItem problem) {
        String category = !TextUtils.isEmpty(problem.category) ? problem.category : "Support Thread";
        boolean isAppeal = ProblemSupportHelper.isSuspensionAppeal(category);
        String status = !TextUtils.isEmpty(problem.status)
                ? problem.status
                : AppConstants.TICKET_STATUS_OPEN;

        binding.toolbar.setTitle(isAppeal ? "Suspension Appeal" : category);
        binding.tvThreadCategory.setText(category);
        binding.tvThreadAppealBadge.setVisibility(isAppeal ? View.VISIBLE : View.GONE);
        binding.chipThreadStatus.setText(ProblemSupportHelper.getStatusDisplayLabel(status));
        bindThreadStatusColors(status);

        String reporterDisplay = !TextUtils.isEmpty(problem.reporterName)
                ? problem.reporterName
                : (!TextUtils.isEmpty(problem.reporterId) ? problem.reporterId : "Reporter");
        String roleDisplay = !TextUtils.isEmpty(problem.reporterRole) ? problem.reporterRole : "USER";
        String createdLabel = problem.createdAt != null
                ? " · Opened " + DateUtil.getRelativeTime(problem.createdAt)
                : "";
        binding.tvThreadMeta.setText("By " + reporterDisplay + " (" + roleDisplay + ")" + createdLabel);

        List<String> contextParts = new ArrayList<>();
        if (!TextUtils.isEmpty(problem.jobTitle)) {
            contextParts.add("Job: " + problem.jobTitle);
        } else if (!TextUtils.isEmpty(problem.jobId)) {
            contextParts.add("Job #" + problem.jobId);
        }
        if (!TextUtils.isEmpty(problem.counterpartyName)) {
            contextParts.add("With: " + problem.counterpartyName);
        }
        if (!TextUtils.isEmpty(problem.applicationStatusSnapshot)) {
            contextParts.add("Status: " + AppConstants.getStudentStatusLabel(problem.applicationStatusSnapshot));
        }
        if (!TextUtils.isEmpty(problem.applicationId)) {
            contextParts.add("App #" + problem.applicationId);
        }
        if (!contextParts.isEmpty()) {
            binding.tvThreadContext.setText(TextUtils.join(" · ", contextParts));
            binding.tvThreadContext.setVisibility(View.VISIBLE);
        } else {
            binding.tvThreadContext.setVisibility(View.GONE);
        }

        List<String> assignmentLines = new ArrayList<>();
        if (!TextUtils.isEmpty(problem.assignedAdminName)) {
            assignmentLines.add("Assigned Admin: " + problem.assignedAdminName);
        }
        if (!TextUtils.isEmpty(problem.resolutionNote)) {
            assignmentLines.add("Resolution Note: " + problem.resolutionNote);
        }
        if (!assignmentLines.isEmpty()) {
            binding.tvThreadAssignment.setText(TextUtils.join("\n", assignmentLines));
            binding.tvThreadAssignment.setVisibility(View.VISIBLE);
        } else {
            binding.tvThreadAssignment.setVisibility(View.GONE);
        }

        boolean isAdmin = AppConstants.ROLE_ADMIN.equals(currentUserRole);
        boolean isResolved = AppConstants.TICKET_STATUS_RESOLVED.equals(status);

        binding.layoutAdminControls.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        if (isAdmin) {
            binding.btnAdminInReview.setVisibility(
                    AppConstants.TICKET_STATUS_OPEN.equals(status) ? View.VISIBLE : View.GONE);
            binding.btnAdminResolve.setVisibility(!isResolved ? View.VISIBLE : View.GONE);
            binding.btnAdminReopen.setVisibility(isResolved ? View.VISIBLE : View.GONE);
            binding.btnOpenAppealReview.setVisibility(isAppeal ? View.VISIBLE : View.GONE);
        }

        if (isResolved) {
            binding.cardResolvedBanner.setVisibility(View.VISIBLE);
            String bannerText = !TextUtils.isEmpty(problem.resolutionNote)
                    ? "Thread resolved: " + problem.resolutionNote
                    : "This support thread has been marked as resolved.";
            binding.tvResolvedBannerText.setText(bannerText);
            boolean showNewAppealButton = isAppeal && !isAdmin
                    && AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(currentAccountState);
            binding.btnStartNewAppeal.setVisibility(showNewAppealButton ? View.VISIBLE : View.GONE);
            binding.layoutReplyBar.setVisibility(View.GONE);
        } else {
            binding.cardResolvedBanner.setVisibility(View.GONE);
            binding.layoutReplyBar.setVisibility(View.VISIBLE);
        }
    }

    private void bindThreadStatusColors(@NonNull String status) {
        int bgColorRes;
        int textColorRes;
        if (AppConstants.TICKET_STATUS_RESOLVED.equals(status)) {
            bgColorRes = R.color.secondary_dark;
            textColorRes = R.color.white;
        } else if (AppConstants.TICKET_STATUS_IN_REVIEW.equals(status)) {
            bgColorRes = R.color.primary_light;
            textColorRes = R.color.primary_dark;
        } else {
            bgColorRes = R.color.primary;
            textColorRes = R.color.white;
        }
        binding.chipThreadStatus.setChipBackgroundColor(
                ColorStateList.valueOf(ContextCompat.getColor(this, bgColorRes)));
        binding.chipThreadStatus.setTextColor(ContextCompat.getColor(this, textColorRes));
    }

    private void sendReply() {
        if (activeProblem == null || TextUtils.isEmpty(problemId)) return;
        if (isUploadingAttachment) {
            SnackbarHelper.show(binding.getRoot(), "Please wait for the attachment upload to finish.");
            return;
        }
        String replyText = binding.etReplyMessage.getText() != null
                ? binding.etReplyMessage.getText().toString().trim()
                : "";
        if (TextUtils.isEmpty(replyText) && TextUtils.isEmpty(pendingAttachmentRef)) {
            binding.tilReplyMessage.setError("Enter a message or attach evidence.");
            return;
        }
        binding.tilReplyMessage.setError(null);

        String finalMessageText = !TextUtils.isEmpty(replyText)
                ? replyText
                : "[Attached evidence: " + pendingAttachmentName + "]";
        String previewText = ProblemSupportHelper.buildPreview(replyText, pendingAttachmentName);
        String uploadedRef = pendingAttachmentRef;
        String uploadedName = pendingAttachmentName;
        boolean isAdmin = AppConstants.ROLE_ADMIN.equals(currentUserRole);
        Date now = new Date();

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnSendReply.setEnabled(false);

        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> messageFields = new HashMap<>();
        messageFields.put("senderId", currentUserId);
        messageFields.put("senderRole", currentUserRole);
        messageFields.put("senderName", !TextUtils.isEmpty(currentUserName)
                ? currentUserName
                : (isAdmin ? "Administrator" : currentUserRole));
        messageFields.put("text", finalMessageText);
        if (!TextUtils.isEmpty(uploadedRef)) {
            messageFields.put("attachmentRef", uploadedRef);
        }
        if (!TextUtils.isEmpty(uploadedName)) {
            messageFields.put("attachmentName", uploadedName);
        }
        messageFields.put("createdAt", now);
        batch.set(firestoreHelper.problemMessagesCol(problemId).document(), messageFields);

        Map<String, Object> problemUpdates = new HashMap<>();
        problemUpdates.put("updatedAt", now);
        problemUpdates.put("latestMessagePreview", previewText);
        if (isAdmin && AppConstants.TICKET_STATUS_OPEN.equals(activeProblem.status)) {
            problemUpdates.put("status", AppConstants.TICKET_STATUS_IN_REVIEW);
        }
        if (isAdmin && TextUtils.isEmpty(activeProblem.assignedAdminId)) {
            problemUpdates.put("assignedAdminId", currentUserId);
            problemUpdates.put("assignedAdminName", !TextUtils.isEmpty(currentUserName)
                    ? currentUserName
                    : "Administrator");
        }
        batch.update(firestoreHelper.problemDoc(problemId), problemUpdates);

        if (isAdmin && !TextUtils.isEmpty(activeProblem.reporterId)
                && !currentUserId.equals(activeProblem.reporterId)) {
            String title = ProblemSupportHelper.isSuspensionAppeal(activeProblem.category)
                    ? "Appeal Reply Received"
                    : "Support Reply: " + activeProblem.category;
            ProblemSupportHelper.addReporterNotificationToBatch(
                    batch,
                    activeProblem.reporterId,
                    problemId,
                    activeProblem.category,
                    title,
                    "Administrator replied: " + previewText);
            AuditLogger.addToBatch(
                    batch,
                    currentUserId,
                    AppConstants.ROLE_ADMIN,
                    ProblemSupportHelper.AUDIT_PROBLEM_REPLIED,
                    "PROBLEM",
                    problemId,
                    "Admin replied to " + activeProblem.category + " thread");
        }

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnSendReply.setEnabled(true);
                    binding.etReplyMessage.setText("");
                    clearPendingAttachment();

                    if (!isAdmin) {
                        String senderLabel = !TextUtils.isEmpty(currentUserName)
                                ? currentUserName
                                : currentUserRole;
                        ProblemSupportHelper.notifyAdminsOfProblemEvent(
                                problemId,
                                activeProblem.category,
                                "New Reply on Support Thread",
                                senderLabel + " replied on " + activeProblem.category + ": " + previewText,
                                activeProblem.assignedAdminId);
                    }
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnSendReply.setEnabled(true);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Failed to send reply: " + exception.getMessage());
                });
    }

    private void markProblemInReview() {
        if (activeProblem == null || TextUtils.isEmpty(problemId)) return;
        if (!AppConstants.ROLE_ADMIN.equals(currentUserRole)) return;

        Date now = new Date();
        String adminDisplayName = !TextUtils.isEmpty(currentUserName) ? currentUserName : "Administrator";
        binding.progressBar.setVisibility(View.VISIBLE);

        WriteBatch batch = firestoreHelper.getDb().batch();
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", AppConstants.TICKET_STATUS_IN_REVIEW);
        updates.put("assignedAdminId", currentUserId);
        updates.put("assignedAdminName", adminDisplayName);
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problemId), updates);

        ProblemSupportHelper.addReporterNotificationToBatch(
                batch,
                activeProblem.reporterId,
                problemId,
                activeProblem.category,
                "Support Thread In Review",
                adminDisplayName + " is now reviewing your " + activeProblem.category + " thread.");

        AuditLogger.addToBatch(
                batch,
                currentUserId,
                AppConstants.ROLE_ADMIN,
                ProblemSupportHelper.AUDIT_PROBLEM_IN_REVIEW,
                "PROBLEM",
                problemId,
                "Marked thread In Review and assigned to " + adminDisplayName);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), "Thread marked In review.");
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Update failed: " + exception.getMessage());
                });
    }

    private void showResolveDialog() {
        if (activeProblem == null || TextUtils.isEmpty(problemId)) return;

        TextInputLayout inputLayout = new TextInputLayout(
                this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setHint("Resolution note (required)");
        TextInputEditText etResolutionNote = new TextInputEditText(inputLayout.getContext());
        etResolutionNote.setMinLines(3);
        inputLayout.addView(etResolutionNote);

        FrameLayout container = new FrameLayout(this);
        int paddingPx = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Resolve Support Thread")
                .setMessage("Enter a resolution note explaining how this issue was resolved. It will be posted to the thread and sent to the reporter.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Mark Resolved", null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String resolutionNote = etResolutionNote.getText() != null
                    ? etResolutionNote.getText().toString().trim()
                    : "";
            if (!ProblemSupportHelper.validateResolutionNote(resolutionNote)) {
                inputLayout.setError("Enter at least 3 characters.");
                return;
            }
            dialog.dismiss();
            resolveProblemWithNote(resolutionNote);
        }));
        dialog.show();
    }

    private void resolveProblemWithNote(@NonNull String resolutionNote) {
        if (activeProblem == null || TextUtils.isEmpty(problemId)) return;
        if (!AppConstants.ROLE_ADMIN.equals(currentUserRole)) return;

        Date now = new Date();
        String adminDisplayName = !TextUtils.isEmpty(currentUserName) ? currentUserName : "Administrator";
        String closingText = "Resolved by admin: " + resolutionNote;
        binding.progressBar.setVisibility(View.VISIBLE);

        WriteBatch batch = firestoreHelper.getDb().batch();

        Map<String, Object> closingMessage = new HashMap<>();
        closingMessage.put("senderId", currentUserId);
        closingMessage.put("senderRole", AppConstants.ROLE_ADMIN);
        closingMessage.put("senderName", adminDisplayName);
        closingMessage.put("text", closingText);
        closingMessage.put("createdAt", now);
        batch.set(firestoreHelper.problemMessagesCol(problemId).document(), closingMessage);

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", AppConstants.TICKET_STATUS_RESOLVED);
        updates.put("resolutionNote", resolutionNote);
        updates.put("assignedAdminId", currentUserId);
        updates.put("assignedAdminName", adminDisplayName);
        updates.put("latestMessagePreview", ProblemSupportHelper.buildPreview(closingText, null));
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problemId), updates);

        ProblemSupportHelper.addReporterNotificationToBatch(
                batch,
                activeProblem.reporterId,
                problemId,
                activeProblem.category,
                "Support Thread Resolved",
                "Your " + activeProblem.category + " thread was resolved: " + resolutionNote);

        AuditLogger.addToBatch(
                batch,
                currentUserId,
                AppConstants.ROLE_ADMIN,
                ProblemSupportHelper.AUDIT_PROBLEM_RESOLVED,
                "PROBLEM",
                problemId,
                "Resolved thread: " + resolutionNote);

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), "Support thread resolved.");
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not resolve thread: " + exception.getMessage());
                });
    }

    private void reopenProblem() {
        if (activeProblem == null || TextUtils.isEmpty(problemId)) return;
        if (!AppConstants.ROLE_ADMIN.equals(currentUserRole)) return;

        Date now = new Date();
        binding.progressBar.setVisibility(View.VISIBLE);

        WriteBatch batch = firestoreHelper.getDb().batch();
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", AppConstants.TICKET_STATUS_OPEN);
        updates.put("updatedAt", now);
        batch.update(firestoreHelper.problemDoc(problemId), updates);

        ProblemSupportHelper.addReporterNotificationToBatch(
                batch,
                activeProblem.reporterId,
                problemId,
                activeProblem.category,
                "Support Thread Reopened",
                "An administrator reopened your " + activeProblem.category + " thread for follow-up.");

        AuditLogger.addToBatch(
                batch,
                currentUserId,
                AppConstants.ROLE_ADMIN,
                ProblemSupportHelper.AUDIT_PROBLEM_REOPENED,
                "PROBLEM",
                problemId,
                "Reopened resolved thread");

        batch.commit()
                .addOnSuccessListener(unused -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), "Thread reopened.");
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Could not reopen thread: " + exception.getMessage());
                });
    }
}
