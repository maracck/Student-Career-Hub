package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class SplashActivity extends AppCompatActivity {

    private FirebaseAuth firebaseAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        firebaseAuth = FirebaseAuth.getInstance();

        // 2-second delay for smooth branding experience
        new Handler(Looper.getMainLooper()).postDelayed(this::checkNavigationFlow, 2000);
    }

    private void checkNavigationFlow() {
        FirebaseUser currentUser = firebaseAuth.getCurrentUser();
        if (currentUser != null) {
            AccountGateHelper.routeAuthenticatedUser(
                    this,
                    currentUser,
                    true,
                    false,
                    () -> {
                        Toast.makeText(this, "Session error. Please sign in again.", Toast.LENGTH_SHORT).show();
                        routeTo(LoginActivity.class);
                    });
        } else {
            SharedPreferences preferences = getSharedPreferences("app_prefs", MODE_PRIVATE);
            boolean onboardingComplete = preferences.getBoolean("onboarding_complete", false);

            if (onboardingComplete) {
                routeTo(LoginActivity.class);
            } else {
                routeTo(OnboardingActivity.class);
            }
        }
    }

    private void routeTo(Class<?> destinationClass) {
        startActivity(new Intent(SplashActivity.this, destinationClass));
        finish();
    }
}
