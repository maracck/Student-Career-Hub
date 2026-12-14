package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.model.Problem;
import com.example.studentcareerhub.data.model.Report;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentAdminDashboardBinding;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.Date;
import java.util.HashSet;
import java.util.Set;

/**
 * Admin dashboard displaying platform totals, pending verifications, pending job approvals/edits,
 * active postings, reported/suspended accounts, open reports, and unresolved problems/appeals.
 */
public class AdminDashboardFragment extends Fragment {

    private FragmentAdminDashboardBinding binding;
    @Nullable private String oldestPendingEmployerId;
    private int pendingStudentsCount = 0;
    private int pendingEmployersCount = 0;
    private int pendingNewJobsCount = 0;
    private int pendingJobEditsCount = 0;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminDashboardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.swipeRefresh.setOnRefreshListener(this::loadStats);

        binding.cardTotalStudents.setOnClickListener(v -> openAccountsAndAppeals(false));
        binding.cardTotalEmployers.setOnClickListener(v -> openAccountsAndAppeals(false));
        binding.cardPendingVerifications.setOnClickListener(v -> openVerifications());
        binding.cardPendingJobs.setOnClickListener(v -> openJobs(
                pendingNewJobsCount == 0 && pendingJobEditsCount > 0
                        ? AdminJobApprovalsFragment.FILTER_PENDING_EDITS
                        : AdminJobApprovalsFragment.FILTER_PENDING_NEW));
        binding.cardActiveJobs.setOnClickListener(v -> openJobs(AdminJobApprovalsFragment.FILTER_ACTIVE));
        binding.cardReportedAccounts.setOnClickListener(v -> openAccountsAndAppeals(false));
        binding.cardOpenReports.setOnClickListener(v -> openReports(AppConstants.TICKET_STATUS_OPEN));
        binding.cardUnresolvedProblems.setOnClickListener(v -> openProblems());

        binding.btnOpenAccountsAppeals.setOnClickListener(v -> openAccountsAndAppeals(true));
        binding.btnOpenAuditLog.setOnClickListener(v -> {
            if (getActivity() instanceof AdminMainActivity) {
                ((AdminMainActivity) getActivity()).openAuditLog();
            }
        });
        binding.btnOpenFeedback.setOnClickListener(v -> {
            if (getActivity() instanceof AdminMainActivity) {
                ((AdminMainActivity) getActivity()).openFeedbackInbox();
            }
        });

        binding.btnReviewOldest.setOnClickListener(v -> {
            if (oldestPendingEmployerId == null) return;
            Intent intent = new Intent(requireContext(), AdminVerificationDetailActivity.class);
            intent.putExtra(AdminVerificationDetailActivity.EXTRA_EMPLOYER_ID, oldestPendingEmployerId);
            startActivity(intent);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadStats();
    }

    private void openVerifications() {
        if (getActivity() instanceof AdminMainActivity) {
            boolean showStudents = pendingStudentsCount > 0 || pendingEmployersCount == 0;
            ((AdminMainActivity) getActivity()).openVerificationsWithFilter(
                    AppConstants.VERIFICATION_PENDING, showStudents);
        }
    }

    private void openJobs(@Nullable String filter) {
        if (getActivity() instanceof AdminMainActivity) {
            ((AdminMainActivity) getActivity()).openJobsWithFilter(filter);
        }
    }

    private void openReports(@Nullable String filter) {
        if (getActivity() instanceof AdminMainActivity) {
            ((AdminMainActivity) getActivity()).openReportsWithFilter(filter);
        }
    }

    private void openProblems() {
        if (getActivity() instanceof AdminMainActivity) {
            ((AdminMainActivity) getActivity()).openProblemsTab();
        }
    }

    private void openAccountsAndAppeals(boolean startOnAppealsTab) {
        if (getActivity() instanceof AdminMainActivity) {
            ((AdminMainActivity) getActivity()).openAccountsAndAppeals(startOnAppealsTab);
        }
    }

    private void loadStats() {
        if (!isAdded() || binding == null) return;
        binding.swipeRefresh.setRefreshing(true);
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();

        Task<QuerySnapshot> usersTask = firestoreHelper.usersCol().get();
        Task<QuerySnapshot> studentsTask = firestoreHelper.studentsCol().get();
        Task<QuerySnapshot> employersTask = firestoreHelper.employersCol().get();
        Task<QuerySnapshot> jobsTask = firestoreHelper.jobsCol().get();
        Task<QuerySnapshot> reportsTask = firestoreHelper.reportsCol().get();
        Task<QuerySnapshot> problemsTask = firestoreHelper.problemsCol().get();

        Tasks.whenAllComplete(usersTask, studentsTask, employersTask, jobsTask, reportsTask, problemsTask)
                .addOnSuccessListener(tasks -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);

                    int totalStudentsFromUsers = 0;
                    int totalEmployersFromUsers = 0;
                    int suspendedUsers = 0;
                    if (usersTask.isSuccessful() && usersTask.getResult() != null) {
                        for (DocumentSnapshot doc : usersTask.getResult().getDocuments()) {
                            User user = FirestoreHelper.safeToObject(doc, User.class);
                            if (user == null) continue;
                            if (TextUtils.isEmpty(user.uid)) user.uid = doc.getId();
                            if (AppConstants.ROLE_STUDENT.equals(user.role)) totalStudentsFromUsers++;
                            if (AppConstants.ROLE_EMPLOYER.equals(user.role)) totalEmployersFromUsers++;
                            if (AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState)) {
                                suspendedUsers++;
                            }
                        }
                    }

                    int studentProfileCount = 0;
                    pendingStudentsCount = 0;
                    if (studentsTask.isSuccessful() && studentsTask.getResult() != null) {
                        studentProfileCount = studentsTask.getResult().size();
                        for (DocumentSnapshot doc : studentsTask.getResult().getDocuments()) {
                            Student student = FirestoreHelper.safeToObject(doc, Student.class);
                            if (student == null) continue;
                            if (TextUtils.isEmpty(student.uid)) student.uid = doc.getId();
                            String status = AdminStudentVerificationAdapter.resolveStudentStatus(student);
                            if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) {
                                pendingStudentsCount++;
                            }
                        }
                    }

                    int employerProfileCount = 0;
                    pendingEmployersCount = 0;
                    Employer oldestPendingEmployer = null;
                    Date oldestDate = null;
                    if (employersTask.isSuccessful() && employersTask.getResult() != null) {
                        employerProfileCount = employersTask.getResult().size();
                        for (DocumentSnapshot doc : employersTask.getResult().getDocuments()) {
                            Employer employer = FirestoreHelper.safeToObject(doc, Employer.class);
                            if (employer == null) continue;
                            employer.uid = doc.getId();
                            if (AppConstants.VERIFICATION_PENDING.equals(employer.getEffectiveVerificationStatus())) {
                                pendingEmployersCount++;
                                Date submitted = employer.verificationSubmittedAt;
                                if (oldestPendingEmployer == null
                                        || (submitted != null && (oldestDate == null || submitted.before(oldestDate)))) {
                                    oldestPendingEmployer = employer;
                                    oldestDate = submitted;
                                }
                            }
                        }
                    }

                    pendingNewJobsCount = 0;
                    pendingJobEditsCount = 0;
                    int activeJobsCount = 0;
                    if (jobsTask.isSuccessful() && jobsTask.getResult() != null) {
                        for (DocumentSnapshot doc : jobsTask.getResult().getDocuments()) {
                            Job job = FirestoreHelper.safeToObject(doc, Job.class);
                            if (job == null) continue;
                            if (TextUtils.isEmpty(job.jobId)) job.jobId = doc.getId();
                            if (AppConstants.JOB_STATE_PENDING_REVIEW.equals(job.jobState)) {
                                pendingNewJobsCount++;
                            }
                            if (job.pendingEdit != null && !job.pendingEdit.isEmpty()) {
                                pendingJobEditsCount++;
                            }
                            if (AppConstants.JOB_STATE_ACTIVE.equals(job.jobState)) {
                                activeJobsCount++;
                            }
                        }
                    }

                    int openReportsCount = 0;
                    Set<String> reportedAccountIds = new HashSet<>();
                    if (reportsTask.isSuccessful() && reportsTask.getResult() != null) {
                        for (DocumentSnapshot doc : reportsTask.getResult().getDocuments()) {
                            Report report = FirestoreHelper.safeToObject(doc, Report.class);
                            if (report == null) continue;
                            if (TextUtils.isEmpty(report.reportId)) report.reportId = doc.getId();
                            if (!AppConstants.TICKET_STATUS_RESOLVED.equals(report.status)) {
                                openReportsCount++;
                            }
                            if ((AppConstants.REPORT_TARGET_EMPLOYER.equals(report.targetType)
                                    || AppConstants.REPORT_TARGET_STUDENT.equals(report.targetType))
                                    && !TextUtils.isEmpty(report.targetId)) {
                                reportedAccountIds.add(report.targetId);
                            }
                        }
                    }

                    int unresolvedProblemsCount = 0;
                    int unresolvedAppealsCount = 0;
                    if (problemsTask.isSuccessful() && problemsTask.getResult() != null) {
                        for (DocumentSnapshot doc : problemsTask.getResult().getDocuments()) {
                            Problem problem = FirestoreHelper.safeProblemFromSnapshot(doc);
                            if (problem == null) continue;
                            if (!AppConstants.TICKET_STATUS_RESOLVED.equals(problem.status)) {
                                unresolvedProblemsCount++;
                                if (AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION.equals(problem.category)) {
                                    unresolvedAppealsCount++;
                                }
                            }
                        }
                    }

                    int totalStudents = Math.max(totalStudentsFromUsers, studentProfileCount);
                    int totalEmployers = Math.max(totalEmployersFromUsers, employerProfileCount);
                    int totalPendingVerifications = pendingStudentsCount + pendingEmployersCount;
                    int totalPendingJobs = pendingNewJobsCount + pendingJobEditsCount;

                    binding.tvTotalStudents.setText(String.valueOf(totalStudents));
                    binding.tvTotalEmployers.setText(String.valueOf(totalEmployers));
                    binding.tvPendingVerifications.setText(String.valueOf(totalPendingVerifications));
                    binding.tvPendingVerificationsSub.setText(
                            pendingStudentsCount + " students • " + pendingEmployersCount + " employers");
                    binding.tvPendingJobs.setText(String.valueOf(totalPendingJobs));
                    binding.tvPendingJobsSub.setText(
                            pendingNewJobsCount + " new • " + pendingJobEditsCount + " edits");
                    binding.tvActiveJobs.setText(String.valueOf(activeJobsCount));
                    binding.tvReportedAccounts.setText(String.valueOf(reportedAccountIds.size()));
                    binding.tvReportedAccountsSub.setText(suspendedUsers + " suspended");
                    binding.tvOpenReports.setText(String.valueOf(openReportsCount));
                    binding.tvUnresolvedProblems.setText(String.valueOf(unresolvedProblemsCount));
                    binding.tvUnresolvedProblemsSub.setText(unresolvedAppealsCount + " appeals");

                    if (oldestPendingEmployer != null) {
                        oldestPendingEmployerId = oldestPendingEmployer.uid;
                        binding.cardOldestPending.setVisibility(View.VISIBLE);
                        binding.tvNoPendingShortcut.setVisibility(View.GONE);
                        String name = oldestPendingEmployer.getEffectiveCompanyName();
                        binding.tvOldestBusinessName.setText(!name.isEmpty() ? name : "Unnamed Business");
                        String dateLabel = oldestPendingEmployer.verificationSubmittedAt != null
                                ? "Submitted " + DateUtil.getRelativeTime(oldestPendingEmployer.verificationSubmittedAt)
                                : "Awaiting review";
                        binding.tvOldestSubmittedAt.setText(dateLabel);
                    } else {
                        oldestPendingEmployerId = null;
                        binding.cardOldestPending.setVisibility(View.GONE);
                        binding.tvNoPendingShortcut.setVisibility(View.VISIBLE);
                    }
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    binding.swipeRefresh.setRefreshing(false);
                    SnackbarHelper.show(binding.getRoot(), "Failed to load dashboard counts.");
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
