package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.Map;

public class Notification {
    @DocumentId
    public String notificationId;
    public String userId;
    public String type;      // "STATUS_CHANGE" | "NEW_MESSAGE" | "NEW_JOB"
    public String title;
    public String body;
    public Map<String, Object> data;
    public boolean read;
    @ServerTimestamp
    public Date createdAt;

    public Notification() {}

    public String getDataString(String key) {
        if (data == null) return "";
        Object val = data.get(key);
        return val != null ? String.valueOf(val).trim() : "";
    }

    public boolean getDataBoolean(String key) {
        if (data == null) return false;
        Object val = data.get(key);
        if (val instanceof Boolean) return (Boolean) val;
        if (val instanceof String) return Boolean.parseBoolean((String) val);
        return false;
    }
}
