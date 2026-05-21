package com.example.studentcareerhub.ui.auth;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.databinding.ActivityRegisterBinding;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class RegisterActivity extends AppCompatActivity {

    private ActivityRegisterBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore mFirestore;

    // Tracks the currently selected role ("STUDENT" or "EMPLOYER")
    private String selectedRole = "STUDENT";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        mFirestore = FirebaseFirestore.getInstance();

        setupRoleCards();

        binding.btnRegister.setOnClickListener(v -> attemptRegister());

        binding.tvToLogin.setOnClickListener(v -> finish()); // back to Login
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Role Card Toggle
    // ─────────────────────────────────────────────────────────────────────────

    private void setupRoleCards() {
        // Default: Student selected
        highlightRole("STUDENT");

        binding.cardStudent.setOnClickListener(v -> highlightRole("STUDENT"));
        binding.cardEmployer.setOnClickListener(v -> highlightRole("EMPLOYER"));
    }

    private void highlightRole(String role) {
        selectedRole = role;

        int primaryColor   = getResources().getColor(R.color.primary);
        int borderColor    = getResources().getColor(R.color.border);
        int primaryText    = getResources().getColor(R.color.primary);
        int secondaryText  = getResources().getColor(R.color.text_secondary);
        int primaryBg      = getResources().getColor(R.color.primary_light);
        int surfaceBg      = getResources().getColor(R.color.surface);

        if ("STUDENT".equals(role)) {
            binding.cardStudent.setStrokeColor(primaryColor);
            binding.cardStudent.setStrokeWidth(3);
            binding.cardStudent.setCardBackgroundColor(primaryBg);
            binding.tvStudentLabel.setTextColor(primaryText);

            binding.cardEmployer.setStrokeColor(borderColor);
            binding.cardEmployer.setStrokeWidth(1);
            binding.cardEmployer.setCardBackgroundColor(surfaceBg);
            binding.tvEmployerLabel.setTextColor(secondaryText);
        } else {
            binding.cardEmployer.setStrokeColor(primaryColor);
            binding.cardEmployer.setStrokeWidth(3);
            binding.cardEmployer.setCardBackgroundColor(primaryBg);
            binding.tvEmployerLabel.setTextColor(primaryText);

            binding.cardStudent.setStrokeColor(borderColor);
            binding.cardStudent.setStrokeWidth(1);
            binding.cardStudent.setCardBackgroundColor(surfaceBg);
            binding.tvStudentLabel.setTextColor(secondaryText);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Registration Logic
    // ─────────────────────────────────────────────────────────────────────────

    private void attemptRegister() {
        String name            = binding.etRegisterName.getText() != null
                ? binding.etRegisterName.getText().toString().trim() : "";
        String email           = binding.etRegisterEmail.getText() != null
                ? binding.etRegisterEmail.getText().toString().trim() : "";
        String password        = binding.etRegisterPassword.getText() != null
                ? binding.etRegisterPassword.getText().toString().trim() : "";
        String confirmPassword = binding.etRegisterConfirmPassword.getText() != null
                ? binding.etRegisterConfirmPassword.getText().toString().trim() : "";

        // Validation
        if (TextUtils.isEmpty(name)) {
            binding.tilName.setError("Full name is required");
            return;
        }
        binding.tilName.setError(null);

        if (TextUtils.isEmpty(email)) {
            Snackbar.make(binding.getRoot(), "Email is required", Snackbar.LENGTH_SHORT).show();
            return;
        }
        if (TextUtils.isEmpty(password) || password.length() < 6) {
            Snackbar.make(binding.getRoot(), "Password must be at least 6 characters", Snackbar.LENGTH_SHORT).show();
            return;
        }
        if (!password.equals(confirmPassword)) {
            Snackbar.make(binding.getRoot(), "Passwords do not match", Snackbar.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);

        mAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    String uid = authResult.getUser().getUid();
                    saveUserToFirestore(uid, name, email);
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Snackbar.make(binding.getRoot(),
                            "Registration failed: " + e.getMessage(),
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private void saveUserToFirestore(String uid, String name, String email) {
        // /users/{uid} base document
        Map<String, Object> userDoc = new HashMap<>();
        userDoc.put("uid", uid);
        userDoc.put("name", name);
        userDoc.put("email", email);
        userDoc.put("role", selectedRole);
        userDoc.put("photoUrl", "");
        userDoc.put("createdAt", new Date());

        mFirestore.collection("users").document(uid)
                .set(userDoc)
                .addOnSuccessListener(unused -> saveRoleDocument(uid, name))
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Snackbar.make(binding.getRoot(),
                            "Failed to save profile: " + e.getMessage(),
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private void saveRoleDocument(String uid, String name) {
        Map<String, Object> roleDoc = new HashMap<>();

        if ("STUDENT".equals(selectedRole)) {
            roleDoc.put("course", "");
            roleDoc.put("yearLevel", "");
            roleDoc.put("skills", new java.util.ArrayList<>());
            roleDoc.put("scheduleAvailable", new java.util.ArrayList<>());
            roleDoc.put("resumeUrl", "");
            mFirestore.collection("students").document(uid).set(roleDoc)
                    .addOnSuccessListener(unused -> onRegistrationSuccess())
                    .addOnFailureListener(e -> {
                        setLoading(false);
                        Snackbar.make(binding.getRoot(),
                                "Profile setup failed: " + e.getMessage(),
                                Snackbar.LENGTH_LONG).show();
                    });
        } else {
            roleDoc.put("businessName", name);
            roleDoc.put("logoUrl", "");
            roleDoc.put("address", "");
            roleDoc.put("isVerified", false);
            roleDoc.put("contactNumber", "");
            mFirestore.collection("employers").document(uid).set(roleDoc)
                    .addOnSuccessListener(unused -> onRegistrationSuccess())
                    .addOnFailureListener(e -> {
                        setLoading(false);
                        Snackbar.make(binding.getRoot(),
                                "Profile setup failed: " + e.getMessage(),
                                Snackbar.LENGTH_LONG).show();
                    });
        }
    }

    private void onRegistrationSuccess() {
        setLoading(false);
        Toast.makeText(this, "Account created successfully! 🎉", Toast.LENGTH_SHORT).show();
        // Navigate to the correct dashboard
        if ("STUDENT".equals(selectedRole)) {
            startActivity(new android.content.Intent(this,
                    com.example.studentcareerhub.ui.student.StudentMainActivity.class));
        } else {
            startActivity(new android.content.Intent(this,
                    com.example.studentcareerhub.ui.employer.EmployerMainActivity.class));
        }
        finish();
    }

    private void setLoading(boolean loading) {
        binding.btnRegister.setEnabled(!loading);
        binding.btnRegister.setText(loading ? "Creating account…" : "Sign Up");
    }
}
