package com.example.studentcareerhub.ui.chat;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Message;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityChatBinding;
import com.example.studentcareerhub.ui.adapter.MessageAdapter;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.example.studentcareerhub.ui.employer.StudentProfileViewActivity;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.ChatSafetyHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Existing in-app chat screen extended for Track F:
 * - Verified-email gate before sending messages
 * - Fixed top safety banner & fee-keyword warning flag
 * - "Report this conversation" button opening {@link ReportFormActivity}
 * - Participant access check and no edit/delete actions in UI
 */
public class ChatActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_CHAT_TITLE = "extra_chat_title";
    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    private ActivityChatBinding binding;
    private MessageAdapter adapter;
    private ListenerRegistration messageListener;

    private String conversationId;
    private String applicationId;
    private String currentUid;
    private String currentUserRole;
    private String senderName;
    private String otherUid;
    @Nullable private Message pendingFlaggedReceivedMessage;
    private final Set<String> alertedWarningMessageIds = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        String chatTitle = getIntent().getStringExtra(EXTRA_CHAT_TITLE);
        applicationId = getIntent().getStringExtra(EXTRA_APPLICATION_ID);
        currentUid = FirestoreHelper.getInstance().getCurrentUid();

        if (conversationId == null || currentUid == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.tvSafetyBanner.setText(ChatSafetyHelper.FEE_SAFETY_BANNER_TEXT);
        binding.btnBannerReport.setOnClickListener(v -> openConversationReport());
        binding.btnReportConversation.setOnClickListener(v -> openConversationReport());
        binding.btnVerifyEmailInline.setOnClickListener(
                v -> EmailVerificationActivity.start(this, currentUserRole, true));

        if (chatTitle != null && chatTitle.contains(" · ")) {
            String[] parts = chatTitle.split(" · ", 2);
            binding.tvChatTitle.setText(parts[0].trim());
            binding.tvChatSubtitle.setText(parts[1].trim());
            binding.tvChatSubtitle.setVisibility(View.VISIBLE);
        } else {
            binding.tvChatTitle.setText(chatTitle != null ? chatTitle : getString(R.string.messages));
            binding.tvChatSubtitle.setVisibility(View.GONE);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnPeekProfile.setOnClickListener(v -> peekOtherProfile());

        adapter = new MessageAdapter();
        binding.rvMessages.setLayoutManager(new LinearLayoutManager(this));
        binding.rvMessages.setAdapter(adapter);

        binding.btnSend.setOnClickListener(v -> sendMessage());
        binding.etMessage.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });

        resolveUserRoleAndLoadChat();
    }

    public static boolean canOpenDirectChat(
            @Nullable String userRole,
            @Nullable String currentUid,
            @Nullable List<String> participants) {
        if (AppConstants.ROLE_ADMIN.equals(userRole)) {
            return false;
        }
        if (currentUid == null || currentUid.trim().isEmpty() || participants == null) {
            return false;
        }
        return participants.contains(currentUid);
    }

    private void resolveUserRoleAndLoadChat() {
        FirestoreHelper.getInstance().userDoc(currentUid).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (doc.exists()) {
                        if (doc.getString("name") != null) {
                            senderName = doc.getString("name");
                        }
                        currentUserRole = doc.getString("role");
                    }
                    if (AppConstants.ROLE_ADMIN.equals(currentUserRole)) {
                        Toast.makeText(
                                this,
                                "Admins can only view conversations through the Report Review flow.",
                                Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    loadConversationAndParticipantInfo();
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Could not verify account role.", Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateEmailVerificationNotice();
        if (!EmailVerificationHelper.isEmailVerified()) {
            EmailVerificationHelper.reloadAndRefreshToken(
                    this,
                    currentUserRole,
                    new EmailVerificationHelper.VerificationCallback() {
                        @Override
                        public void onVerified() {
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            updateEmailVerificationNotice();
                            binding.btnSend.setEnabled(true);
                            binding.etMessage.setEnabled(true);
                        }

                        @Override
                        public void onNotVerified() {}

                        @Override
                        public void onError(@NonNull Exception exception) {}
                    });
        }
    }

    private void updateEmailVerificationNotice() {
        boolean verified = EmailVerificationHelper.isEmailVerified();
        binding.layoutVerifyEmailNotice.setVisibility(verified ? View.GONE : View.VISIBLE);
        binding.btnSend.setEnabled(verified);
        binding.etMessage.setEnabled(verified);
    }

    private void openConversationReport() {
        if (TextUtils.isEmpty(conversationId)) return;
        ReportFormActivity.start(
                this,
                AppConstants.REPORT_TARGET_CONVERSATION,
                conversationId,
                conversationId);
    }

    private void loadConversationAndParticipantInfo() {
        FirestoreHelper.getInstance().conversationsCol().document(conversationId).get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!doc.exists()) {
                        Toast.makeText(this, "Conversation not found.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    Conversation conversation = FirestoreHelper.safeToObject(doc, Conversation.class);
                    if (conversation == null
                            || !canOpenDirectChat(currentUserRole, currentUid, conversation.participants)) {
                        Toast.makeText(this, "Only conversation participants can read this chat.", Toast.LENGTH_LONG).show();
                        finish();
                        return;
                    }
                    listenToMessages();

                    if (!TextUtils.isEmpty(applicationId) && TextUtils.isEmpty(conversation.applicationId)) {
                        FirestoreHelper.getInstance().conversationsCol()
                                .document(conversationId)
                                .update("applicationId", applicationId);
                    }

                    for (String uid : conversation.participants) {
                        if (!currentUid.equals(uid)) {
                            otherUid = uid;
                            break;
                        }
                    }
                    if (otherUid == null) return;

                    if (binding.tvChatTitle.getText() == null
                            || binding.tvChatTitle.getText().toString().trim().isEmpty()) {
                        String name = conversation.getOtherPartyName(currentUid);
                        if (name != null && !name.trim().isEmpty()) {
                            binding.tvChatTitle.setText(name.trim());
                        }
                    }
                    if (!TextUtils.isEmpty(conversation.jobTitle)
                            && binding.tvChatSubtitle.getVisibility() != View.VISIBLE) {
                        binding.tvChatSubtitle.setText(conversation.jobTitle);
                        binding.tvChatSubtitle.setVisibility(View.VISIBLE);
                    }

                    FirestoreHelper.getInstance().userDoc(otherUid).get()
                            .addOnSuccessListener(userDoc -> {
                                if (isFinishing() || isDestroyed()) return;
                                String photoBase64 = userDoc.getString("photoBase64");
                                String photoUrl = userDoc.getString("photoUrl");
                                String role = userDoc.getString("role");
                                if (!TextUtils.isEmpty(photoBase64) || !TextUtils.isEmpty(photoUrl)) {
                                    AvatarLoader.load(binding.ivChatAvatar, photoBase64, photoUrl);
                                }
                                if (AppConstants.ROLE_EMPLOYER.equals(role)) {
                                    FirestoreHelper.getInstance().employerDoc(otherUid).get()
                                            .addOnSuccessListener(empDoc -> {
                                                if (isFinishing() || isDestroyed()) return;
                                                Employer employer = FirestoreHelper.safeToObject(empDoc, Employer.class);
                                                if (employer == null) return;
                                                if (TextUtils.isEmpty(photoBase64) && TextUtils.isEmpty(photoUrl)) {
                                                    AvatarLoader.load(binding.ivChatAvatar,
                                                            employer.photoBase64, employer.logoUrl);
                                                }
                                                StringBuilder header = new StringBuilder();
                                                if (!TextUtils.isEmpty(employer.businessName)) {
                                                    header.append(employer.businessName.trim());
                                                }
                                                if (!TextUtils.isEmpty(employer.contactPersonName)) {
                                                    if (header.length() > 0) header.append(" · ");
                                                    header.append(employer.contactPersonName.trim());
                                                    if (!TextUtils.isEmpty(employer.contactPersonRole)) {
                                                        header.append(" (")
                                                                .append(employer.contactPersonRole.trim())
                                                                .append(")");
                                                    }
                                                }
                                                if (header.length() > 0) {
                                                    binding.tvChatTitle.setText(header.toString());
                                                }
                                            });
                                }
                            });
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this,
                            "You do not have permission to view this conversation.",
                            Toast.LENGTH_LONG).show();
                    finish();
                });
    }

    private void peekOtherProfile() {
        if (TextUtils.isEmpty(otherUid)) {
            SnackbarHelper.show(binding.getRoot(), "Profile still loading...");
            return;
        }
        FirestoreHelper.getInstance().userDoc(otherUid).get()
                .addOnSuccessListener(userDoc -> {
                    if (isFinishing() || isDestroyed()) return;
                    String role = userDoc.getString("role");
                    if (AppConstants.ROLE_STUDENT.equals(role)) {
                        Intent intent = new Intent(this, StudentProfileViewActivity.class);
                        intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, otherUid);
                        startActivity(intent);
                    } else {
                        FirestoreHelper.getInstance().employerDoc(otherUid).get()
                                .addOnSuccessListener(empDoc -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    Employer employer = FirestoreHelper.safeToObject(empDoc, Employer.class);
                                    String name = employer != null && !TextUtils.isEmpty(employer.businessName)
                                            ? employer.businessName : binding.tvChatTitle.getText().toString();
                                    String verified = employer != null && employer.isVerified
                                            ? "Verified Employer" : "Unverified Employer";
                                    String address = employer != null && !TextUtils.isEmpty(employer.address)
                                            ? employer.address : "No address listed";
                                    String phone = employer != null && !TextUtils.isEmpty(employer.contactNumber)
                                            ? employer.contactNumber : "No contact number";
                                    new MaterialAlertDialogBuilder(this)
                                            .setTitle(name)
                                            .setMessage(verified + "\n\nAddress: " + address + "\nContact: " + phone)
                                            .setPositiveButton("Close", null)
                                            .show();
                                });
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void listenToMessages() {
        messageListener = FirestoreHelper.getInstance().messagesCol(conversationId)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshots, e) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (e != null) {
                        if (e.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            Toast.makeText(this,
                                    "Only conversation participants can read these messages.",
                                    Toast.LENGTH_LONG).show();
                            finish();
                        }
                        return;
                    }
                    if (snapshots == null) return;

                    List<Message> messages = new ArrayList<>();
                    Message latestFlaggedReceived = null;

                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Message message = FirestoreHelper.safeToObject(doc, Message.class);
                        if (message != null) {
                            message.messageId = doc.getId();
                            messages.add(message);
                            boolean flagged = message.warningFlagged
                                    || ChatSafetyHelper.containsFeeWarningKeyword(message.text);
                            if (flagged
                                    && !currentUid.equals(message.senderId)
                                    && !alertedWarningMessageIds.contains(message.messageId)) {
                                latestFlaggedReceived = message;
                            }
                        }
                    }

                    adapter.setMessages(messages, currentUid);
                    binding.tvEmptyChat.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
                    if (!messages.isEmpty()) {
                        binding.rvMessages.smoothScrollToPosition(messages.size() - 1);
                    }

                    if (latestFlaggedReceived != null) {
                        if (AppConstants.ROLE_STUDENT.equals(currentUserRole)) {
                            alertedWarningMessageIds.add(latestFlaggedReceived.messageId);
                            showStudentFeeWarningDialog(
                                    ChatSafetyHelper.findMatchedKeywords(latestFlaggedReceived.text));
                        } else if (currentUserRole == null) {
                            pendingFlaggedReceivedMessage = latestFlaggedReceived;
                        }
                    }
                });
    }

    private void sendMessage() {
        String messageText = binding.etMessage.getText() != null
                ? binding.etMessage.getText().toString().trim() : "";
        if (TextUtils.isEmpty(messageText)) return;

        if (!EmailVerificationHelper.requireVerifiedEmail(this, "send messages")) {
            return;
        }

        List<String> matchedKeywords = ChatSafetyHelper.findMatchedKeywords(messageText);
        boolean warningFlagged = !matchedKeywords.isEmpty();

        binding.etMessage.setText("");
        binding.btnSend.setEnabled(false);

        Date now = new Date();
        Map<String, Object> messagePayload = new HashMap<>();
        messagePayload.put("senderId", currentUid);
        messagePayload.put("senderName", senderName != null ? senderName : "");
        messagePayload.put("text", messageText);
        messagePayload.put("read", false);
        messagePayload.put("warningFlagged", warningFlagged);
        messagePayload.put("timestamp", now);

        FirestoreHelper.getInstance().messagesCol(conversationId)
                .add(messagePayload)
                .addOnSuccessListener(ref -> {
                    Map<String, Object> convoUpdate = new HashMap<>();
                    convoUpdate.put("lastMessage", messageText);
                    convoUpdate.put("lastTimestamp", now);
                    FirestoreHelper.getInstance().conversationsCol()
                            .document(conversationId)
                            .update(convoUpdate);
                    if (isFinishing() || isDestroyed()) return;
                    binding.btnSend.setEnabled(true);

                    if (warningFlagged) {
                        alertedWarningMessageIds.add(ref.getId());
                        AuditLogger.log(
                                currentUid,
                                currentUserRole,
                                ChatSafetyHelper.AUDIT_MESSAGE_WARNING_FLAGGED,
                                AppConstants.REPORT_TARGET_CONVERSATION,
                                conversationId,
                                "Fee warning keyword(s) detected: " + String.join(", ", matchedKeywords));
                        if (AppConstants.ROLE_STUDENT.equals(currentUserRole)) {
                            showStudentFeeWarningDialog(matchedKeywords);
                        } else {
                            SnackbarHelper.showLong(binding.getRoot(),
                                    "Reminder: Requesting deposits, registration fees, or advance payments is prohibited.");
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.etMessage.setText(messageText);
                    binding.btnSend.setEnabled(true);
                    String detail = e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic);
                    SnackbarHelper.showLong(binding.getRoot(), "Failed to send message: " + detail);
                });
    }

    private void showStudentFeeWarningDialog(List<String> matchedKeywords) {
        if (isFinishing() || isDestroyed()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Safety Warning: Possible Fee Request")
                .setMessage(ChatSafetyHelper.buildStudentWarningMessage(matchedKeywords))
                .setNegativeButton("Dismiss", null)
                .setPositiveButton("Report Conversation", (dialog, which) -> openConversationReport())
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (messageListener != null) {
            messageListener.remove();
            messageListener = null;
        }
    }
}
