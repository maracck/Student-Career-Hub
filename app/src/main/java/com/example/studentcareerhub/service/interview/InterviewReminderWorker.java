package com.example.studentcareerhub.service.interview;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.studentcareerhub.util.NotificationHelper;

/**
 * WorkManager worker that fires a local notification reminding the student of an upcoming interview.
 */
public class InterviewReminderWorker extends Worker {

    public static final String KEY_APPLICATION_ID = "key_application_id";
    public static final String KEY_JOB_TITLE = "key_job_title";
    public static final String KEY_EMPLOYER_NAME = "key_employer_name";
    public static final String KEY_ROUND_NUMBER = "key_round_number";
    public static final String KEY_MODE_LABEL = "key_mode_label";
    public static final String KEY_LOCATION_OR_LINK = "key_location_or_link";
    public static final String KEY_SLOT_TIME_LABEL = "key_slot_time_label";

    public InterviewReminderWorker(
            @NonNull Context context,
            @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Data inputData = getInputData();
        String jobTitle = inputData.getString(KEY_JOB_TITLE);
        String employerName = inputData.getString(KEY_EMPLOYER_NAME);
        int roundNumber = inputData.getInt(KEY_ROUND_NUMBER, 1);
        String modeLabel = inputData.getString(KEY_MODE_LABEL);
        String locationOrLink = inputData.getString(KEY_LOCATION_OR_LINK);
        String slotTimeLabel = inputData.getString(KEY_SLOT_TIME_LABEL);

        String resolvedJobTitle = !TextUtils.isEmpty(jobTitle) ? jobTitle : "your job interview";
        String title = "Upcoming Interview (Round " + roundNumber + "): " + resolvedJobTitle;

        StringBuilder body = new StringBuilder();
        if (!TextUtils.isEmpty(slotTimeLabel)) {
            body.append("Time: ").append(slotTimeLabel);
        }
        if (!TextUtils.isEmpty(employerName)) {
            if (body.length() > 0) body.append(" · ");
            body.append(employerName);
        }
        if (!TextUtils.isEmpty(modeLabel)) {
            if (body.length() > 0) body.append(" · ");
            body.append(modeLabel);
        }
        if (!TextUtils.isEmpty(locationOrLink)) {
            if (body.length() > 0) body.append("\n");
            body.append("Details: ").append(locationOrLink);
        }
        if (body.length() == 0) {
            body.append("Your scheduled interview starts soon.");
        }

        NotificationHelper.showNotification(
                getApplicationContext(),
                NotificationHelper.CHANNEL_APPLICATIONS,
                title,
                body.toString());
        return Result.success();
    }
}
