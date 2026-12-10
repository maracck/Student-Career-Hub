package com.example.studentcareerhub.ui.common;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Notification;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityNotificationsBinding;
import com.example.studentcareerhub.ui.adapter.NotificationAdapter;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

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

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_mark_all_read) {
                markAllRead();
                return true;
            }
            return false;
        });

        adapter = new NotificationAdapter();
        binding.rvNotifications.setLayoutManager(new LinearLayoutManager(this));
        binding.rvNotifications.setAdapter(adapter);
        binding.btnRetry.setOnClickListener(v -> loadNotifications());

        loadNotifications();
    }

    private void loadNotifications() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        binding.progressBar.setVisibility(View.VISIBLE);
        binding.layoutEmpty.setVisibility(View.GONE);
        binding.layoutError.setVisibility(View.GONE);

        FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .limit(50)
                .get()
                .addOnSuccessListener(query -> {
                    binding.progressBar.setVisibility(View.GONE);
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
                    binding.rvNotifications.setVisibility(View.GONE);
                    binding.layoutEmpty.setVisibility(View.GONE);
                    binding.layoutError.setVisibility(View.VISIBLE);
                });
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
                    });
                });
    }
}
