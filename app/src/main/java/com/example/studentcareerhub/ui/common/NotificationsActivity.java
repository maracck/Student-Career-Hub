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

        loadNotifications();
    }

    private void loadNotifications() {
        String uid = FirestoreHelper.getInstance().getCurrentUid();
        if (uid == null) return;

        binding.progressBar.setVisibility(View.VISIBLE);

        FirestoreHelper.getInstance().notificationsCol()
                .whereEqualTo("userId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .get()
                .addOnSuccessListener(query -> {
                    binding.progressBar.setVisibility(View.GONE);
                    notifications.clear();
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        Notification notif = doc.toObject(Notification.class);
                        if (notif != null) notifications.add(notif);
                    }
                    adapter.setNotifications(notifications);
                    boolean isEmpty = notifications.isEmpty();
                    binding.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                    binding.rvNotifications.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    binding.progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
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
