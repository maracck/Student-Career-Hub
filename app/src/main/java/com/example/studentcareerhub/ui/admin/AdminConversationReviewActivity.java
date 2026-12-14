package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.model.Message;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityAdminConversationReviewBinding;
import com.example.studentcareerhub.ui.adapter.MessageAdapter;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * Strictly read-only conversation inspector for misconduct report investigations.
 * App policy: admins may open a conversation ONLY from an active report ({@code reportId} required).
 * Reuses existing {@link Conversation}, {@link Message}, and {@link MessageAdapter} without creating
 * a second chat system or mutating message read state (forbidden by {@code firestore.rules}).
 */
public class AdminConversationReviewActivity extends AppCompatActivity {

    public static final String EXTRA_REPORT_ID = "extra_report_id";
    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";

    private ActivityAdminConversationReviewBinding binding;
    private FirestoreHelper firestoreHelper;
    private MessageAdapter messageAdapter;
    private String reportId;
    private String conversationId;
    private final List<User> participants = new ArrayList<>();

    public static void start(
            @NonNull Context context,
            @NonNull String reportId,
            @NonNull String conversationId) {
        Intent intent = new Intent(context, AdminConversationReviewActivity.class);
        intent.putExtra(EXTRA_REPORT_ID, reportId);
        intent.putExtra(EXTRA_CONVERSATION_ID, conversationId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminConversationReviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Conversation Evidence");

        reportId = getIntent().getStringExtra(EXTRA_REPORT_ID);
        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (TextUtils.isEmpty(reportId) || TextUtils.isEmpty(conversationId)) {
            SnackbarHelper.show(binding.getRoot(),
                    "Policy: conversations can only be opened from a misconduct report.");
            finish();
            return;
        }

        firestoreHelper = FirestoreHelper.getInstance();
        binding.tvPolicyBanner.setText("Opened from Report #" + reportId + " • Read-Only Investigation View");

        messageAdapter = new MessageAdapter();
        binding.rvMessages.setLayoutManager(new LinearLayoutManager(this));
        binding.rvMessages.setAdapter(messageAdapter);

        binding.btnSuspendParticipant.setOnClickListener(v -> chooseParticipantToSuspend());

        verifyAdminAndReportThenLoad();
    }

    private void verifyAdminAndReportThenLoad() {
        String currentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUid)) {
            finish();
            return;
        }
        binding.progressBar.setVisibility(View.VISIBLE);
        Task<DocumentSnapshot> userTask = firestoreHelper.userDoc(currentUid).get();
        Task<DocumentSnapshot> reportTask = firestoreHelper.reportsCol().document(reportId).get();
        Tasks.whenAllComplete(userTask, reportTask)
                .addOnSuccessListener(tasks -> {
                    if (isFinishing() || isDestroyed()) return;
                    DocumentSnapshot userDoc = userTask.isSuccessful() ? userTask.getResult() : null;
                    DocumentSnapshot reportDoc = reportTask.isSuccessful() ? reportTask.getResult() : null;
                    String role = userDoc != null && userDoc.exists() ? userDoc.getString("role") : null;
                    boolean isReportLinked = reportDoc != null && reportDoc.exists()
                            && (conversationId.equals(reportDoc.getString("attachmentId"))
                            || conversationId.equals(reportDoc.getString("targetId")));
                    if (!AppConstants.ROLE_ADMIN.equals(role) || !isReportLinked) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(
                                binding.getRoot(),
                                "Policy: only admins investigating a linked report can view this conversation.");
                        finish();
                        return;
                    }
                    loadConversationAndMessages();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to verify report access.");
                    finish();
                });
    }

    private void loadConversationAndMessages() {
        binding.progressBar.setVisibility(View.VISIBLE);
        firestoreHelper.conversationsCol().document(conversationId).get()
                .addOnSuccessListener(convDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    Conversation conversation = convDoc.toObject(Conversation.class);
                    if (conversation == null) {
                        binding.progressBar.setVisibility(View.GONE);
                        SnackbarHelper.showLong(binding.getRoot(), "Conversation not found.");
                        return;
                    }
                    String perspectiveUid = (conversation.participants != null && !conversation.participants.isEmpty())
                            ? conversation.participants.get(0) : "";

                    String title = !TextUtils.isEmpty(conversation.jobTitle)
                            ? "Chat • " + conversation.jobTitle : "Conversation Evidence";
                    binding.toolbar.setTitle(title);

                    loadParticipants(conversation);
                    loadMessages(perspectiveUid);
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load conversation: " + e.getMessage());
                });
    }

    private void loadParticipants(@NonNull Conversation conversation) {
        if (conversation.participants == null || conversation.participants.isEmpty()) {
            binding.tvConversationParticipants.setText("Participants unavailable");
            return;
        }
        List<Task<DocumentSnapshot>> userTasks = new ArrayList<>();
        for (String uid : conversation.participants) {
            userTasks.add(firestoreHelper.userDoc(uid).get());
        }
        Tasks.whenAllSuccess(userTasks).addOnSuccessListener(results -> {
            if (isFinishing() || isDestroyed()) return;
            participants.clear();
            List<String> labels = new ArrayList<>();
            for (Object obj : results) {
                DocumentSnapshot doc = (DocumentSnapshot) obj;
                if (!doc.exists()) continue;
                User user = doc.toObject(User.class);
                if (user == null) continue;
                user.uid = doc.getId();
                if (!AppConstants.ROLE_ADMIN.equals(user.role)) {
                    participants.add(user);
                }
                labels.add((!TextUtils.isEmpty(user.name) ? user.name : user.uid)
                        + " (" + (!TextUtils.isEmpty(user.role) ? user.role : "USER") + ")");
            }
            binding.tvConversationParticipants.setText("Participants: " + String.join("  ↔  ", labels));
            binding.layoutModerationFooter.setVisibility(participants.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private void loadMessages(@NonNull String perspectiveUid) {
        firestoreHelper.messagesCol(conversationId)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    List<Message> messages = new ArrayList<>();
                    int flaggedCount = 0;
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Message message = doc.toObject(Message.class);
                        if (message != null) {
                            message.messageId = doc.getId();
                            if (message.warningFlagged) flaggedCount++;
                            messages.add(message);
                        }
                    }
                    messageAdapter.setMessages(messages, perspectiveUid);
                    binding.tvEmptyChat.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
                    if (flaggedCount > 0) {
                        binding.tvFlaggedWarning.setVisibility(View.VISIBLE);
                        binding.tvFlaggedWarning.setText(flaggedCount + " message(s) flagged with safety warnings.");
                    } else {
                        binding.tvFlaggedWarning.setVisibility(View.GONE);
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to load messages: " + e.getMessage());
                });
    }

    private void chooseParticipantToSuspend() {
        if (participants.isEmpty()) return;
        String[] labels = new String[participants.size()];
        for (int i = 0; i < participants.size(); i++) {
            User user = participants.get(i);
            String state = AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState)
                    ? " [Already Suspended]" : "";
            labels[i] = (!TextUtils.isEmpty(user.name) ? user.name : user.uid)
                    + " (" + user.role + ")" + state;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Suspend Participant")
                .setItems(labels, (dialog, which) -> {
                    User selected = participants.get(which);
                    if (AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(selected.accountState)) {
                        SnackbarHelper.show(binding.getRoot(), "This account is already suspended.");
                        return;
                    }
                    AdminAccountActionHelper.showSuspendDialog(this, selected, reportId, null);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
