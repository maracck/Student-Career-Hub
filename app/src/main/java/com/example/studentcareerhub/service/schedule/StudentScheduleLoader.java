package com.example.studentcareerhub.service.schedule;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Application;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.service.ApplicationService;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Student-side loader that fetches {@code /students/{uid}} and the student's own applications
 * ({@code whereEqualTo("studentId", uid)}) in parallel so {@link ScheduleConflictChecker} and
 * {@code MatchingUtil} can run without extra job reads or composite indexes.
 */
public final class StudentScheduleLoader {

    public interface LoadCallback {
        void onLoaded(@Nullable Student student, @NonNull List<Application> applications);

        default void onError(@NonNull Exception exception) {
            onLoaded(null, new ArrayList<>());
        }
    }

    private StudentScheduleLoader() {}

    public static void loadForCurrentStudent(@NonNull LoadCallback callback) {
        String studentUid = FirestoreHelper.getInstance().getCurrentUid();
        if (studentUid == null || studentUid.trim().isEmpty()) {
            callback.onLoaded(null, new ArrayList<>());
            return;
        }
        loadForStudent(studentUid, callback);
    }

    public static void loadForStudent(@NonNull String studentUid, @NonNull LoadCallback callback) {
        FirestoreHelper firestoreHelper = FirestoreHelper.getInstance();
        Task<DocumentSnapshot> studentTask = firestoreHelper.studentDoc(studentUid).get();
        Task<QuerySnapshot> applicationsTask = firestoreHelper.applicationsCol()
                .whereEqualTo("studentId", studentUid)
                .get();

        Tasks.whenAllComplete(studentTask, applicationsTask)
                .addOnSuccessListener(completedTasks -> {
                    Student student = null;
                    if (studentTask.isSuccessful() && studentTask.getResult() != null
                            && studentTask.getResult().exists()) {
                        student = FirestoreHelper.safeToObject(studentTask.getResult(), Student.class);
                        if (student != null && (student.uid == null || student.uid.isEmpty())) {
                            student.uid = studentTask.getResult().getId();
                        }
                    }

                    List<Application> studentApplications = new ArrayList<>();
                    Date now = new Date();
                    if (applicationsTask.isSuccessful() && applicationsTask.getResult() != null) {
                        for (DocumentSnapshot applicationDoc : applicationsTask.getResult().getDocuments()) {
                            Application application = FirestoreHelper.safeToObject(applicationDoc, Application.class);
                            if (application != null) {
                                application.applicationId = applicationDoc.getId();
                                studentApplications.add(application);
                                if (AppConstants.STATUS_OFFERED.equals(application.status)
                                        && application.isOfferExpired(now)) {
                                    ApplicationService.getInstance().expireOfferIfPast(application);
                                }
                            }
                        }
                    }
                    callback.onLoaded(student, studentApplications);
                })
                .addOnFailureListener(callback::onError);
    }
}
