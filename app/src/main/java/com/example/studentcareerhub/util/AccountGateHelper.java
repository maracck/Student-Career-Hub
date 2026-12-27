package com.example.studentcareerhub.util;

import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.ui.admin.AdminMainActivity;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.ui.auth.MfaChallengeActivity;
import com.example.studentcareerhub.ui.auth.MfaEnrollmentActivity;
import com.example.studentcareerhub.ui.auth.RegisterActivity;
import com.example.studentcareerhub.ui.auth.SuspendedAccountActivity;
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.ui.student.StudentMainActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Calendar;
import java.util.Date;

/**
 * Central account routing and state-gating helper evaluated at login, app start, and
 * dashboard entry: checks {@code accountState} (suspended), email verification, required 2FA
 * enrollment (Admin/Employer), and 2FA session challenge ({@code mfaEnabled}).
 */
public final class AccountGateHelper {

    public enum GateDestination {
        SUSPENDED,
        EMAIL_VERIFICATION,
        MFA_ENROLLMENT_REQUIRED,
        MFA_CHALLENGE,
        STUDENT_DASHBOARD,
        EMPLOYER_DASHBOARD,
        ADMIN_DASHBOARD,
        REGISTER,
        LOGIN
    }

    private AccountGateHelper() {}

    /**
     * Pure, unit-testable routing decision for an authenticated user account.
     */
    @NonNull
    public static GateDestination resolveDestination(
            @Nullable String role,
            @Nullable String accountState,
            boolean emailVerified,
            boolean allowUnverifiedBrowse,
            boolean mfaEnabled,
            boolean mfaSessionVerified) {
        if (role == null || role.trim().isEmpty()) {
            return GateDestination.REGISTER;
        }
        if (AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(accountState)) {
            return GateDestination.SUSPENDED;
        }
        if (!emailVerified && (!allowUnverifiedBrowse || AppConstants.ROLE_ADMIN.equals(role))) {
            return GateDestination.EMAIL_VERIFICATION;
        }
        if (mfaEnabled && !mfaSessionVerified) {
            return GateDestination.MFA_CHALLENGE;
        }
        if (!mfaEnabled && isMfaRequiredForRole(role)) {
            return GateDestination.MFA_ENROLLMENT_REQUIRED;
        }
        if (AppConstants.ROLE_ADMIN.equals(role)) {
            return GateDestination.ADMIN_DASHBOARD;
        }
        if (AppConstants.ROLE_EMPLOYER.equals(role)) {
            return GateDestination.EMPLOYER_DASHBOARD;
        }
        if (AppConstants.ROLE_STUDENT.equals(role)) {
            return GateDestination.STUDENT_DASHBOARD;
        }
        return GateDestination.LOGIN;
    }

    public static boolean isMfaRequiredForRole(@Nullable String role) {
        return AppConstants.ROLE_ADMIN.equals(role) || AppConstants.ROLE_EMPLOYER.equals(role);
    }

    /**
     * Validates that a student's birth date is present, not in the future, and not unrealistically old.
     */
    public static boolean isValidStudentBirthDate(
            @Nullable Date birthDate,
            @NonNull Date referenceNow) {
        if (birthDate == null || birthDate.after(referenceNow)) {
            return false;
        }
        Calendar minCal = Calendar.getInstance();
        minCal.set(1900, Calendar.JANUARY, 1, 0, 0, 0);
        return !birthDate.before(minCal.getTime());
    }

    /**
     * Refreshes auth state (and token when newly verified), loads {@code /users/{uid}},
     * and navigates to the appropriate gated or role screen.
     */
    public static void routeAuthenticatedUser(
            @NonNull Activity activity,
            @Nullable FirebaseUser firebaseUser,
            boolean allowUnverifiedBrowse,
            boolean openProfileOnDashboard,
            @Nullable Runnable onErrorFallback) {
        if (firebaseUser == null) {
            launchClearingTask(activity, new Intent(activity, LoginActivity.class));
            return;
        }

        firebaseUser.reload()
                .addOnCompleteListener(reloadTask -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
                    if (currentUser == null) {
                        launchClearingTask(activity, new Intent(activity, LoginActivity.class));
                        return;
                    }
                    if (currentUser.isEmailVerified()) {
                        currentUser.getIdToken(true)
                                .addOnCompleteListener(tokenTask -> {
                                    if (activity.isFinishing() || activity.isDestroyed()) {
                                        return;
                                    }
                                    fetchUserAndRoute(
                                            activity,
                                            currentUser,
                                            allowUnverifiedBrowse,
                                            openProfileOnDashboard,
                                            onErrorFallback);
                                });
                    } else {
                        fetchUserAndRoute(
                                activity,
                                currentUser,
                                allowUnverifiedBrowse,
                                openProfileOnDashboard,
                                onErrorFallback);
                    }
                });
    }

    private static void fetchUserAndRoute(
            @NonNull Activity activity,
            @NonNull FirebaseUser firebaseUser,
            boolean allowUnverifiedBrowse,
            boolean openProfileOnDashboard,
            @Nullable Runnable onErrorFallback) {
        FirestoreHelper.getInstance().userDoc(firebaseUser.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (!snapshot.exists()) {
                        launchClearingTask(activity, new Intent(activity, RegisterActivity.class));
                        return;
                    }
                    User userAccount = FirestoreHelper.safeToObject(snapshot, User.class);
                    if (userAccount == null) {
                        launchClearingTask(activity, new Intent(activity, RegisterActivity.class));
                        return;
                    }

                    boolean emailVerified = firebaseUser.isEmailVerified();
                    if (emailVerified) {
                        EmailVerificationHelper.logEmailVerifiedOnce(
                                activity, firebaseUser.getUid(), userAccount.role);
                    }

                    boolean mfaSessionVerified = MfaSessionManager.isSessionVerified(
                            activity, firebaseUser);
                    GateDestination destination = resolveDestination(
                            userAccount.role,
                            userAccount.accountState,
                            emailVerified,
                            allowUnverifiedBrowse,
                            userAccount.mfaEnabled,
                            mfaSessionVerified);

                    navigateToDestination(
                            activity, destination, userAccount, openProfileOnDashboard);
                })
                .addOnFailureListener(exception -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (onErrorFallback != null) {
                        onErrorFallback.run();
                    } else {
                        SnackbarHelper.showLong(
                                activity.findViewById(android.R.id.content),
                                "Could not verify account status: " + exception.getMessage());
                    }
                });
    }

    private static void navigateToDestination(
            @NonNull Activity activity,
            @NonNull GateDestination destination,
            @NonNull User userAccount,
            boolean openProfileOnDashboard) {
        switch (destination) {
            case SUSPENDED:
                SuspendedAccountActivity.start(
                        activity,
                        userAccount.role,
                        userAccount.suspendedReason,
                        userAccount.suspendedReportId);
                activity.finish();
                break;

            case EMAIL_VERIFICATION:
                EmailVerificationActivity.start(
                        activity,
                        userAccount.role,
                        !AppConstants.ROLE_ADMIN.equals(userAccount.role));
                activity.finish();
                break;

            case MFA_CHALLENGE:
                MfaChallengeActivity.start(activity, userAccount.role);
                activity.finish();
                break;

            case MFA_ENROLLMENT_REQUIRED:
                MfaEnrollmentActivity.start(activity, userAccount.role, true, false);
                activity.finish();
                break;

            case ADMIN_DASHBOARD:
                NotificationHelper.syncFcmToken();
                launchClearingTask(activity, new Intent(activity, AdminMainActivity.class));
                break;

            case EMPLOYER_DASHBOARD:
                NotificationHelper.syncFcmToken();
                Intent employerIntent = new Intent(activity, EmployerMainActivity.class);
                employerIntent.putExtra(EmployerMainActivity.EXTRA_OPEN_PROFILE, openProfileOnDashboard);
                launchClearingTask(activity, employerIntent);
                break;

            case STUDENT_DASHBOARD:
                NotificationHelper.syncFcmToken();
                Intent studentIntent = new Intent(activity, StudentMainActivity.class);
                studentIntent.putExtra(StudentMainActivity.EXTRA_OPEN_PROFILE, openProfileOnDashboard);
                launchClearingTask(activity, studentIntent);
                break;

            case REGISTER:
                launchClearingTask(activity, new Intent(activity, RegisterActivity.class));
                break;

            case LOGIN:
            default:
                AuthHelper.signOut(activity);
                activity.finish();
                break;
        }
    }

    /**
     * Checks {@code accountState}, 2FA challenge, and required 2FA enrollment whenever a main
     * dashboard starts, so suspended or unchallenged sessions cannot remain in the app.
     */
    public static void verifyActiveSessionOnStart(
            @NonNull Activity activity,
            @NonNull String expectedRole) {
        FirebaseUser firebaseUser = FirebaseAuth.getInstance().getCurrentUser();
        if (firebaseUser == null) {
            launchClearingTask(activity, new Intent(activity, LoginActivity.class));
            return;
        }
        if (!firebaseUser.isEmailVerified()) {
            EmailVerificationHelper.reloadAndRefreshToken(
                    activity,
                    expectedRole,
                    new EmailVerificationHelper.VerificationCallback() {
                        @Override
                        public void onVerified() {}

                        @Override
                        public void onNotVerified() {}

                        @Override
                        public void onError(@NonNull Exception exception) {}
                    });
        }
        FirestoreHelper.getInstance().userDoc(firebaseUser.getUid()).get()
                .addOnSuccessListener(snapshot -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (!snapshot.exists()) {
                        AuthHelper.signOut(activity);
                        activity.finish();
                        return;
                    }
                    User userAccount = FirestoreHelper.safeToObject(snapshot, User.class);
                    if (userAccount == null || !expectedRole.equals(userAccount.role)) {
                        AuthHelper.signOut(activity);
                        activity.finish();
                        return;
                    }
                    if (AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(userAccount.accountState)) {
                        SuspendedAccountActivity.start(
                                activity,
                                userAccount.role,
                                userAccount.suspendedReason,
                                userAccount.suspendedReportId);
                        activity.finish();
                        return;
                    }
                    if (userAccount.mfaEnabled
                            && !MfaSessionManager.isSessionVerified(activity, firebaseUser)) {
                        MfaChallengeActivity.start(activity, userAccount.role);
                        activity.finish();
                        return;
                    }
                    if (!userAccount.mfaEnabled && isMfaRequiredForRole(userAccount.role)) {
                        MfaEnrollmentActivity.start(activity, userAccount.role, true, false);
                        activity.finish();
                    }
                });
    }

    private static void launchClearingTask(@NonNull Activity activity, @NonNull Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.finish();
    }
}
