package com.example.studentcareerhub.data.remote;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Singleton helper providing typed Firestore collection references.
 */
public final class FirestoreHelper {

    private static FirestoreHelper instance;
    private final FirebaseFirestore db;

    private FirestoreHelper() {
        db = FirebaseFirestore.getInstance();
    }

    public static synchronized FirestoreHelper getInstance() {
        if (instance == null) instance = new FirestoreHelper();
        return instance;
    }

    // ── Collection References ──
    public CollectionReference usersCol()         { return db.collection("users"); }
    public CollectionReference studentsCol()      { return db.collection("students"); }
    public CollectionReference employersCol()     { return db.collection("employers"); }
    public CollectionReference jobsCol()          { return db.collection("jobs"); }
    public CollectionReference applicationsCol()  { return db.collection("applications"); }
    public CollectionReference conversationsCol() { return db.collection("conversations"); }
    public CollectionReference notificationsCol() { return db.collection("notifications"); }

    // ── Document References (convenience) ──
    public DocumentReference userDoc(String uid)     { return usersCol().document(uid); }
    public DocumentReference studentDoc(String uid)  { return studentsCol().document(uid); }
    public DocumentReference employerDoc(String uid) { return employersCol().document(uid); }
    public DocumentReference jobDoc(String jobId)    { return jobsCol().document(jobId); }

    // ── Messages subcollection ──
    public CollectionReference messagesCol(String conversationId) {
        return conversationsCol().document(conversationId).collection("messages");
    }

    // ── Current user helpers ──
    public String getCurrentUid() {
        return FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid()
                : null;
    }

    public FirebaseFirestore getDb() { return db; }
}
