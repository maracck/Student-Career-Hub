package com.example.studentcareerhub.ui.chat;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentChatListBinding;
import com.example.studentcareerhub.ui.adapter.ConversationAdapter;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

public class ChatListFragment extends Fragment implements ConversationAdapter.OnConversationClickListener {

    private FragmentChatListBinding binding;
    private ConversationAdapter adapter;
    private ListenerRegistration listenerRegistration;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentChatListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        adapter = new ConversationAdapter(this);
        binding.rvConversations.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvConversations.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(() -> {
            if (listenerRegistration != null) {
                listenerRegistration.remove();
            }
            listenToConversations();
        });

        listenToConversations();
    }

    private void listenToConversations() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        binding.progressBar.setVisibility(View.VISIBLE);

        listenerRegistration = FirestoreHelper.getInstance().conversationsCol()
                .whereArrayContains("participants", uid)
                .orderBy("lastTimestamp", Query.Direction.DESCENDING)
                .addSnapshotListener((snapshots, e) -> {
                    if (binding == null || !isAdded()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);

                    if (e != null || snapshots == null) {
                        Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    List<Conversation> conversations = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Conversation conv = doc.toObject(Conversation.class);
                        if (conv != null) {
                            conv.conversationId = doc.getId();
                            conversations.add(conv);
                        }
                    }

                    adapter.setConversations(conversations, uid);
                    boolean isEmpty = conversations.isEmpty();
                    binding.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvConversations.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                });
    }

    @Override
    public void onConversationClick(Conversation conversation) {
        if (!isAdded() || conversation == null || conversation.conversationId == null) return;
        Intent intent = new Intent(requireContext(), ChatActivity.class);
        intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.conversationId);
        // Pass the other party's name as the chat title
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        String otherName = conversation.getOtherPartyName(uid);
        intent.putExtra(ChatActivity.EXTRA_CHAT_TITLE,
                (otherName != null ? otherName : "Chat") +
                        (conversation.jobTitle != null ? " · " + conversation.jobTitle : ""));
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (listenerRegistration != null) {
            listenerRegistration.remove();
            listenerRegistration = null;
        }
        binding = null;
    }
}
