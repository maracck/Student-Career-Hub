package com.example.studentcareerhub.ui.student;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityApplyJobBinding;
import com.example.studentcareerhub.service.ApplicationService;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.ui.common.LegalDocumentActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Full student job application form (Track B).
 * Captures cover letter, availability, optional expected rate, contact number, screening
 * question answers, optional resume upload/build, schedule snapshot, conflict warnings,
 * minor/SPES safeguards, no-fee notice, and privacy consent via {@link ApplicationService}.
 */
public class ApplyJobActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";

    private ActivityApplyJobBinding binding;
    private FirestoreHelper firestoreHelper;
    private String studentUid;
    private String jobId;

    private Job currentJob;
    private Student currentStudent;
    private final List<Application> studentApplications = new ArrayList<>();
    private final List<ScreeningFieldHolder> screeningFields = new ArrayList<>();
    private String attachedResumeUrl = "";
    private String attachedResumeName = "";

    private final ActivityResultLauncher<String[]> resumePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleResumeSelected);

    private final ActivityResultLauncher<Intent> resumeBuilderLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
                String generatedRef = result.getData().getStringExtra(ResumeBuilderActivity.EXTRA_RESUME_REF);
                String generatedName = result.getData().getStringExtra(ResumeBuilderActivity.EXTRA_RESUME_NAME);
                if (!TextUtils.isEmpty(generatedRef)) {
                    attachedResumeUrl = generatedRef;
                    attachedResumeName = !TextUtils.isEmpty(generatedName) ? generatedName : "Generated Resume";
                    updateResumeUi();
                }
            });

    private static final class ScreeningFieldHolder {
        final Job.ScreeningQuestion question;
        final String key;
        @Nullable final TextInputLayout textInputLayout;
        @Nullable final TextInputEditText editText;
        @Nullable final RadioGroup radioGroup;

        ScreeningFieldHolder(
                @NonNull Job.ScreeningQuestion question,
                @NonNull String key,
                @Nullable TextInputLayout textInputLayout,
                @Nullable TextInputEditText editText,
                @Nullable RadioGroup radioGroup) {
            this.question = question;
            this.key = key;
            this.textInputLayout = textInputLayout;
            this.editText = editText;
            this.radioGroup = radioGroup;
        }
    }

    public static void start(@NonNull Context context, @NonNull String jobId) {
        Intent intent = new Intent(context, ApplyJobActivity.class);
        intent.putExtra(EXTRA_JOB_ID, jobId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityApplyJobBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                getString(R.string.apply_form_title));

        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        studentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(jobId) || TextUtils.isEmpty(studentUid)) {
            Toast.makeText(this, "Unable to open application form.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        firestoreHelper = FirestoreHelper.getInstance();
        setupListeners();
        loadApplicationData();
    }

    private void setupListeners() {
        binding.btnReportFeeRequest.setOnClickListener(v ->
                ReportFormActivity.start(this, AppConstants.REPORT_TARGET_JOB, jobId, null));

        binding.btnViewAttachedResume.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(attachedResumeUrl)) {
                DocumentViewerActivity.open(this, attachedResumeUrl, "Attached Resume");
            }
        });

        binding.btnUploadApplicationResume.setOnClickListener(v ->
                resumePickerLauncher.launch(new String[]{
                        "application/pdf",
                        "image/jpeg",
                        "image/png",
                        "image/webp"
                }));

        binding.btnBuildApplicationResume.setOnClickListener(v ->
                resumeBuilderLauncher.launch(ResumeBuilderActivity.createIntent(this)));

        binding.btnReadPrivacyPolicy.setOnClickListener(v -> LegalDocumentActivity.openPrivacyPolicy(this));
        binding.btnReadTerms.setOnClickListener(v -> LegalDocumentActivity.openTermsOfService(this));
        binding.btnSubmitApplication.setOnClickListener(v -> submitApplication());
    }

    private void loadApplicationData() {
        setLoading(true);
        Task<DocumentSnapshot> jobTask = firestoreHelper.jobDoc(jobId).get();
        Task<DocumentSnapshot> studentTask = firestoreHelper.studentDoc(studentUid).get();
        Task<QuerySnapshot> appsTask = firestoreHelper.applicationsCol()
                .whereEqualTo("studentId", studentUid)
                .get();

        Tasks.whenAllComplete(jobTask, studentTask, appsTask)
                .addOnSuccessListener(tasks -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);

                    if (!jobTask.isSuccessful() || jobTask.getResult() == null || !jobTask.getResult().exists()) {
                        showFatalAndFinish("Job Unavailable", "This job posting could not be found.");
                        return;
                    }
                    currentJob = jobTask.getResult().toObject(Job.class);
                    if (currentJob == null) {
                        showFatalAndFinish("Job Unavailable", "Unable to load job details.");
                        return;
                    }
                    currentJob.jobId = jobTask.getResult().getId();

                    if (studentTask.isSuccessful() && studentTask.getResult() != null
                            && studentTask.getResult().exists()) {
                        currentStudent = studentTask.getResult().toObject(Student.class);
                    }

                    studentApplications.clear();
                    List<Application> sameJobApps = new ArrayList<>();
                    Date now = new Date();
                    if (appsTask.isSuccessful() && appsTask.getResult() != null) {
                        for (DocumentSnapshot doc : appsTask.getResult().getDocuments()) {
                            Application app = doc.toObject(Application.class);
                            if (app != null) {
                                app.applicationId = doc.getId();
                                studentApplications.add(app);
                                if (AppConstants.STATUS_OFFERED.equals(app.status) && app.isOfferExpired(now)) {
                                    ApplicationService.getInstance().expireOfferIfPast(app);
                                }
                                if (currentJob.jobId.equals(app.jobId)) {
                                    sameJobApps.add(app);
                                }
                            }
                        }
                    }

                    // Re-check hard gates before showing form
                    ApplyPreflightHelper.VerificationGateResult verificationResult =
                            ApplyPreflightHelper.evaluateStudentVerification(currentStudent);
                    if (!verificationResult.canApply) {
                        showFatalAndFinish(verificationResult.title, verificationResult.message);
                        return;
                    }

                    ApplicationService.ReapplyEligibility eligibility =
                            ApplicationService.evaluateReapplyEligibility(sameJobApps, currentJob, new Date());
                    if (!eligibility.allowed) {
                        showFatalAndFinish("Cannot Apply",
                                eligibility.blockReason != null ? eligibility.blockReason : "This job is no longer accepting applications.");
                        return;
                    }

                    ApplyPreflightHelper.AgeEligibilityResult ageResult =
                            ApplyPreflightHelper.evaluateAgeAndMinorEligibility(currentStudent, currentJob, new Date());
                    if (!ageResult.allowed) {
                        showFatalAndFinish("Eligibility Restriction",
                                ageResult.blockReason != null ? ageResult.blockReason : "You do not meet the age or minor-work limits for this job.");
                        return;
                    }

                    bindJobAndStudentDefaults(ageResult);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    setLoading(false);
                    showFatalAndFinish("Error", "Could not prepare application form: " + e.getMessage());
                });
    }

    private void bindJobAndStudentDefaults(@NonNull ApplyPreflightHelper.AgeEligibilityResult ageResult) {
        binding.tvJobTitle.setText(currentJob.title != null ? currentJob.title : "");
        binding.tvEmployerName.setText(currentJob.employerName != null ? currentJob.employerName : "");
        binding.tvJobScheduleSummary.setText(ApplyPreflightHelper.formatJobScheduleSummary(currentJob));
        binding.tvJobPaySummary.setText(formatPaySummary(currentJob));

        if (AppConstants.JOB_TYPE_OJT.equals(currentJob.jobType)) {
            binding.tilExpectedRate.setHint("Expected Allowance / Stipend (PHP, optional)");
        } else {
            String payLabel = !TextUtils.isEmpty(currentJob.payType)
                    ? currentJob.payType.toLowerCase(Locale.US)
                    : "daily";
            binding.tilExpectedRate.setHint("Expected Rate (PHP/" + payLabel + ", optional)");
        }

        if (currentStudent != null) {
            if (TextUtils.isEmpty(binding.etAvailability.getText())
                    && currentStudent.scheduleAvailable != null
                    && !currentStudent.scheduleAvailable.isEmpty()) {
                binding.etAvailability.setText(TextUtils.join(", ", currentStudent.scheduleAvailable));
            }
            if (TextUtils.isEmpty(binding.etContactNumber.getText())
                    && !TextUtils.isEmpty(currentStudent.mobileNumber)) {
                binding.etContactNumber.setText(currentStudent.mobileNumber);
            }
            if (TextUtils.isEmpty(attachedResumeUrl) && !TextUtils.isEmpty(currentStudent.resumeUrl)) {
                attachedResumeUrl = currentStudent.resumeUrl;
                resolveFirestoreResumeNameIfNeeded();
            }
        }
        updateResumeUi();

        renderMinorAndSpesNotice(ageResult);
        renderConflictWarnings();
        renderScreeningQuestions();
    }

    private void renderMinorAndSpesNotice(@NonNull ApplyPreflightHelper.AgeEligibilityResult ageResult) {
        boolean isSpes = AppConstants.JOB_TYPE_SPES.equals(currentJob.jobType);
        if (!ageResult.isMinorApplicant && !isSpes) {
            binding.cardMinorOrSpesNotice.setVisibility(View.GONE);
            return;
        }
        binding.cardMinorOrSpesNotice.setVisibility(View.VISIBLE);
        if (ageResult.isMinorApplicant && isSpes) {
            binding.tvMinorOrSpesTitle.setText("Minor Safeguards (Age " + ageResult.ageOnStartDate + ") & SPES Notice");
            binding.tvMinorOrSpesBody.setText(
                    "Workers aged 15–17 are protected under RA 9231 guidelines (max 8 hrs/day, 40 hrs/week, no 10 PM–6 AM shifts, no hazardous work). "
                            + "SPES postings also carry additional PESO eligibility conditions such as enrollment status and family income.");
        } else if (ageResult.isMinorApplicant) {
            binding.tvMinorOrSpesTitle.setText("Minor Safeguard Notice (Age " + ageResult.ageOnStartDate + ")");
            binding.tvMinorOrSpesBody.setText(
                    "Under RA 9231 guidelines for workers aged 15–17, you are protected by the 8 hrs/day, 40 hrs/week, no night work (10 PM–6 AM), and non-hazardous job rules. No DOLE permit upload is required here.");
        } else {
            binding.tvMinorOrSpesTitle.setText("SPES Eligibility Notice");
            binding.tvMinorOrSpesBody.setText(
                    "SPES jobs require age 15–30 and additional PESO eligibility conditions (such as enrollment status and family income) verified by the employer/PESO.");
        }
    }

    private void renderConflictWarnings() {
        ApplyPreflightHelper.ConflictReport conflictReport =
                ApplyPreflightHelper.evaluateScheduleConflicts(
                        currentStudent, currentJob, studentApplications, new Date());

        if (!conflictReport.strongBlockingWarnings.isEmpty()) {
            binding.cardStrongConflictWarning.setVisibility(View.VISIBLE);
            StringBuilder body = new StringBuilder();
            body.append("You can still apply, but you will not be able to accept an offer for this job unless the schedule changes or the other side is cleared:\n");
            for (String item : conflictReport.strongBlockingWarnings) {
                body.append("• ").append(item).append("\n");
            }
            binding.tvStrongConflictBody.setText(body.toString().trim());
        } else {
            binding.cardStrongConflictWarning.setVisibility(View.GONE);
        }

        if (!conflictReport.interviewWarnings.isEmpty() || !conflictReport.pendingNotices.isEmpty()) {
            binding.cardSoftConflictNotice.setVisibility(View.VISIBLE);
            StringBuilder body = new StringBuilder();
            body.append("You can continue applying, though these in-progress applications overlap with this schedule:\n");
            for (String item : conflictReport.interviewWarnings) {
                body.append("• [Interview stage] ").append(item).append("\n");
            }
            for (String item : conflictReport.pendingNotices) {
                body.append("• [Pending] ").append(item).append("\n");
            }
            binding.tvSoftConflictBody.setText(body.toString().trim());
        } else {
            binding.cardSoftConflictNotice.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(conflictReport.hoursWarning)) {
            binding.cardHoursWarning.setVisibility(View.VISIBLE);
            binding.tvHoursWarningBody.setText(conflictReport.hoursWarning);
        } else {
            binding.cardHoursWarning.setVisibility(View.GONE);
        }
    }

    private void renderScreeningQuestions() {
        screeningFields.clear();
        binding.layoutScreeningQuestionsContainer.removeAllViews();

        List<Job.ScreeningQuestion> questions = currentJob.screeningQuestions;
        if (questions == null || questions.isEmpty()) {
            binding.cardScreeningQuestions.setVisibility(View.GONE);
            return;
        }

        binding.cardScreeningQuestions.setVisibility(View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;

        for (int index = 0; index < questions.size(); index++) {
            Job.ScreeningQuestion question = questions.get(index);
            if (question == null) continue;
            String key = ApplyPreflightHelper.resolveQuestionKey(question, index);
            String questionText = !TextUtils.isEmpty(question.questionText)
                    ? question.questionText.trim()
                    : "Question " + (index + 1);
            String label = question.required ? questionText + " *" : questionText + " (Optional)";

            boolean isYesNoKnockout = !TextUtils.isEmpty(question.knockoutExpectedAnswer)
                    && ("yes".equalsIgnoreCase(question.knockoutExpectedAnswer.trim())
                    || "no".equalsIgnoreCase(question.knockoutExpectedAnswer.trim()));

            if (isYesNoKnockout) {
                TextView tvQuestion = new TextView(this);
                tvQuestion.setText(label);
                tvQuestion.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                tvQuestion.setTextSize(14f);
                LinearLayout.LayoutParams qParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qParams.topMargin = index == 0 ? 0 : Math.round(10 * density);
                tvQuestion.setLayoutParams(qParams);
                binding.layoutScreeningQuestionsContainer.addView(tvQuestion);

                RadioGroup radioGroup = new RadioGroup(this);
                radioGroup.setOrientation(RadioGroup.HORIZONTAL);
                RadioButton rbYes = new RadioButton(this);
                rbYes.setId(View.generateViewId());
                rbYes.setText("Yes");
                RadioButton rbNo = new RadioButton(this);
                rbNo.setId(View.generateViewId());
                rbNo.setText("No");
                radioGroup.addView(rbYes);
                radioGroup.addView(rbNo);
                binding.layoutScreeningQuestionsContainer.addView(radioGroup);

                screeningFields.add(new ScreeningFieldHolder(question, key, null, null, radioGroup));
            } else {
                TextInputLayout til = new TextInputLayout(
                        this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
                til.setHint(label);
                LinearLayout.LayoutParams tilParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tilParams.topMargin = index == 0 ? 0 : Math.round(10 * density);
                til.setLayoutParams(tilParams);

                TextInputEditText et = new TextInputEditText(til.getContext());
                et.setMinLines(1);
                til.addView(et);
                binding.layoutScreeningQuestionsContainer.addView(til);

                screeningFields.add(new ScreeningFieldHolder(question, key, til, et, null));
            }
        }
    }

    private void handleResumeSelected(@Nullable Uri uri) {
        if (uri == null) return;
        setLoading(true);
        binding.btnUploadApplicationResume.setEnabled(false);

        DocumentUploadHelper.uploadFile(
                this,
                uri,
                DocumentUploadHelper.Visibility.APPLICATION_SHARED,
                new DocumentUploadHelper.UploadCallback() {
                    @Override
                    public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        binding.btnUploadApplicationResume.setEnabled(true);
                        attachedResumeUrl = fileReference;
                        attachedResumeName = metadata != null && !TextUtils.isEmpty(metadata.fileName)
                                ? metadata.fileName
                                : "Resume attached";
                        updateResumeUi();

                        firestoreHelper.studentDoc(studentUid)
                                .set(Collections.singletonMap("resumeUrl", fileReference), SetOptions.merge());
                        AuditLogger.log(
                                studentUid,
                                AppConstants.ROLE_STUDENT,
                                ApplyPreflightHelper.AUDIT_RESUME_UPLOADED,
                                "STUDENT",
                                studentUid,
                                "Uploaded resume from apply form: " + attachedResumeName);
                        SnackbarHelper.show(binding.getRoot(), "Resume attached.");
                    }

                    @Override
                    public void onError(Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        binding.btnUploadApplicationResume.setEnabled(true);
                        SnackbarHelper.showLong(binding.getRoot(),
                                "Resume upload failed: " + exception.getMessage());
                    }
                });
    }

    private void resolveFirestoreResumeNameIfNeeded() {
        if (TextUtils.isEmpty(attachedResumeUrl)
                || !attachedResumeUrl.startsWith(DocumentUploadHelper.SCHEME_FIRESTORE)) {
            return;
        }
        DocumentReference fileRef = DocumentUploadHelper.parseFileReference(attachedResumeUrl);
        if (fileRef == null) return;
        fileRef.get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed() || !doc.exists()) return;
            String fileName = doc.getString("fileName");
            if (!TextUtils.isEmpty(fileName)) {
                attachedResumeName = fileName;
                updateResumeUi();
            }
        });
    }

    private void updateResumeUi() {
        if (TextUtils.isEmpty(attachedResumeUrl)) {
            binding.tvAttachedResumeName.setText("No resume attached (optional, recommended)");
            binding.tvAttachedResumeName.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            binding.btnViewAttachedResume.setVisibility(View.GONE);
        } else {
            String display = !TextUtils.isEmpty(attachedResumeName)
                    ? attachedResumeName
                    : (attachedResumeUrl.startsWith(DocumentUploadHelper.SCHEME_FIRESTORE)
                    ? "Profile resume attached"
                    : "Resume file attached");
            binding.tvAttachedResumeName.setText(display);
            binding.tvAttachedResumeName.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
            binding.btnViewAttachedResume.setVisibility(View.VISIBLE);
        }
    }

    private void submitApplication() {
        if (currentJob == null || currentStudent == null) return;

        if (!EmailVerificationHelper.isEmailVerified()) {
            EmailVerificationHelper.requireVerifiedEmail(this, "apply for jobs");
            return;
        }

        String coverLetter = textOf(binding.etCoverLetter);
        if (coverLetter.length() < 20) {
            binding.tilCoverLetter.setError("Please write at least 20 characters for your cover letter.");
            binding.etCoverLetter.requestFocus();
            return;
        }
        binding.tilCoverLetter.setError(null);

        String availability = textOf(binding.etAvailability);
        if (availability.isEmpty()) {
            binding.tilAvailability.setError("Please describe your availability.");
            binding.etAvailability.requestFocus();
            return;
        }
        binding.tilAvailability.setError(null);

        String contactNumber = textOf(binding.etContactNumber);
        if (contactNumber.length() < 7) {
            binding.tilContactNumber.setError("Please enter a valid contact number.");
            binding.etContactNumber.requestFocus();
            return;
        }
        binding.tilContactNumber.setError(null);

        Double expectedRate = null;
        String expectedRateRaw = textOf(binding.etExpectedRate);
        if (!expectedRateRaw.isEmpty()) {
            try {
                expectedRate = Double.parseDouble(expectedRateRaw);
                if (expectedRate <= 0) {
                    binding.tilExpectedRate.setError("Enter a positive amount or leave blank.");
                    return;
                }
            } catch (NumberFormatException e) {
                binding.tilExpectedRate.setError("Enter a valid number.");
                return;
            }
        }
        binding.tilExpectedRate.setError(null);

        Map<String, String> screeningAnswers = new LinkedHashMap<>();
        for (ScreeningFieldHolder holder : screeningFields) {
            String answer = "";
            if (holder.radioGroup != null) {
                int checkedId = holder.radioGroup.getCheckedRadioButtonId();
                if (checkedId != -1) {
                    RadioButton selected = holder.radioGroup.findViewById(checkedId);
                    if (selected != null && selected.getText() != null) {
                        answer = selected.getText().toString().trim();
                    }
                }
                if (holder.question.required && answer.isEmpty()) {
                    SnackbarHelper.showLong(binding.getRoot(),
                            "Please answer: " + holder.question.questionText);
                    return;
                }
            } else if (holder.editText != null) {
                answer = textOf(holder.editText);
                if (holder.question.required && answer.isEmpty()) {
                    if (holder.textInputLayout != null) {
                        holder.textInputLayout.setError("This question is required.");
                    }
                    holder.editText.requestFocus();
                    return;
                }
                if (holder.textInputLayout != null) {
                    holder.textInputLayout.setError(null);
                }
            }
            if (!answer.isEmpty()) {
                screeningAnswers.put(holder.key, answer);
            }
        }

        if (!binding.cbPrivacyConsent.isChecked()) {
            SnackbarHelper.showLong(binding.getRoot(),
                    "Please check the privacy and terms consent box before submitting.");
            return;
        }

        Date consentAcceptedAt = new Date();
        Application draftApplication = new Application();
        draftApplication.jobId = currentJob.jobId;
        draftApplication.jobTitle = currentJob.title;
        draftApplication.employerName = currentJob.employerName;
        draftApplication.studentId = studentUid;
        draftApplication.employerId = currentJob.employerId;
        draftApplication.coverLetter = coverLetter;
        draftApplication.availability = availability;
        draftApplication.expectedRate = expectedRate;
        draftApplication.contactNumber = contactNumber;
        draftApplication.resumeUrl = attachedResumeUrl;
        draftApplication.consentAcceptedAt = consentAcceptedAt;
        draftApplication.screeningAnswers = screeningAnswers;
        draftApplication.copyScheduleSnapshotFrom(currentJob);

        // Save mobileNumber back to student profile if missing
        if (TextUtils.isEmpty(currentStudent.mobileNumber)) {
            firestoreHelper.studentDoc(studentUid)
                    .set(Collections.singletonMap("mobileNumber", contactNumber), SetOptions.merge());
        }

        setLoading(true);
        ApplicationService.getInstance().submitNewApplication(
                draftApplication,
                currentJob,
                new ApplicationService.SubmitApplicationCallback() {
                    @Override
                    public void onSuccess(@NonNull String applicationId) {
                        if (isFinishing() || isDestroyed()) return;
                        AuditLogger.log(
                                studentUid,
                                AppConstants.ROLE_STUDENT,
                                ApplyPreflightHelper.AUDIT_PRIVACY_CONSENT_ACCEPTED,
                                "APPLICATION",
                                applicationId,
                                "Accepted application privacy consent for "
                                        + (!TextUtils.isEmpty(currentJob.title) ? currentJob.title : currentJob.jobId));

                        boolean knockedOut = ApplyPreflightHelper.hasKnockoutMismatch(
                                currentJob.screeningQuestions, screeningAnswers);
                        if (knockedOut) {
                            ApplicationService.getInstance().changeStatus(
                                    applicationId,
                                    AppConstants.STATUS_REJECTED,
                                    studentUid,
                                    AppConstants.ACTOR_SYSTEM,
                                    AppConstants.REJECT_REASON_QUALIFICATION,
                                    null,
                                    new ApplicationService.StatusChangeCallback() {
                                        @Override
                                        public void onSuccess() {
                                            if (isFinishing() || isDestroyed()) return;
                                            setLoading(false);
                                            setResult(RESULT_OK);
                                            new MaterialAlertDialogBuilder(ApplyJobActivity.this)
                                                    .setTitle("Qualification Check")
                                                    .setMessage("Your application was recorded, but a required screening question did not match the job's qualification criteria ("
                                                            + AppConstants.REJECT_REASON_QUALIFICATION + ").")
                                                    .setPositiveButton("OK", (d, w) -> finish())
                                                    .setCancelable(false)
                                                    .show();
                                        }

                                        @Override
                                        public void onError(@NonNull Exception exception) {
                                            if (isFinishing() || isDestroyed()) return;
                                            setLoading(false);
                                            setResult(RESULT_OK);
                                            Toast.makeText(ApplyJobActivity.this, R.string.application_submitted, Toast.LENGTH_SHORT).show();
                                            finish();
                                        }
                                    });
                        } else {
                            setLoading(false);
                            setResult(RESULT_OK);
                            Toast.makeText(ApplyJobActivity.this, R.string.application_submitted, Toast.LENGTH_SHORT).show();
                            finish();
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        SnackbarHelper.showLong(binding.getRoot(),
                                exception.getMessage() != null
                                        ? exception.getMessage()
                                        : getString(R.string.error_generic));
                    }
                });
    }

    @NonNull
    private String formatPaySummary(@NonNull Job job) {
        if (AppConstants.JOB_TYPE_OJT.equals(job.jobType)) {
            return job.schoolEndorsementRequired
                    ? "OJT / Internship · School endorsement required"
                    : "OJT / Internship";
        }
        double amount = job.payAmount > 0 ? job.payAmount : job.salary;
        NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
        String unit = "day";
        if (AppConstants.PAY_TYPE_HOURLY.equals(job.payType)) {
            unit = "hour";
        } else if (AppConstants.PAY_TYPE_MONTHLY.equals(job.payType)) {
            unit = "month";
        }
        return "₱" + nf.format(amount) + "/" + unit;
    }

    private void showFatalAndFinish(@NonNull String title, @NonNull String message) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", (d, w) -> finish())
                .setCancelable(false)
                .show();
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSubmitApplication.setEnabled(!loading);
    }

    @NonNull
    private String textOf(@Nullable TextInputEditText editText) {
        return editText != null && editText.getText() != null
                ? editText.getText().toString().trim()
                : "";
    }
}
