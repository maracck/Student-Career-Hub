package com.example.studentcareerhub.data.remote;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Singleton helper providing typed Firestore collection and document references.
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
    public CollectionReference usersCol()         { return db.collection(AppConstants.COL_USERS); }
    public CollectionReference studentsCol()      { return db.collection(AppConstants.COL_STUDENTS); }
    public CollectionReference employersCol()     { return db.collection(AppConstants.COL_EMPLOYERS); }
    public CollectionReference jobsCol()          { return db.collection(AppConstants.COL_JOBS); }
    public CollectionReference applicationsCol()  { return db.collection(AppConstants.COL_APPLICATIONS); }
    public CollectionReference conversationsCol() { return db.collection(AppConstants.COL_CONVERSATIONS); }
    public CollectionReference notificationsCol() { return db.collection(AppConstants.COL_NOTIFICATIONS); }
    public CollectionReference reportsCol()       { return db.collection(AppConstants.COL_REPORTS); }
    public CollectionReference problemsCol()      { return db.collection(AppConstants.COL_PROBLEMS); }
    public CollectionReference auditLogsCol()     { return db.collection(AppConstants.COL_AUDIT_LOGS); }
    public CollectionReference sharedUploadsCol() { return db.collection(AppConstants.COL_SHARED_UPLOADS); }

    // ── Document References (convenience) ──
    public DocumentReference userDoc(String uid)                { return usersCol().document(uid); }
    public DocumentReference studentDoc(String uid)             { return studentsCol().document(uid); }
    public DocumentReference employerDoc(String uid)            { return employersCol().document(uid); }
    public DocumentReference jobDoc(String jobId)               { return jobsCol().document(jobId); }
    public DocumentReference applicationDoc(String appId)       { return applicationsCol().document(appId); }
    public DocumentReference reportDoc(String reportId)         { return reportsCol().document(reportId); }
    public DocumentReference problemDoc(String problemId)       { return problemsCol().document(problemId); }
    public DocumentReference sharedUploadDoc(String fileId)     { return sharedUploadsCol().document(fileId); }

    // ── Subcollections & Private Paths ──
    public CollectionReference messagesCol(String conversationId) {
        return conversationsCol().document(conversationId).collection("messages");
    }

    public CollectionReference statusHistoryCol(String applicationId) {
        return applicationDoc(applicationId).collection(AppConstants.SUBCOL_STATUS_HISTORY);
    }

    public CollectionReference interviewsCol(String applicationId) {
        return applicationDoc(applicationId).collection(AppConstants.SUBCOL_INTERVIEWS);
    }

    public CollectionReference problemMessagesCol(String problemId) {
        return problemDoc(problemId).collection(AppConstants.SUBCOL_PROBLEM_MESSAGES);
    }

    public CollectionReference verificationFilesCol(String ownerUid) {
        return db.collection(AppConstants.COL_VERIFICATION_DOCS)
                .document(ownerUid)
                .collection(AppConstants.SUBCOL_VERIFICATION_FILES);
    }

    public DocumentReference verificationFileDoc(String ownerUid, String fileId) {
        return verificationFilesCol(ownerUid).document(fileId);
    }

    public CollectionReference userPrivateCol(String uid) {
        return userDoc(uid).collection(AppConstants.SUBCOL_USER_PRIVATE);
    }

    public DocumentReference userMfaDoc(String uid) {
        return userPrivateCol(uid).document(AppConstants.DOC_USER_MFA);
    }

    // ── Current user helpers ──
    public String getCurrentUid() {
        return FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid()
                : null;
    }

    public FirebaseFirestore getDb() { return db; }
}
