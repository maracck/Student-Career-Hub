package com.example.studentcareerhub.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivitySuspendedAccountBinding;
import com.example.studentcareerhub.ui.support.ProblemThreadActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Shown whenever {@code /users/{uid}.accountState == "SUSPENDED"} at login or app start.
 * Allows suspended Students and Employers to appeal via Track P's {@link ProblemThreadActivity}
 * with {@code category = AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION}.
 */
public class SuspendedAccountActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";
    public static final String EXTRA_REASON = "extra_reason";
    public static final String EXTRA_REPORT_ID = "extra_report_id";

    private ActivitySuspendedAccountBinding binding;
    private String role;
    private String suspendedReason;
    private String suspendedReportId;

    public static void start(
            @NonNull Context context,
            @Nullable String role,
            @Nullable String suspendedReason,
            @Nullable String suspendedReportId) {
        Intent intent = new Intent(context, SuspendedAccountActivity.class);
        if (!TextUtils.isEmpty(role)) {
            intent.putExtra(EXTRA_ROLE, role);
        }
        if (!TextUtils.isEmpty(suspendedReason)) {
            intent.putExtra(EXTRA_REASON, suspendedReason);
        }
        if (!TextUtils.isEmpty(suspendedReportId)) {
            intent.putExtra(EXTRA_REPORT_ID, suspendedReportId);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySuspendedAccountBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (!AuthHelper.isLoggedIn()) {
            AuthHelper.signOut(this);
            finish();
            return;
        }

        role = getIntent().getStringExtra(EXTRA_ROLE);
        suspendedReason = getIntent().getStringExtra(EXTRA_REASON);
        suspendedReportId = getIntent().getStringExtra(EXTRA_REPORT_ID);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                SnackbarHelper.show(
                        binding.getRoot(),
                        "Your account is suspended. Submit an appeal or sign out.");
            }
        });

        bindSuspensionDetails();

        binding.btnAppealSuspension.setOnClickListener(view -> openSuspensionAppeal());
        binding.btnRefreshStatus.setOnClickListener(view -> refreshAccountState());
        binding.btnSignOut.setOnClickListener(view -> {
            AuthHelper.signOut(this);
            finish();
        });
    }

    private void bindSuspensionDetails() {
        binding.chipRole.setText(!TextUtils.isEmpty(role) ? role : "ACCOUNT");
        binding.tvSuspendedReason.setText(!TextUtils.isEmpty(suspendedReason)
                ? suspendedReason
                : "No written suspension reason was recorded. You may appeal to request details.");

        if (!TextUtils.isEmpty(suspendedReportId)) {
            binding.tvSuspendedReportRef.setVisibility(View.VISIBLE);
            binding.tvSuspendedReportRef.setText("Linked Report ID: " + suspendedReportId);
        } else {
            binding.tvSuspendedReportRef.setVisibility(View.GONE);
        }

        boolean canAppeal = AppConstants.ROLE_STUDENT.equals(role)
                || AppConstants.ROLE_EMPLOYER.equals(role)
                || TextUtils.isEmpty(role);
        binding.btnAppealSuspension.setVisibility(canAppeal ? View.VISIBLE : View.GONE);
    }

    private void openSuspensionAppeal() {
        String uid = AuthHelper.getCurrentUid();
        if (!TextUtils.isEmpty(uid)) {
            AuditLogger.log(
                    uid,
                    role,
                    AppConstants.AUDIT_SUSPENSION_APPEALED,
                    "USER",
                    uid,
                    "Opened suspension appeal thread");
        }
        ProblemThreadActivity.start(
                this,
                AppConstants.PROBLEM_CAT_APPEAL_SUSPENSION,
                null);
    }

    private void refreshAccountState() {
        FirebaseUser firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        if (firebaseUser == null) {
            AuthHelper.signOut(this);
            finish();
            return;
        }
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.btnRefreshStatus.setEnabled(false);

        FirestoreHelper.getInstance().userDoc(firebaseUser.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnRefreshStatus.setEnabled(true);
                    if (!snapshot.exists()) {
                        AuthHelper.signOut(this);
                        finish();
                        return;
                    }
                    User userAccount = snapshot.toObject(User.class);
                    if (userAccount == null) {
                        return;
                    }
                    role = userAccount.role;
                    suspendedReason = userAccount.suspendedReason;
                    suspendedReportId = userAccount.suspendedReportId;
                    if (!AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(userAccount.accountState)) {
                        SnackbarHelper.show(binding.getRoot(), "Your account has been restored.");
                        AccountGateHelper.routeAuthenticatedUser(
                                this, firebaseUser, true, false, null);
                    } else {
                        bindSuspensionDetails();
                        SnackbarHelper.show(binding.getRoot(), "Account is still suspended.");
                    }
                })
                .addOnFailureListener(exception -> {
                    binding.progressBar.setVisibility(View.GONE);
                    binding.btnRefreshStatus.setEnabled(true);
                    SnackbarHelper.showLong(
                            binding.getRoot(),
                            "Could not refresh status: " + exception.getMessage());
                });
    }
}
