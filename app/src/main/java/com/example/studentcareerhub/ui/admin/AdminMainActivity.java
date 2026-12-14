package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityAdminMainBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Host activity for the Admin portal (Dashboard, Verifications, Jobs, Reports, Problems,
 * Accounts & Appeals, Audit Log, Feedback, Account, and Stage 0 Seed & Verification Tools).
 */
public class AdminMainActivity extends AppCompatActivity {

    private ActivityAdminMainBinding binding;
    private NavController navController;

    private String pendingVerificationFilter = AppConstants.VERIFICATION_PENDING;
    @Nullable private Boolean pendingVerificationShowStudents;
    @Nullable private String pendingJobFilter;
    @Nullable private String pendingReportFilter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_admin);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavAdmin, navController);
        }

        binding.toolbar.inflateMenu(R.menu.admin_toolbar_menu);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.action_stage0_tools) {
                Stage0ToolsActivity.start(this);
                return true;
            }
            if (itemId == R.id.action_accounts_appeals) {
                openAccountsAndAppeals(false);
                return true;
            }
            if (navController != null && (itemId == R.id.nav_admin_audit
                    || itemId == R.id.nav_admin_feedback
                    || itemId == R.id.nav_admin_account)) {
                navController.navigate(itemId);
                return true;
            }
            return false;
        });

        verifyAdminRole();
    }

    @Override
    protected void onStart() {
        super.onStart();
        AccountGateHelper.verifyActiveSessionOnStart(this, AppConstants.ROLE_ADMIN);
    }

    private void verifyAdminRole() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            redirectToLogin();
            return;
        }
        FirebaseFirestore.getInstance()
                .collection(AppConstants.COL_USERS)
                .document(currentUser.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    String role = doc.getString("role");
                    if (!doc.exists() || !AppConstants.ROLE_ADMIN.equals(role)) {
                        FirebaseAuth.getInstance().signOut();
                        redirectToLogin();
                    }
                })
                .addOnFailureListener(e -> {
                    if (isFinishing() || isDestroyed()) return;
                    redirectToLogin();
                });
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    public void openVerificationsWithFilter(@Nullable String statusFilter) {
        openVerificationsWithFilter(statusFilter, null);
    }

    public void openVerificationsWithFilter(
            @Nullable String statusFilter,
            @Nullable Boolean showStudents) {
        this.pendingVerificationFilter = statusFilter;
        this.pendingVerificationShowStudents = showStudents;
        binding.bottomNavAdmin.setSelectedItemId(R.id.nav_admin_verifications);
    }

    @Nullable
    public String consumePendingVerificationFilter() {
        String filter = pendingVerificationFilter;
        pendingVerificationFilter = null;
        return filter;
    }

    @Nullable
    public Boolean consumePendingVerificationShowStudents() {
        Boolean show = pendingVerificationShowStudents;
        pendingVerificationShowStudents = null;
        return show;
    }

    public void openJobsWithFilter(@Nullable String jobFilter) {
        this.pendingJobFilter = jobFilter;
        binding.bottomNavAdmin.setSelectedItemId(R.id.nav_admin_jobs);
    }

    @Nullable
    public String consumePendingJobFilter() {
        String filter = pendingJobFilter;
        pendingJobFilter = null;
        return filter;
    }

    public void openReportsWithFilter(@Nullable String reportFilter) {
        this.pendingReportFilter = reportFilter;
        binding.bottomNavAdmin.setSelectedItemId(R.id.nav_admin_reports);
    }

    @Nullable
    public String consumePendingReportFilter() {
        String filter = pendingReportFilter;
        pendingReportFilter = null;
        return filter;
    }

    public void openProblemsTab() {
        binding.bottomNavAdmin.setSelectedItemId(R.id.nav_admin_problems);
    }

    public void openAuditLog() {
        if (navController != null) {
            navController.navigate(R.id.nav_admin_audit);
        }
    }

    public void openFeedbackInbox() {
        if (navController != null) {
            navController.navigate(R.id.nav_admin_feedback);
        }
    }

    public void openAccountsAndAppeals(boolean startOnAppealsTab) {
        AdminAccountsAndAppealsActivity.start(this, startOnAppealsTab);
    }
}
