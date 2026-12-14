package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityAdminMainBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Host activity for the Admin portal (Dashboard, Verifications, Jobs, Reports, Problems,
 * Audit Log, Feedback, Account, and Stage 0 Seed & Verification Tools).
 */
public class AdminMainActivity extends AppCompatActivity {

    private ActivityAdminMainBinding binding;
    private NavController navController;
    private String pendingVerificationFilter = AppConstants.VERIFICATION_PENDING;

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

    public void openVerificationsWithFilter(String statusFilter) {
        this.pendingVerificationFilter = statusFilter;
        binding.bottomNavAdmin.setSelectedItemId(R.id.nav_admin_verifications);
    }

    public String consumePendingVerificationFilter() {
        String filter = pendingVerificationFilter;
        pendingVerificationFilter = null;
        return filter;
    }
}
