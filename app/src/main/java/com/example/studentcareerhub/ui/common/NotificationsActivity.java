package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import com.example.studentcareerhub.ui.student.JobDetailActivity;
import com.example.studentcareerhub.util.ConversationHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public class NotificationsActivity extends AppCompatActivity {

    private ActivityNotificationsBinding binding;
    private NotificationAdapter adapter;
    private final List<Notification> notifications = new ArrayList<>();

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

        loadNotifications();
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
                .limit(50)
                .get()
                .addOnSuccessListener(query -> {
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    notifications.clear();
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        Notification notif = doc.toObject(Notification.class);
                        if (notif != null) notifications.add(notif);
                    }
                    notifications.sort((a, b) -> {
                        if (a.createdAt == null && b.createdAt == null) return 0;
                        if (a.createdAt == null) return 1;
                        if (b.createdAt == null) return -1;
                        return b.createdAt.compareTo(a.createdAt);
                    });
                    adapter.setNotifications(notifications);
                    boolean isEmpty = notifications.isEmpty();
                    binding.layoutEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvNotifications.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);
                    binding.rvNotifications.setVisibility(View.GONE);
                    binding.layoutEmpty.setVisibility(View.GONE);
                    binding.layoutError.setVisibility(View.VISIBLE);
                });
    }

    private void onNotificationClicked(Notification notif, int position) {
        if (!notif.read && !TextUtils.isEmpty(notif.notificationId)) {
            notif.read = true;
            adapter.notifyItemChanged(position);
            FirestoreHelper.getInstance().notificationsCol()
                    .document(notif.notificationId)
                    .update("read", true);
        }
        showNotificationDetailSheet(notif);
    }

    private void showNotificationDetailSheet(Notification notif) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        int smallGap = (int) (6 * getResources().getDisplayMetrics().density);
        int medGap = (int) (14 * getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        String jobTitle = notif.getDataString("jobTitle");
        String businessName = notif.getDataString("businessName");
        String contactPersonName = notif.getDataString("contactPersonName");
        String contactPersonRole = notif.getDataString("contactPersonRole");
        String stage = notif.getDataString("stage");
        if (TextUtils.isEmpty(stage)) stage = notif.getDataString("status");
        String interviewDate = notif.getDataString("interviewDate");
        String jobId = notif.getDataString("jobId");
        String employerId = notif.getDataString("employerId");
        String location = notif.getDataString("location");
        String address = notif.getDataString("address");
        boolean isVerified = notif.getDataBoolean("isVerified");

        TextView tvTitle = new TextView(this);
        tvTitle.setText(!TextUtils.isEmpty(jobTitle) ? jobTitle
                : (!TextUtils.isEmpty(notif.title) ? notif.title : "Notification"));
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
        tvStage.setText(buildStageSentence(stage, interviewDate, notif.body));
        root.addView(tvStage);

        TextView tvTime = new TextView(this);
        tvTime.setTextSize(12);
        tvTime.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        timeLp.topMargin = smallGap;
        tvTime.setLayoutParams(timeLp);
        tvTime.setText(notif.createdAt != null ? DateUtil.getRelativeTime(notif.createdAt) : "");
        root.addView(tvTime);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = medGap;
        actions.setLayoutParams(actLp);

        MaterialButton btnViewJob = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnViewJob.setText("View job");
        btnViewJob.setVisibility(!TextUtils.isEmpty(jobId) ? View.VISIBLE : View.GONE);
        btnViewJob.setOnClickListener(v -> {
            sheet.dismiss();
            Intent intent = new Intent(this, JobDetailActivity.class);
            intent.putExtra(JobDetailActivity.EXTRA_JOB_ID, jobId);
            startActivity(intent);
        });
        actions.addView(btnViewJob);

        MaterialButton btnMessage = new MaterialButton(this);
        btnMessage.setText("Message employer");
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.setMarginStart(smallGap * 2);
        btnMessage.setLayoutParams(msgLp);
        btnMessage.setVisibility(!TextUtils.isEmpty(employerId) ? View.VISIBLE : View.GONE);
        btnMessage.setOnClickListener(v -> {
            String studentUid = FirestoreHelper.getInstance().getCurrentUid();
            if (studentUid == null) return;
            btnMessage.setEnabled(false);
            String employerDisplay = tvBusiness.getText() != null && tvBusiness.getText().length() > 0
                    ? tvBusiness.getText().toString() : "Employer";
            ConversationHelper.getOrCreateConversation(
                    studentUid,
                    "Student",
                    employerId,
                    employerDisplay,
                    !TextUtils.isEmpty(jobId) ? jobId : "general",
                    !TextUtils.isEmpty(jobTitle) ? jobTitle : "Job Inquiry",
                    new ConversationHelper.OnConversationReadyCallback() {
                        @Override
                        public void onReady(String conversationId) {
                            sheet.dismiss();
                            Intent chatIntent = new Intent(NotificationsActivity.this, ChatActivity.class);
                            chatIntent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
                            chatIntent.putExtra(ChatActivity.EXTRA_CHAT_TITLE,
                                    employerDisplay + (!TextUtils.isEmpty(jobTitle) ? " · " + jobTitle : ""));
                            startActivity(chatIntent);
                        }

                        @Override
                        public void onError(Exception e) {
                            btnMessage.setEnabled(true);
                            SnackbarHelper.show(binding.getRoot(), "Could not open conversation.");
                        }
                    }
            );
        });
        actions.addView(btnMessage);
        root.addView(actions);

        // Fallback to /employers/{employerId} for older notifications missing business/verification info
        if (!TextUtils.isEmpty(employerId)
                && (TextUtils.isEmpty(businessName) || (!isVerified && TextUtils.isEmpty(location)))) {
            FirestoreHelper.getInstance().employerDoc(employerId).get()
                    .addOnSuccessListener(doc -> {
                        Employer emp = doc.toObject(Employer.class);
                        if (emp == null) return;
                        String display = formatEmployerDisplay(
                                !TextUtils.isEmpty(businessName) ? businessName : emp.businessName,
                                !TextUtils.isEmpty(contactPersonName) ? contactPersonName : emp.contactPersonName,
                                !TextUtils.isEmpty(contactPersonRole) ? contactPersonRole : emp.contactPersonRole);
                        if (!TextUtils.isEmpty(display)) {
                            tvBusiness.setText(display);
                            tvBusiness.setVisibility(View.VISIBLE);
                        }
                        if (emp.isVerified && !TextUtils.isEmpty(emp.address)) {
                            tvAddress.setText(emp.address);
                            tvAddress.setVisibility(View.VISIBLE);
                        }
                    });
        }

        sheet.setContentView(root);
        sheet.show();
    }

    private String formatEmployerDisplay(String businessName, String contactName, String contactRole) {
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

    private String buildStageSentence(String stage, String interviewDate, String fallbackBody) {
        if (TextUtils.isEmpty(stage)) {
            return !TextUtils.isEmpty(fallbackBody) ? fallbackBody : "Application status updated.";
        }
        switch (stage.toUpperCase()) {
            case AppConstants.STATUS_VIEWED:
                return "Your application has been viewed by the employer.";
            case AppConstants.STATUS_ACCEPTED:
                if (!TextUtils.isEmpty(interviewDate)) {
                    return "You have been invited for an interview on " + interviewDate + ".";
                }
                return "You have been invited for an interview.";
            case AppConstants.STATUS_HIRED:
                return "Congratulations! You have been hired for this position.";
            case AppConstants.STATUS_REJECTED:
                return "Your application was not selected for this role.";
            case AppConstants.STATUS_PENDING:
                return "Your application is pending review.";
            default:
                return !TextUtils.isEmpty(fallbackBody) ? fallbackBody : "Status: " + stage;
        }
    }

    private void markAllRead() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .whereEqualTo("read", false)
                .get()
                .addOnSuccessListener(query -> {
                    com.google.firebase.firestore.WriteBatch batch =
                            FirestoreHelper.getInstance().getDb().batch();
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        batch.update(doc.getReference(), "read", true);
                    }
                    batch.commit().addOnSuccessListener(v -> {
                        for (Notification n : notifications) n.read = true;
                        adapter.setNotifications(notifications);
                        SnackbarHelper.show(binding.getRoot(), "All notifications marked as read.");
                    });
                });
    }
}
