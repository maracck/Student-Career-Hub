package com.example.studentcareerhub.ui.chat;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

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
import com.example.studentcareerhub.ui.employer.StudentProfileViewActivity;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChatActivity extends AppCompatActivity {

    public static final String EXTRA_CONVERSATION_ID = "extra_conversation_id";
    public static final String EXTRA_CHAT_TITLE = "extra_chat_title";

    private ActivityChatBinding binding;
    private MessageAdapter adapter;
    private ListenerRegistration messageListener;

    private String conversationId;
    private String currentUid;
    private String senderName;
    private String otherUid;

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
        currentUid = FirestoreHelper.getInstance().getCurrentUid();

        if (conversationId == null || currentUid == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Load sender display name
        FirestoreHelper.getInstance().userDoc(currentUid).get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists() && doc.getString("name") != null) {
                        senderName = doc.getString("name");
                    }
                });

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
        loadOtherParticipantInfo();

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

        listenToMessages();
    }

    private void loadOtherParticipantInfo() {
        FirestoreHelper.getInstance().conversationsCol().document(conversationId).get()
                .addOnSuccessListener(doc -> {
                    Conversation conv = doc.toObject(Conversation.class);
                    if (conv == null || conv.participants == null) return;
                    for (String uid : conv.participants) {
                        if (!currentUid.equals(uid)) {
                            otherUid = uid;
                            break;
                        }
                    }
                    if (otherUid == null) return;

                    if (binding.tvChatTitle.getText() == null || binding.tvChatTitle.getText().toString().trim().isEmpty()) {
                        String name = conv.getOtherPartyName(currentUid);
                        if (name != null && !name.trim().isEmpty()) {
                            binding.tvChatTitle.setText(name.trim());
                        }
                    }
                    if (!TextUtils.isEmpty(conv.jobTitle) && binding.tvChatSubtitle.getVisibility() != View.VISIBLE) {
                        binding.tvChatSubtitle.setText(conv.jobTitle);
                        binding.tvChatSubtitle.setVisibility(View.VISIBLE);
                    }

                    FirestoreHelper.getInstance().userDoc(otherUid).get()
                            .addOnSuccessListener(userDoc -> {
                                String photoBase64 = userDoc.getString("photoBase64");
                                String photoUrl = userDoc.getString("photoUrl");
                                String role = userDoc.getString("role");
                                if (!TextUtils.isEmpty(photoBase64) || !TextUtils.isEmpty(photoUrl)) {
                                    AvatarLoader.load(binding.ivChatAvatar, photoBase64, photoUrl);
                                }
                                if (AppConstants.ROLE_EMPLOYER.equals(role)) {
                                    FirestoreHelper.getInstance().employerDoc(otherUid).get()
                                            .addOnSuccessListener(empDoc -> {
                                                Employer emp = empDoc.toObject(Employer.class);
                                                if (emp == null) return;
                                                if (TextUtils.isEmpty(photoBase64) && TextUtils.isEmpty(photoUrl)) {
                                                    AvatarLoader.load(binding.ivChatAvatar, emp.photoBase64, emp.logoUrl);
                                                }
                                                StringBuilder header = new StringBuilder();
                                                if (!TextUtils.isEmpty(emp.businessName)) {
                                                    header.append(emp.businessName.trim());
                                                }
                                                if (!TextUtils.isEmpty(emp.contactPersonName)) {
                                                    if (header.length() > 0) header.append(" · ");
                                                    header.append(emp.contactPersonName.trim());
                                                    if (!TextUtils.isEmpty(emp.contactPersonRole)) {
                                                        header.append(" (").append(emp.contactPersonRole.trim()).append(")");
                                                    }
                                                }
                                                if (header.length() > 0) {
                                                    binding.tvChatTitle.setText(header.toString());
                                                }
                                            });
                                }
                            });
                });
    }

    private void peekOtherProfile() {
        if (TextUtils.isEmpty(otherUid)) {
            SnackbarHelper.show(binding.getRoot(), "Profile still loading...");
            return;
        }
        FirestoreHelper.getInstance().userDoc(otherUid).get()
                .addOnSuccessListener(userDoc -> {
                    String role = userDoc.getString("role");
                    if (AppConstants.ROLE_STUDENT.equals(role)) {
                        Intent intent = new Intent(this, StudentProfileViewActivity.class);
                        intent.putExtra(StudentProfileViewActivity.EXTRA_STUDENT_ID, otherUid);
                        startActivity(intent);
                    } else {
                        FirestoreHelper.getInstance().employerDoc(otherUid).get()
                                .addOnSuccessListener(empDoc -> {
                                    Employer emp = empDoc.toObject(Employer.class);
                                    String name = emp != null && !TextUtils.isEmpty(emp.businessName)
                                            ? emp.businessName : binding.tvChatTitle.getText().toString();
                                    String verified = emp != null && emp.isVerified ? "Verified Employer" : "Unverified Employer";
                                    String address = emp != null && !TextUtils.isEmpty(emp.address) ? emp.address : "No address listed";
                                    String phone = emp != null && !TextUtils.isEmpty(emp.contactNumber) ? emp.contactNumber : "No contact number";
                                    new MaterialAlertDialogBuilder(this)
                                            .setTitle(name)
                                            .setMessage(verified + "\n\nAddress: " + address + "\nContact: " + phone)
                                            .setPositiveButton("Close", null)
                                            .show();
                                });
                    }
                })
                .addOnFailureListener(e -> SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic)));
    }

    private void listenToMessages() {
        messageListener = FirestoreHelper.getInstance().messagesCol(conversationId)
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener((snapshots, e) -> {
                    if (e != null || snapshots == null) return;

                    List<Message> messages = new ArrayList<>();
                    List<String> unreadIds = new ArrayList<>();

                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Message msg = doc.toObject(Message.class);
                        if (msg != null) {
                            msg.messageId = doc.getId();
                            messages.add(msg);
                            if (!msg.read && !currentUid.equals(msg.senderId)) {
                                unreadIds.add(doc.getId());
                            }
                        }
                    }

                    adapter.setMessages(messages, currentUid);
                    binding.tvEmptyChat.setVisibility(messages.isEmpty() ? View.VISIBLE : View.GONE);
                    if (!messages.isEmpty()) {
                        binding.rvMessages.smoothScrollToPosition(messages.size() - 1);
                    }

                    // Mark unread messages as read
                    if (!unreadIds.isEmpty()) {
                        WriteBatch batch = FirestoreHelper.getInstance().getDb().batch();
                        for (String id : unreadIds) {
                            batch.update(FirestoreHelper.getInstance().messagesCol(conversationId).document(id),
                                    "read", true);
                        }
                        batch.commit();
                    }
                });
    }

    private void sendMessage() {
        String text = binding.etMessage.getText() != null
                ? binding.etMessage.getText().toString().trim() : "";
        if (TextUtils.isEmpty(text)) return;

        binding.etMessage.setText("");
        binding.btnSend.setEnabled(false);

        Map<String, Object> msg = new HashMap<>();
        msg.put("senderId", currentUid);
        msg.put("senderName", senderName != null ? senderName : "");
        msg.put("text", text);
        msg.put("read", false);
        msg.put("timestamp", new Date());

        FirestoreHelper.getInstance().messagesCol(conversationId)
                .add(msg)
                .addOnSuccessListener(ref -> {
                    // Update conversation's lastMessage and lastTimestamp
                    Map<String, Object> convoUpdate = new HashMap<>();
                    convoUpdate.put("lastMessage", text);
                    convoUpdate.put("lastTimestamp", new Date());
                    FirestoreHelper.getInstance().conversationsCol()
                            .document(conversationId)
                            .update(convoUpdate);
                    binding.btnSend.setEnabled(true);
                })
                .addOnFailureListener(e -> {
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                    binding.btnSend.setEnabled(true);
                });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (messageListener != null) {
            messageListener.remove();
        }
    }
}
