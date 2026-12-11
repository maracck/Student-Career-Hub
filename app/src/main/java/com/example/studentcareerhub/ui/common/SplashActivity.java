package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.ui.admin.AdminMainActivity;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.ui.student.StudentMainActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

public class SplashActivity extends AppCompatActivity {

    private FirebaseAuth mAuth;
    private FirebaseFirestore mFirestore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        mAuth = FirebaseAuth.getInstance();
        mFirestore = FirebaseFirestore.getInstance();

        // 2-second delay for smooth branding experience
        new Handler(Looper.getMainLooper()).postDelayed(this::checkNavigationFlow, 2000);
    }

    private void checkNavigationFlow() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null) {
            // Logged in: check user role in Firestore
            mFirestore.collection("users").document(currentUser.getUid())
                    .get()
                    .addOnSuccessListener(documentSnapshot -> {
                        if (documentSnapshot.exists()) {
                            com.example.studentcareerhub.util.NotificationHelper.syncFcmToken();
                            String role = documentSnapshot.getString("role");
                            if (AppConstants.ROLE_ADMIN.equals(role)) {
                                routeTo(AdminMainActivity.class);
                            } else if (AppConstants.ROLE_STUDENT.equals(role)) {
                                routeTo(StudentMainActivity.class);
                            } else if (AppConstants.ROLE_EMPLOYER.equals(role)) {
                                routeTo(EmployerMainActivity.class);
                            } else {
                                // Default fallback if role is unrecognized
                                routeTo(LoginActivity.class);
                            }
                        } else {
                            // User document doesn't exist, log out and send to login
                            mAuth.signOut();
                            routeTo(LoginActivity.class);
                        }
                    })
                    .addOnFailureListener(e -> {
                        Toast.makeText(this, "Session error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        routeTo(LoginActivity.class);
                    });
        } else {
            // Not logged in: check onboarding completion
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
