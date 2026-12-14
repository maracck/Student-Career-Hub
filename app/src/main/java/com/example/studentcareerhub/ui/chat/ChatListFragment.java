package com.example.studentcareerhub.ui.chat;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentChatListBinding;
import com.example.studentcareerhub.ui.adapter.ConversationAdapter;
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.util.SkeletonHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.chip.Chip;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ChatListFragment extends Fragment implements ConversationAdapter.OnConversationClickListener {

    private static final String FILTER_ALL = "__ALL__";

    private FragmentChatListBinding binding;
    private ConversationAdapter adapter;
    private ListenerRegistration listenerRegistration;
    private final List<Conversation> allConversations = new ArrayList<>();
    private String selectedJobFilter = FILTER_ALL;
    private boolean isEmployer = false;
    private boolean hasLoadedOnce = false;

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

        isEmployer = getActivity() instanceof EmployerMainActivity;

        if (getActivity() instanceof com.example.studentcareerhub.ui.admin.AdminMainActivity) {
            binding.hsvJobFilters.setVisibility(View.GONE);
            binding.tvEmpty.setVisibility(View.VISIBLE);
            binding.rvConversations.setVisibility(View.GONE);
            return;
        }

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

        if (!hasLoadedOnce) {
            SkeletonHelper.show(binding.rvConversations, 4);
        } else {
            binding.progressBar.setVisibility(View.VISIBLE);
        }

        listenerRegistration = FirestoreHelper.getInstance().conversationsCol()
                .whereArrayContains("participants", uid)
                .addSnapshotListener((snapshots, e) -> {
                    if (binding == null || !isAdded()) return;
                    hasLoadedOnce = true;
                    SkeletonHelper.hide(binding.rvConversations);
                    binding.progressBar.setVisibility(View.GONE);
                    binding.swipeRefresh.setRefreshing(false);

                    if (e != null || snapshots == null) {
                        SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                        return;
                    }

                    allConversations.clear();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        Conversation conv = FirestoreHelper.safeToObject(doc, Conversation.class);
                        if (conv != null) {
                            conv.conversationId = doc.getId();
                            allConversations.add(conv);
                        }
                    }
                    Collections.sort(allConversations, (firstConversation, secondConversation) -> {
                        if (firstConversation.lastTimestamp == null && secondConversation.lastTimestamp == null) {
                            return 0;
                        }
                        if (firstConversation.lastTimestamp == null) {
                            return 1;
                        }
                        if (secondConversation.lastTimestamp == null) {
                            return -1;
                        }
                        return secondConversation.lastTimestamp.compareTo(firstConversation.lastTimestamp);
                    });

                    if (isEmployer) {
                        rebuildJobFilterChips();
                    } else {
                        binding.hsvJobFilters.setVisibility(View.GONE);
                    }
                    applyJobFilter(uid);
                });
    }

    private void rebuildJobFilterChips() {
        if (binding == null || !isAdded()) return;
        Map<String, String> jobMap = new LinkedHashMap<>();
        Map<String, Integer> jobCounts = new LinkedHashMap<>();
        for (Conversation conv : allConversations) {
            if (!TextUtils.isEmpty(conv.jobId)) {
                String label = !TextUtils.isEmpty(conv.jobTitle) ? conv.jobTitle : "Job";
                jobMap.putIfAbsent(conv.jobId, label);
                jobCounts.put(conv.jobId, jobCounts.getOrDefault(conv.jobId, 0) + 1);
            }
        }

        if (jobMap.isEmpty()) {
            binding.hsvJobFilters.setVisibility(View.GONE);
            selectedJobFilter = FILTER_ALL;
            return;
        }

        binding.hsvJobFilters.setVisibility(View.VISIBLE);
        binding.cgJobFilters.setOnCheckedStateChangeListener(null);
        binding.cgJobFilters.removeAllViews();

        if (!FILTER_ALL.equals(selectedJobFilter) && !jobMap.containsKey(selectedJobFilter)) {
            selectedJobFilter = FILTER_ALL;
        }

        Chip allChip = createFilterChip("All (" + allConversations.size() + ")", FILTER_ALL);
        allChip.setChecked(FILTER_ALL.equals(selectedJobFilter));
        binding.cgJobFilters.addView(allChip);

        for (Map.Entry<String, String> entry : jobMap.entrySet()) {
            int count = jobCounts.getOrDefault(entry.getKey(), 0);
            Chip chip = createFilterChip(entry.getValue() + " (" + count + ")", entry.getKey());
            chip.setChecked(entry.getKey().equals(selectedJobFilter));
            binding.cgJobFilters.addView(chip);
        }

        binding.cgJobFilters.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            Chip checked = group.findViewById(checkedIds.get(0));
            if (checked != null && checked.getTag() instanceof String) {
                selectedJobFilter = (String) checked.getTag();
                String uid = FirestoreHelper.getInstance().getCurrentUid();
                if (uid != null) {
                    applyJobFilter(uid);
                }
            }
        });
    }

    private Chip createFilterChip(String text, String tag) {
        Chip chip = new Chip(requireContext());
        chip.setId(View.generateViewId());
        chip.setText(text);
        chip.setTag(tag);
        chip.setCheckable(true);
        return chip;
    }

    private void applyJobFilter(String uid) {
        if (binding == null) return;
        List<Conversation> filtered = new ArrayList<>();
        for (Conversation conv : allConversations) {
            if (FILTER_ALL.equals(selectedJobFilter) || selectedJobFilter.equals(conv.jobId)) {
                filtered.add(conv);
            }
        }
        adapter.setConversations(filtered, uid, isEmployer);
        boolean isEmpty = filtered.isEmpty();
        binding.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        binding.rvConversations.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onConversationClick(Conversation conversation) {
        if (!isAdded() || conversation == null || conversation.conversationId == null) return;
        Intent intent = new Intent(requireContext(), ChatActivity.class);
        intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversation.conversationId);
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        String otherName = conversation.getOtherPartyName(uid);
        intent.putExtra(ChatActivity.EXTRA_CHAT_TITLE,
                (otherName != null ? otherName : "Chat") +
                        (conversation.jobTitle != null ? " · " + conversation.jobTitle : ""));
        if (!TextUtils.isEmpty(conversation.applicationId)) {
            intent.putExtra(ChatActivity.EXTRA_APPLICATION_ID, conversation.applicationId);
        }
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
