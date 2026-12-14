package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Notification;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityNotificationsBinding;
import com.example.studentcareerhub.ui.adapter.NotificationAdapter;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.example.studentcareerhub.ui.employer.ApplicantsActivity;
import com.example.studentcareerhub.ui.employer.StudentProfileViewActivity;
import com.example.studentcareerhub.ui.student.ApplicationDetailActivity;
import com.example.studentcareerhub.ui.student.JobDetailActivity;
import com.example.studentcareerhub.util.ConversationHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * In-app notifications inbox (Track A): supports pull-to-refresh, unread count badge,
 * category grouping filters + chronological sections, mark-as-read on open, and rich detail
 * sheets with deep links for both students and employers.
 */
public class NotificationsActivity extends AppCompatActivity {

    private static final String FILTER_ALL = "ALL";
    private static final String FILTER_UNREAD = "UNREAD";
    private static final String FILTER_APPLICATIONS = "APPLICATIONS";
    private static final String FILTER_MESSAGES = "MESSAGES";
    private static final String FILTER_OTHER = "OTHER";

    private ActivityNotificationsBinding binding;
    private NotificationAdapter adapter;
    private final List<Notification> allNotifications = new ArrayList<>();
    private String currentFilter = FILTER_ALL;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityNotificationsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot());
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_mark_all_read) {
                markAllRead();
                return true;
            }
            return false;
        });

        adapter = new NotificationAdapter(this::onNotificationClicked);
        binding.rvNotifications.setLayoutManager(new LinearLayoutManager(this));
        binding.rvNotifications.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(this::loadNotifications);
        binding.btnRetry.setOnClickListener(v -> loadNotifications());

        setupFilterChips();
        loadNotifications();
    }

    private void setupFilterChips() {
        binding.chipGroupAll.setOnClickListener(v -> { currentFilter = FILTER_ALL; applyFilter(); });
        binding.chipGroupUnread.setOnClickListener(v -> { currentFilter = FILTER_UNREAD; applyFilter(); });
        binding.chipGroupApplications.setOnClickListener(v -> { currentFilter = FILTER_APPLICATIONS; applyFilter(); });
        binding.chipGroupMessages.setOnClickListener(v -> { currentFilter = FILTER_MESSAGES; applyFilter(); });
        binding.chipGroupOther.setOnClickListener(v -> { currentFilter = FILTER_OTHER; applyFilter(); });
    }

    private void loadNotifications() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        if (!binding.swipeRefresh.isRefreshing()) {
            binding.progressBar.setVisibility(View.VISIBLE);
        }
        binding.layoutEmpty.setVisibility(View.GONE);
        binding.layoutError.setVisibility(View.GONE);

        FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .limit(100)
                .get()
                .addOnSuccessListener(query -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    allNotifications.clear();
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        Notification notification = FirestoreHelper.safeToObject(doc, Notification.class);
                        if (notification != null) {
                            notification.notificationId = doc.getId();
                            allNotifications.add(notification);
                        }
                    }
                    allNotifications.sort((a, b) -> {
                        if (a.createdAt == null && b.createdAt == null) return 0;
                        if (a.createdAt == null) return 1;
                        if (b.createdAt == null) return -1;
                        return b.createdAt.compareTo(a.createdAt);
                    });
                    updateUnreadBadge();
                    applyFilter();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    binding.rvNotifications.setVisibility(View.GONE);
                    binding.layoutEmpty.setVisibility(View.GONE);
                    binding.layoutError.setVisibility(View.VISIBLE);
                });
    }

    private void updateUnreadBadge() {
        int unreadCount = 0;
        for (Notification notification : allNotifications) {
            if (!notification.read) unreadCount++;
        }
        if (unreadCount > 0) {
            binding.tvUnreadCountBadge.setText(unreadCount + " unread");
            binding.tvUnreadCountBadge.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            binding.tvUnreadCountBadge.setText("All caught up");
            binding.tvUnreadCountBadge.setTextColor(ContextCompat.getColor(this, R.color.secondary_dark));
        }
        binding.tvTotalSummary.setText(allNotifications.size() == 1
                ? "1 notification"
                : allNotifications.size() + " notifications");
    }

    private void applyFilter() {
        List<Notification> filtered = new ArrayList<>();
        for (Notification notification : allNotifications) {
            if (matchesFilter(notification)) {
                filtered.add(notification);
            }
        }
        adapter.setNotifications(filtered);
        boolean isEmpty = filtered.isEmpty();
        binding.layoutEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        binding.rvNotifications.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private boolean matchesFilter(@NonNull Notification notification) {
        switch (currentFilter) {
            case FILTER_UNREAD:
                return !notification.read;
            case FILTER_APPLICATIONS:
                return NotificationHelper.TYPE_STATUS_CHANGE.equals(notification.type)
                        || NotificationHelper.TYPE_NEW_APPLICATION.equals(notification.type)
                        || NotificationHelper.TYPE_UPDATE_REQUEST.equals(notification.type);
            case FILTER_MESSAGES:
                return NotificationHelper.TYPE_NEW_MESSAGE.equals(notification.type);
            case FILTER_OTHER:
                return NotificationHelper.TYPE_NEW_JOB.equals(notification.type)
                        || NotificationHelper.TYPE_JOB_NOTICE.equals(notification.type)
                        || (!NotificationHelper.TYPE_STATUS_CHANGE.equals(notification.type)
                        && !NotificationHelper.TYPE_NEW_APPLICATION.equals(notification.type)
                        && !NotificationHelper.TYPE_UPDATE_REQUEST.equals(notification.type)
                        && !NotificationHelper.TYPE_NEW_MESSAGE.equals(notification.type));
            default:
                return true;
        }
    }

    private void onNotificationClicked(@NonNull Notification notification, int adapterPosition) {
        if (!notification.read && !TextUtils.isEmpty(notification.notificationId)) {
            notification.read = true;
            updateUnreadBadge();
            if (FILTER_UNREAD.equals(currentFilter)) {
                applyFilter();
            } else {
                adapter.notifyItemChanged(adapterPosition);
            }
            FirestoreHelper.getInstance().notificationsCol()
                    .document(notification.notificationId)
                    .update("read", true);
        }
        showNotificationDetailSheet(notification);
    }

    private void showNotificationDetailSheet(@NonNull Notification notification) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * density);
        int smallGap = (int) (6 * density);
        int medGap = (int) (14 * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        String currentUid = FirestoreHelper.getInstance().getCurrentUid();
        String applicationId = notification.getDataString("applicationId");
        String jobTitle = notification.getDataString("jobTitle");
        String businessName = notification.getDataString("businessName");
        String contactPersonName = notification.getDataString("contactPersonName");
        String contactPersonRole = notification.getDataString("contactPersonRole");
        String stage = notification.getDataString("stage");
        if (TextUtils.isEmpty(stage)) stage = notification.getDataString("status");
        String interviewDate = notification.getDataString("interviewDate");
        String reason = notification.getDataString("reason");
        String jobId = notification.getDataString("jobId");
        String employerId = notification.getDataString("employerId");
        String studentId = notification.getDataString("studentId");
        String location = notification.getDataString("location");
        String address = notification.getDataString("address");
        boolean isVerified = notification.getDataBoolean("isVerified");
        boolean currentUserIsEmployer = !TextUtils.isEmpty(currentUid) && currentUid.equals(employerId);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(!TextUtils.isEmpty(jobTitle) ? jobTitle
                : (!TextUtils.isEmpty(notification.title) ? notification.title : "Notification"));
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        root.addView(tvTitle);

        TextView tvBusiness = new TextView(this);
        tvBusiness.setTextSize(14);
        tvBusiness.setTextColor(ContextCompat.getColor(this, R.color.primary));
        LinearLayout.LayoutParams bizLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bizLp.topMargin = smallGap;
        tvBusiness.setLayoutParams(bizLp);
        tvBusiness.setText(formatEmployerDisplay(businessName, contactPersonName, contactPersonRole));
        if (TextUtils.isEmpty(tvBusiness.getText())) {
            tvBusiness.setVisibility(View.GONE);
        }
        root.addView(tvBusiness);

        TextView tvAddress = new TextView(this);
        tvAddress.setTextSize(13);
        tvAddress.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        LinearLayout.LayoutParams addrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        addrLp.topMargin = smallGap / 2;
        tvAddress.setLayoutParams(addrLp);
        String initialPlace = isVerified && !TextUtils.isEmpty(address) ? address : location;
        if (!TextUtils.isEmpty(initialPlace)) {
            tvAddress.setText(initialPlace);
        } else {
            tvAddress.setVisibility(View.GONE);
        }
        root.addView(tvAddress);

        TextView tvStage = new TextView(this);
        tvStage.setTextSize(15);
        tvStage.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stageLp.topMargin = medGap;
        tvStage.setLayoutParams(stageLp);
        tvStage.setText(buildDetailSentence(notification.body, stage, interviewDate, reason));
        root.addView(tvStage);

        TextView tvTime = new TextView(this);
        tvTime.setTextSize(12);
        tvTime.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        timeLp.topMargin = smallGap;
        tvTime.setLayoutParams(timeLp);
        tvTime.setText(notification.createdAt != null ? DateUtil.getRelativeTime(notification.createdAt) : "");
        root.addView(tvTime);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = medGap;
        actions.setLayoutParams(actLp);

        if (currentUserIsEmployer) {
            if (!TextUtils.isEmpty(studentId)) {
                MaterialButton btnViewApplicant = new MaterialButton(this);
                btnViewApplicant.setText("View Applicant Profile");
                btnViewApplicant.setOnClickListener(v -> {
                    sheet.dismiss();
                    Intent intent = new Intent(this, StudentProfileViewActivity.class);
                    if (!TextUtils.isEmpty(applicationId)) {
                        intent.putExtra(StudentProfileViewActivity.EXTRA_APPLICATION_ID, applicationId);
                    }
                    intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, studentId);
                    intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_ID, jobId);
                    intent.putExtra(StudentProfileViewActivity.EXTRA_JOB_TITLE, jobTitle);
                    intent.putExtra(StudentProfileViewActivity.EXTRA_EMPLOYER_NAME, businessName);
                    startActivity(intent);
                });
                actions.addView(btnViewApplicant);
            }
            if (!TextUtils.isEmpty(jobId)) {
                MaterialButton btnViewApplicants = new MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnViewApplicants.setText("View All Applicants");
                btnViewApplicants.setOnClickListener(v -> {
                    sheet.dismiss();
                    Intent intent = new Intent(this, ApplicantsActivity.class);
                    intent.putExtra(ApplicantsActivity.EXTRA_JOB_ID, jobId);
                    intent.putExtra(ApplicantsActivity.EXTRA_JOB_TITLE, jobTitle);
                    startActivity(intent);
                });
                actions.addView(btnViewApplicants);
            }
        } else {
            if (!TextUtils.isEmpty(applicationId)) {
                MaterialButton btnViewApplication = new MaterialButton(this);
                btnViewApplication.setText("View Application & Timeline");
                btnViewApplication.setOnClickListener(v -> {
                    sheet.dismiss();
                    ApplicationDetailActivity.start(this, applicationId);
                });
                actions.addView(btnViewApplication);
            }
            if (!TextUtils.isEmpty(jobId)) {
                MaterialButton btnViewJob = new MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnViewJob.setText("View Job Posting");
                btnViewJob.setOnClickListener(v -> {
                    sheet.dismiss();
                    Intent intent = new Intent(this, JobDetailActivity.class);
                    intent.putExtra(JobDetailActivity.EXTRA_JOB_ID, jobId);
                    startActivity(intent);
                });
                actions.addView(btnViewJob);
            }
        }

        if (!TextUtils.isEmpty(employerId) && (!currentUserIsEmployer || !TextUtils.isEmpty(studentId))) {
            MaterialButton btnMessage = new MaterialButton(this, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnMessage.setText(currentUserIsEmployer ? "Message Applicant" : "Message Employer");
            btnMessage.setOnClickListener(v -> {
                if (currentUid == null) return;
                String resolvedStudentId = !TextUtils.isEmpty(studentId) ? studentId : currentUid;
                String employerDisplay = tvBusiness.getText() != null && tvBusiness.getText().length() > 0
                        ? tvBusiness.getText().toString() : "Employer";
                btnMessage.setEnabled(false);
                ConversationHelper.getOrCreateConversation(
                        resolvedStudentId,
                        "Student",
                        employerId,
                        employerDisplay,
                        !TextUtils.isEmpty(jobId) ? jobId : "general",
                        !TextUtils.isEmpty(jobTitle) ? jobTitle : "Job Inquiry",
                        new ConversationHelper.OnConversationReadyCallback() {
                            @Override
                            public void onReady(String conversationId) {
                                if (isFinishing() || isDestroyed()) return;
                                if (sheet.isShowing()) {
                                    sheet.dismiss();
                                }
                                Intent chatIntent = new Intent(NotificationsActivity.this, ChatActivity.class);
                                chatIntent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
                                chatIntent.putExtra(ChatActivity.EXTRA_CHAT_TITLE,
                                        employerDisplay + (!TextUtils.isEmpty(jobTitle) ? " · " + jobTitle : ""));
                                startActivity(chatIntent);
                            }

                            @Override
                            public void onError(Exception e) {
                                if (isFinishing() || isDestroyed()) return;
                                btnMessage.setEnabled(true);
                                SnackbarHelper.show(binding.getRoot(), "Could not open conversation.");
                            }
                        });
            });
            actions.addView(btnMessage);
        }

        root.addView(actions);

        if (!TextUtils.isEmpty(employerId)
                && (TextUtils.isEmpty(businessName) || (!isVerified && TextUtils.isEmpty(location)))) {
            FirestoreHelper.getInstance().employerDoc(employerId).get()
                    .addOnSuccessListener(doc -> {
                        if (isFinishing() || isDestroyed() || !sheet.isShowing()) return;
                        Employer employer = FirestoreHelper.safeToObject(doc, Employer.class);
                        if (employer == null) return;
                        String display = formatEmployerDisplay(
                                !TextUtils.isEmpty(businessName) ? businessName : employer.getEffectiveCompanyName(),
                                !TextUtils.isEmpty(contactPersonName) ? contactPersonName : employer.contactPersonName,
                                !TextUtils.isEmpty(contactPersonRole) ? contactPersonRole : employer.contactPersonRole);
                        if (!TextUtils.isEmpty(display)) {
                            tvBusiness.setText(display);
                            tvBusiness.setVisibility(View.VISIBLE);
                        }
                        if (employer.isVerified && !TextUtils.isEmpty(employer.getDisplayAddress())) {
                            tvAddress.setText(employer.getDisplayAddress());
                            tvAddress.setVisibility(View.VISIBLE);
                        }
                    });
        }

        sheet.setContentView(root);
        sheet.show();
    }

    @NonNull
    private String formatEmployerDisplay(
            @Nullable String businessName,
            @Nullable String contactName,
            @Nullable String contactRole) {
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(businessName)) {
            sb.append(businessName.trim());
        }
        if (!TextUtils.isEmpty(contactName)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(contactName.trim());
            if (!TextUtils.isEmpty(contactRole)) {
                sb.append(" (").append(contactRole.trim()).append(")");
            }
        }
        return sb.toString();
    }

    @NonNull
    private String buildDetailSentence(
            @Nullable String body,
            @Nullable String stage,
            @Nullable String interviewDate,
            @Nullable String reason) {
        if (!TextUtils.isEmpty(body)) {
            if (!TextUtils.isEmpty(interviewDate) && !body.contains(interviewDate)) {
                return body + "\nInterview: " + interviewDate;
            }
            return body;
        }
        if (TextUtils.isEmpty(stage)) {
            return "Application status updated.";
        }
        String label = AppConstants.getStudentStatusLabel(stage);
        String base = "Current status: " + label + ".";
        if (!TextUtils.isEmpty(interviewDate)) {
            base += "\nInterview: " + interviewDate;
        }
        if (!TextUtils.isEmpty(reason)) {
            base += "\nReason: " + reason;
        }
        return base;
    }

    private void markAllRead() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .whereEqualTo("read", false)
                .get()
                .addOnSuccessListener(query -> {
                    if (isFinishing() || isDestroyed()) return;
                    com.google.firebase.firestore.WriteBatch batch =
                            FirestoreHelper.getInstance().getDb().batch();
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        batch.update(doc.getReference(), "read", true);
                    }
                    batch.commit().addOnSuccessListener(v -> {
                        if (isFinishing() || isDestroyed()) return;
                        for (Notification notification : allNotifications) {
                            notification.read = true;
                        }
                        updateUnreadBadge();
                        applyFilter();
                        SnackbarHelper.show(binding.getRoot(), "All notifications marked as read.");
                    });
                });
    }
}
