package com.example.studentcareerhub.util;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Conversation;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.chat.ChatActivity;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Helper to auto-create or retrieve a conversation for a (studentId,
 * employerId, jobId) tuple,
 * optionally linking an originating {@code applicationId}, opening
 * {@link ChatActivity}, and
 * auto-posting interview updates into the matching thread.
 */
public class ConversationHelper {

    public interface OnConversationReadyCallback {
        void onReady(String conversationId);

        void onError(Exception e);
    }

    /**
     * Finds an existing conversation or creates one for the (studentId, employerId,
     * jobId) triple.
     */
    public static void getOrCreateConversation(
            String studentId, String studentName,
            String employerId, String employerName,
            String jobId, String jobTitle,
            OnConversationReadyCallback callback) {
        getOrCreateConversation(
                studentId, studentName,
                employerId, employerName,
                jobId, jobTitle,
                null,
                callback);
    }

    /**
     * Finds an existing conversation or creates one for the (studentId, employerId,
     * jobId) triple,
     * linking {@code applicationId} when available.
     */
    public static void getOrCreateConversation(
            @NonNull String studentId, @Nullable String studentName,
            @NonNull String employerId, @Nullable String employerName,
            @NonNull String jobId, @Nullable String jobTitle,
            @Nullable String applicationId,
            @NonNull OnConversationReadyCallback callback) {

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        String currentUid = firestoreHelper.getCurrentUid();
        // Query using the signed-in participant when possible so Firestore rules allow
        // reading.
        String queryParticipantUid = (!TextUtils.isEmpty(currentUid)
                && (currentUid.equals(studentId) || currentUid.equals(employerId)))
                        ? currentUid
                        : studentId;

        firestoreHelper.conversationsCol()
                .whereArrayContains("participants", queryParticipantUid)
                .get()
                .addOnSuccessListener(query -> {
                    for (DocumentSnapshot doc : query.getDocuments()) {
                        Conversation conversation = doc.toObject(Conversation.class);
                        if (conversation != null
                                && conversation.participants != null
                                && conversation.participants.contains(studentId)
                                && conversation.participants.contains(employerId)
                                && TextUtils.equals(jobId, conversation.jobId)) {
                            if (!TextUtils.isEmpty(applicationId)
                                    && TextUtils.isEmpty(conversation.applicationId)) {
                                firestoreHelper.conversationsCol()
                                        .document(doc.getId())
                                        .update("applicationId", applicationId);
                            }
                            callback.onReady(doc.getId());
                            return;
                        }
                    }

                    Map<String, String> participantNames = new HashMap<>();
                    participantNames.put(studentId, !TextUtils.isEmpty(studentName) ? studentName : "Student");
                    participantNames.put(employerId, !TextUtils.isEmpty(employerName) ? employerName : "Employer");

                    Map<String, Object> newConversation = new HashMap<>();
                    newConversation.put("participants", Arrays.asList(studentId, employerId));
                    newConversation.put("participantNames", participantNames);
                    newConversation.put("jobId", jobId);
                    newConversation.put("jobTitle", jobTitle != null ? jobTitle : "");
                    if (!TextUtils.isEmpty(applicationId)) {
                        newConversation.put("applicationId", applicationId);
                    }
                    newConversation.put("lastMessage", "");
                    newConversation.put("lastTimestamp", new Date());

                    firestoreHelper.conversationsCol().add(newConversation)
                            .addOnSuccessListener(ref -> callback.onReady(ref.getId()))
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Resolves display names if missing, gets or creates the application's
     * conversation, and
     * opens {@link ChatActivity} with {@code applicationId} attached.
     */
    public static void openConversationForApplication(
            @NonNull Context context,
            @NonNull Application application) {
        if (TextUtils.isEmpty(application.studentId)
                || TextUtils.isEmpty(application.employerId)
                || TextUtils.isEmpty(application.jobId)) {
            Toast.makeText(context, R.string.error_generic, Toast.LENGTH_SHORT).show();
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<DocumentSnapshot> studentUserTask = firestoreHelper.userDoc(application.studentId).get();
        Task<DocumentSnapshot> employerUserTask = firestoreHelper.userDoc(application.employerId).get();

        Tasks.whenAllComplete(studentUserTask, employerUserTask)
                .addOnSuccessListener(tasks -> {
                    String resolvedStudentName = "Student";
                    if (studentUserTask.isSuccessful() && studentUserTask.getResult() != null) {
                        String fetched = studentUserTask.getResult().getString("name");
                        if (!TextUtils.isEmpty(fetched)) {
                            resolvedStudentName = fetched.trim();
                        }
                    }

                    String resolvedEmployerName = !TextUtils.isEmpty(application.employerName)
                            ? application.employerName.trim()
                            : "Employer";
                    if (TextUtils.isEmpty(application.employerName)
                            && employerUserTask.isSuccessful()
                            && employerUserTask.getResult() != null) {
                        String fetched = employerUserTask.getResult().getString("name");
                        if (!TextUtils.isEmpty(fetched)) {
                            resolvedEmployerName = fetched.trim();
                        }
                    }

                    String jobTitle = !TextUtils.isEmpty(application.jobTitle)
                            ? application.jobTitle.trim()
                            : "Job Application";

                    String currentUid = firestoreHelper.getCurrentUid();
                    String otherPartyName = application.studentId.equals(currentUid)
                            ? resolvedEmployerName
                            : resolvedStudentName;

                    getOrCreateConversation(
                            application.studentId,
                            resolvedStudentName,
                            application.employerId,
                            resolvedEmployerName,
                            application.jobId,
                            jobTitle,
                            application.applicationId,
                            new OnConversationReadyCallback() {
                                @Override
                                public void onReady(String conversationId) {
                                    Intent intent = new Intent(context, ChatActivity.class);
                                    intent.putExtra(ChatActivity.EXTRA_CONVERSATION_ID, conversationId);
                                    intent.putExtra(ChatActivity.EXTRA_CHAT_TITLE,
                                            otherPartyName + " · " + jobTitle);
                                    if (!TextUtils.isEmpty(application.applicationId)) {
                                        intent.putExtra(ChatActivity.EXTRA_APPLICATION_ID,
                                                application.applicationId);
                                    }
                                    if (!(context instanceof android.app.Activity)) {
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    }
                                    context.startActivity(intent);
                                }

                                @Override
                                public void onError(Exception e) {
                                    Toast.makeText(context, R.string.error_generic, Toast.LENGTH_SHORT).show();
                                }
                            });
                })
                .addOnFailureListener(e -> Toast.makeText(context, R.string.error_generic, Toast.LENGTH_SHORT).show());
    }

    /**
     * Auto-posts an interview lifecycle update into the matching conversation when
     * the signed-in
     * participant has a verified email (required by {@code firestore.rules}).
     */
    public static void autoPostInterviewMessage(
            @NonNull Application application,
            @NonNull String messageText) {
        if (TextUtils.isEmpty(messageText)
                || TextUtils.isEmpty(application.studentId)
                || TextUtils.isEmpty(application.employerId)
                || TextUtils.isEmpty(application.jobId)) {
            return;
        }
        String currentUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(currentUid) || !EmailVerificationHelper.isEmailVerified()) {
            return;
        }

        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<DocumentSnapshot> studentUserTask = firestoreHelper.userDoc(application.studentId).get();
        Task<DocumentSnapshot> currentUserTask = firestoreHelper.userDoc(currentUid).get();

        Tasks.whenAllComplete(studentUserTask, currentUserTask)
                .addOnSuccessListener(tasks -> {
                    String studentName = "Student";
                    if (studentUserTask.isSuccessful() && studentUserTask.getResult() != null) {
                        String fetched = studentUserTask.getResult().getString("name");
                        if (!TextUtils.isEmpty(fetched)) {
                            studentName = fetched.trim();
                        }
                    }

                    String employerName = !TextUtils.isEmpty(application.employerName)
                            ? application.employerName.trim()
                            : "Employer";

                    String senderName = "";
                    if (currentUserTask.isSuccessful() && currentUserTask.getResult() != null) {
                        String fetched = currentUserTask.getResult().getString("name");
                        if (!TextUtils.isEmpty(fetched)) {
                            senderName = fetched.trim();
                        }
                    }
                    final String resolvedSenderName = senderName;

                    getOrCreateConversation(
                            application.studentId,
                            studentName,
                            application.employerId,
                            employerName,
                            application.jobId,
                            application.jobTitle != null ? application.jobTitle : "",
                            application.applicationId,
                            new OnConversationReadyCallback() {
                                @Override
                                public void onReady(String conversationId) {
                                    Date now = new Date();
                                    boolean warningFlagged = ChatSafetyHelper.containsFeeWarningKeyword(messageText);

                                    Map<String, Object> message = new HashMap<>();
                                    message.put("senderId", currentUid);
                                    message.put("senderName", resolvedSenderName);
                                    message.put("text", messageText);
                                    message.put("read", false);
                                    message.put("warningFlagged", warningFlagged);
                                    message.put("timestamp", now);

                                    firestoreHelper.messagesCol(conversationId)
                                            .add(message)
                                            .addOnSuccessListener(ref -> {
                                                Map<String, Object> convoUpdates = new HashMap<>();
                                                convoUpdates.put("lastMessage", messageText);
                                                convoUpdates.put("lastTimestamp", now);
                                                if (!TextUtils.isEmpty(application.applicationId)) {
                                                    convoUpdates.put("applicationId",
                                                            application.applicationId);
                                                }
                                                firestoreHelper.conversationsCol()
                                                        .document(conversationId)
                                                        .update(convoUpdates);
                                            });
                                }

                                @Override
                                public void onError(Exception e) {
                                    // Best-effort auto-post; interview action already succeeded.
                                }
                            });
                });
    }
}
