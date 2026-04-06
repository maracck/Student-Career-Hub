package com.example.studentcareerhub;

import androidx.appcompat.app.AppCompatActivity;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.CustomCredential;
import androidx.credentials.exceptions.GetCredentialException;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

import java.util.concurrent.Executors;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";

    // CLIENT ID for GOOGLE
    private static final String WEB_CLIENT_ID = "109653578247-abh2b1fmd4b0e393qvn4o52apc9bt96a.apps.googleusercontent.com";

    private CredentialManager credentialManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.login_activity);

        // Initialize Credential Manager
        credentialManager = CredentialManager.create(this);

        ImageButton btnSignIn = findViewById(R.id.btnGoogleSIgnIn); // Gets the Image Button ID
        btnSignIn.setOnClickListener(v -> signIn());
    }

    private void signIn() {
        // Build Google ID option
        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(WEB_CLIENT_ID)
                .setAutoSelectEnabled(false)
                .build();

        // Build the request
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        // Launch the sign-in flow
        credentialManager.getCredentialAsync(
                this,
                request,
                null,
                Executors.newSingleThreadExecutor(),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        runOnUiThread(() -> handleSignIn(result));
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        runOnUiThread(() -> {
                            Log.e(TAG, "Sign-in failed: " + e.getMessage());
                            Toast.makeText(LoginActivity.this,
                                    "Sign-in failed: " + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        });
                    }
                }
        );
    }

    private void handleSignIn(GetCredentialResponse result) {
        if (result.getCredential() instanceof CustomCredential) {
            CustomCredential credential = (CustomCredential) result.getCredential();

            if (GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                try {
                    GoogleIdTokenCredential googleIdTokenCredential =
                            GoogleIdTokenCredential.createFrom(credential.getData());

                    String idToken     = googleIdTokenCredential.getIdToken();
                    String displayName = googleIdTokenCredential.getDisplayName();
                    String email       = googleIdTokenCredential.getId();
                    String photoUrl    = googleIdTokenCredential.getProfilePictureUri() != null
                            ? googleIdTokenCredential.getProfilePictureUri().toString()
                            : null;

                    Log.d(TAG, "Sign-in success. Name: " + displayName + ", Email: " + email);

                    Intent intent = new Intent(LoginActivity.this, MainActivity.class);
                    intent.putExtra("name", displayName);
                    intent.putExtra("email", email);
                    intent.putExtra("photo", photoUrl);
                    intent.putExtra("idToken", idToken);
                    startActivity(intent);
                    finish();

                } catch (Exception e) {
                    Log.e(TAG, "Failed to parse credential: " + e.getMessage());
                    Toast.makeText(this, "Sign-in error. Please try again.", Toast.LENGTH_SHORT).show();
                }
            } else {
                Log.e(TAG, "Unexpected credential type.");
            }
        } else {
            Log.e(TAG, "Unexpected credential class.");
        }
    }
}