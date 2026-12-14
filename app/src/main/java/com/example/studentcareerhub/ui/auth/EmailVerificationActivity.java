package com.example.studentcareerhub.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.databinding.ActivityEmailVerificationBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Firebase built-in email verification flow.
 * Calls {@code reload()} and {@code getIdToken(true)} after verification so Firestore rules
 * checking {@code request.auth.token.email_verified == true} recognize the verified state.
 */
public class EmailVerificationActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";
    public static final String EXTRA_ALLOW_BROWSE_FALLBACK = "extra_allow_browse_fallback";

    private ActivityEmailVerificationBinding binding;
    private String role;
    private boolean allowBrowseFallback;
    private CountDownTimer resendTimer;
    private boolean isCheckingVerification = false;

    public static void start(
            @NonNull Context context,
            @Nullable String role,
            boolean allowBrowseFallback) {
        Intent intent = new Intent(context, EmailVerificationActivity.class);
        if (!TextUtils.isEmpty(role)) {
            intent.putExtra(EXTRA_ROLE, role);
        }
        intent.putExtra(EXTRA_ALLOW_BROWSE_FALLBACK, allowBrowseFallback);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEmailVerificationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        role = getIntent().getStringExtra(EXTRA_ROLE);
        allowBrowseFallback = getIntent().getBooleanExtra(EXTRA_ALLOW_BROWSE_FALLBACK, true);

        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            AuthHelper.signOut(this);
            finish();
            return;
        }

        binding.tvTargetEmail.setText(
                currentUser.getEmail() != null ? currentUser.getEmail() : "Your email");
        binding.btnContinueBrowsing.setVisibility(allowBrowseFallback ? View.VISIBLE : View.GONE);

        binding.btnCheckVerified.setOnClickListener(view -> checkVerificationStatus(true));
        binding.btnResendEmail.setOnClickListener(view -> resendVerificationEmail());
        binding.btnContinueBrowsing.setOnClickListener(view -> continueBrowsing());
        binding.btnSignOut.setOnClickListener(view -> {
            AuthHelper.signOut(this);
            finish();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkVerificationStatus(false);
    }

    private void checkVerificationStatus(boolean showMessageIfUnverified) {
        if (isCheckingVerification) {
            return;
        }
        isCheckingVerification = true;
        setLoading(true);

        EmailVerificationHelper.reloadAndRefreshToken(
                this,
                role,
                new EmailVerificationHelper.VerificationCallback() {
                    @Override
                    public void onVerified() {
                        isCheckingVerification = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
                        AccountGateHelper.routeAuthenticatedUser(
                                EmailVerificationActivity.this,
                                user,
                                true,
                                false,
                                () -> setLoading(false));
                    }

                    @Override
                    public void onNotVerified() {
                        isCheckingVerification = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setLoading(false);
                        if (showMessageIfUnverified) {
                            binding.tvVerificationStatus.setText(
                                    "Your email is not verified yet. Please tap the verification link in your inbox, then check again.");
                            SnackbarHelper.show(binding.getRoot(), "Email not verified yet.");
                        }
                    }

                    @Override
                    public void onError(@NonNull Exception exception) {
                        isCheckingVerification = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        setLoading(false);
                        if (showMessageIfUnverified) {
                            SnackbarHelper.showLong(
                                    binding.getRoot(),
                                    "Could not refresh verification status: " + exception.getMessage());
                        }
                    }
                });
    }

    private void resendVerificationEmail() {
        setLoading(true);
        EmailVerificationHelper.sendVerificationEmail(new EmailVerificationHelper.ActionCallback() {
            @Override
            public void onSuccess() {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setLoading(false);
                SnackbarHelper.show(binding.getRoot(), "Verification email sent.");
                startResendCooldown();
            }

            @Override
            public void onError(@NonNull Exception exception) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setLoading(false);
                SnackbarHelper.showLong(
                        binding.getRoot(),
                        "Could not send email: " + exception.getMessage());
            }
        });
    }

    private void startResendCooldown() {
        if (resendTimer != null) {
            resendTimer.cancel();
        }
        binding.btnResendEmail.setEnabled(false);
        resendTimer = new CountDownTimer(60_000L, 1_000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                long seconds = millisUntilFinished / 1000L;
                binding.btnResendEmail.setText("Resend in " + seconds + "s");
            }

            @Override
            public void onFinish() {
                binding.btnResendEmail.setEnabled(true);
                binding.btnResendEmail.setText(R.string.email_verification_resend_btn);
            }
        }.start();
    }

    private void continueBrowsing() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        AccountGateHelper.routeAuthenticatedUser(
                this,
                currentUser,
                true,
                false,
                () -> SnackbarHelper.show(binding.getRoot(), "Unable to open dashboard."));
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnCheckVerified.setEnabled(!loading);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (resendTimer != null) {
            resendTimer.cancel();
        }
    }
}
