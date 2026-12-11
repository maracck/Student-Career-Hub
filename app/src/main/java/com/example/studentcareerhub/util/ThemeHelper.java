package com.example.studentcareerhub.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;

import com.example.studentcareerhub.data.AppConstants;

public final class ThemeHelper {

    private ThemeHelper() {}

    public static boolean isDarkModeEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(AppConstants.PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(AppConstants.PREF_DARK_MODE, false);
    }

    public static void applySavedTheme(@NonNull Context context) {
        applyNightMode(isDarkModeEnabled(context));
    }

    public static void setDarkModeEnabled(@NonNull Context context, boolean enabled) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(AppConstants.PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(AppConstants.PREF_DARK_MODE, enabled).apply();
        applyNightMode(enabled);
    }

    private static void applyNightMode(boolean darkMode) {
        int desiredMode = darkMode
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO;
        if (AppCompatDelegate.getDefaultNightMode() != desiredMode) {
            AppCompatDelegate.setDefaultNightMode(desiredMode);
        }
    }
}
