package com.example.studentcareerhub;

import android.app.Application;
import android.preference.PreferenceManager;

import com.example.studentcareerhub.util.EmailVerificationGateObserver;
import com.example.studentcareerhub.util.NotificationHelper;
import com.example.studentcareerhub.util.ThemeHelper;

import org.osmdroid.config.Configuration;

/**
 * Application class for one-time initialization of OSMDroid, notification channels,
 * and email-verification action gates.
 */
public class StudentCareerHubApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ThemeHelper.applySavedTheme(this);
        Configuration.getInstance().load(
                getApplicationContext(),
                PreferenceManager.getDefaultSharedPreferences(getApplicationContext()));
        Configuration.getInstance().setUserAgentValue(
                "StudentCareerHub/" + BuildConfig.VERSION_NAME + " (" + BuildConfig.APPLICATION_ID + ")");

        NotificationHelper.createChannels(this);
        registerActivityLifecycleCallbacks(new EmailVerificationGateObserver());
    }
}
