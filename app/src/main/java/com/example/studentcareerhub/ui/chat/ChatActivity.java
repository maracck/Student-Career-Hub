package com.example.studentcareerhub.ui.chat;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Message;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityChatBinding;
import com.example.studentcareerhub.ui.adapter.MessageAdapter;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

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

        binding.toolbar.setTitle(chatTitle != null ? chatTitle : getString(R.string.messages));
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new MessageAdapter();
        binding.rvMessages.setLayoutManager(new LinearLayoutManager(this));
        binding.rvMessages.setAdapter(adapter);

        binding.btnSend.setOnClickListener(v -> sendMessage());

        listenToMessages();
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
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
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
