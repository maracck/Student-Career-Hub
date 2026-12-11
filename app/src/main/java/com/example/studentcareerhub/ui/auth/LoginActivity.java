package com.example.studentcareerhub.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;

import com.example.studentcareerhub.BuildConfig;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.LoginActivityBinding;
import com.example.studentcareerhub.ui.admin.AdminMainActivity;
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.ui.student.StudentMainActivity;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.concurrent.Executors;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";

    // Configured via WEB_CLIENT_ID in local.properties (gitignored)
    // Leave empty ("") in local.properties to disable Google Sign-In until
    // configured
    private static final String WEB_CLIENT_ID = BuildConfig.WEB_CLIENT_ID;

    private LoginActivityBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore mFirestore;
    private CredentialManager credentialManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = LoginActivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        mFirestore = FirebaseFirestore.getInstance();
        credentialManager = CredentialManager.create(this);

        // ── Email / Password Sign In ──────────────────────────────────────
        binding.btnLogin.setOnClickListener(v -> attemptEmailLogin());

        // ── Google Sign In ────────────────────────────────────────────────
        binding.btnGoogleSIgnIn.setOnClickListener(v -> {
            if (TextUtils.isEmpty(WEB_CLIENT_ID)) {
                Snackbar.make(binding.getRoot(),
                        "Google Sign-In is not configured yet. Please use email & password.",
                        Snackbar.LENGTH_LONG).show();
            } else {
                startGoogleSignIn();
            }
        });

        // ── Navigation Links ──────────────────────────────────────────────
        binding.tvRegister
                .setOnClickListener(v -> startActivity(new Intent(LoginActivity.this, RegisterActivity.class)));

        binding.btnAdminSignUp
                .setOnClickListener(v -> startActivity(new Intent(LoginActivity.this, AdminRegisterActivity.class)));

        binding.tvForgotPassword.setOnClickListener(v -> handleForgotPassword());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Email / Password
    // ─────────────────────────────────────────────────────────────────────────

    private void attemptEmailLogin() {
        String email = binding.etEmail.getText() != null
                ? binding.etEmail.getText().toString().trim()
                : "";
        String password = binding.etPassword.getText() != null
                ? binding.etPassword.getText().toString().trim()
                : "";

        // Basic validation
        if (TextUtils.isEmpty(email)) {
            binding.tilEmail.setError("Email is required");
            return;
        }
        binding.tilEmail.setError(null);

        if (TextUtils.isEmpty(password)) {
            binding.tilPassword.setError("Password is required");
            return;
        }
        binding.tilPassword.setError(null);

        setLoading(true);

        mAuth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user != null)
                        fetchRoleAndRoute(user.getUid());
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Log.e(TAG, "Email sign-in failed: " + e.getMessage());
                    String msg = (e instanceof FirebaseAuthInvalidCredentialsException
                            || e instanceof FirebaseAuthInvalidUserException)
                                    ? "Sign-in failed: Incorrect Email/Password"
                                    : "Sign-in failed: " + e.getMessage();
                    Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_LONG).show();
                });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Google Sign-In (Credential Manager)
    // ─────────────────────────────────────────────────────────────────────────

    private void startGoogleSignIn() {
        setLoading(true);

        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(WEB_CLIENT_ID)
                .setAutoSelectEnabled(false)
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        credentialManager.getCredentialAsync(
                this,
                request,
                null,
                Executors.newSingleThreadExecutor(),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        runOnUiThread(() -> handleGoogleCredential(result));
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        runOnUiThread(() -> {
                            setLoading(false);
                            Log.e(TAG, "Google sign-in error: " + e.getMessage());
                            Snackbar.make(binding.getRoot(),
                                    "Google sign-in failed. Try email & password.",
                                    Snackbar.LENGTH_LONG).show();
                        });
                    }
                });
    }

    private void handleGoogleCredential(GetCredentialResponse result) {
        if (!(result.getCredential() instanceof CustomCredential)) {
            setLoading(false);
            Log.e(TAG, "Unexpected credential class");
            return;
        }
        CustomCredential credential = (CustomCredential) result.getCredential();
        if (!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            setLoading(false);
            Log.e(TAG, "Unexpected credential type");
            return;
        }
        try {
            GoogleIdTokenCredential googleCredential = GoogleIdTokenCredential.createFrom(credential.getData());
            AuthCredential firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.getIdToken(), null);

            mAuth.signInWithCredential(firebaseCredential)
                    .addOnSuccessListener(authResult -> {
                        FirebaseUser user = authResult.getUser();
                        if (user != null) {
                            // New Google user: may not have a Firestore doc yet — fetchRoleAndRoute handles
                            // it
                            fetchRoleAndRoute(user.getUid());
                        }
                    })
                    .addOnFailureListener(e -> {
                        setLoading(false);
                        Snackbar.make(binding.getRoot(),
                                "Authentication failed: " + e.getMessage(),
                                Snackbar.LENGTH_LONG).show();
                    });

        } catch (Exception e) {
            setLoading(false);
            Log.e(TAG, "Failed to parse Google credential: " + e.getMessage());
            com.example.studentcareerhub.util.SnackbarHelper.show(
                    binding.getRoot(), "Sign-in error. Please try again.");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Firestore Role Routing
    // ─────────────────────────────────────────────────────────────────────────

    private void fetchRoleAndRoute(String uid) {
        mFirestore.collection("users").document(uid)
                .get()
                .addOnSuccessListener(doc -> {
                    setLoading(false);
                    if (doc.exists()) {
                        com.example.studentcareerhub.util.NotificationHelper.syncFcmToken();
                        String role = doc.getString("role");
                        if (AppConstants.ROLE_ADMIN.equals(role)) {
                            routeTo(AdminMainActivity.class);
                        } else if (AppConstants.ROLE_EMPLOYER.equals(role)) {
                            routeTo(EmployerMainActivity.class);
                        } else {
                            routeTo(StudentMainActivity.class); // default to student
                        }
                    } else {
                        // No Firestore document — Google sign-in for first-time user
                        // Send to Register to pick a role
                        com.example.studentcareerhub.util.SnackbarHelper.show(
                                binding.getRoot(), "Please complete your registration.");
                        routeTo(RegisterActivity.class);
                    }
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Snackbar.make(binding.getRoot(),
                            "Could not load profile. Check your connection.",
                            Snackbar.LENGTH_LONG).show();
                });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Forgot Password
    // ─────────────────────────────────────────────────────────────────────────

    private void handleForgotPassword() {
        String email = binding.etEmail.getText() != null
                ? binding.etEmail.getText().toString().trim()
                : "";

        if (TextUtils.isEmpty(email)) {
            binding.tilEmail.setError("Enter your email first");
            return;
        }
        binding.tilEmail.setError(null);

        mAuth.sendPasswordResetEmail(email)
                .addOnSuccessListener(unused -> Snackbar.make(binding.getRoot(),
                        "Password reset email sent to " + email,
                        Snackbar.LENGTH_LONG).show())
                .addOnFailureListener(e -> Snackbar.make(binding.getRoot(),
                        "Failed to send reset email: " + e.getMessage(),
                        Snackbar.LENGTH_LONG).show());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private void routeTo(Class<?> destination) {
        startActivity(new Intent(LoginActivity.this, destination));
        finish();
    }

    private void setLoading(boolean loading) {
        binding.btnLogin.setEnabled(!loading);
        binding.btnGoogleSIgnIn.setEnabled(!loading);
        binding.btnLogin.setText(loading ? "Signing in…" : "Sign In");
    }
}