package com.example.studentcareerhub.ui.student;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityStudentMainBinding;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.NotificationBellHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.google.firebase.firestore.ListenerRegistration;

public class StudentMainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_PROFILE = "extra_open_profile";

    private ActivityStudentMainBinding binding;
    private ListenerRegistration notifListener;

    private final ActivityResultLauncher<String> notifPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {});

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityStudentMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_student);
        if (navHostFragment != null) {
            NavController navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavStudent, navController);
            if (getIntent().getBooleanExtra(EXTRA_OPEN_PROFILE, false)) {
                binding.bottomNavStudent.setSelectedItemId(R.id.nav_profile);
            }
        }

        notifListener = NotificationBellHelper.attach(this, binding.toolbar);
        NotificationHelper.createChannels(this);
        requestNotificationPermissionIfNeeded();
        binding.btnBannerVerifyEmail.setOnClickListener(view ->
                EmailVerificationActivity.start(this, AppConstants.ROLE_STUDENT, true));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_PROFILE, false) && binding != null) {
            binding.bottomNavStudent.setSelectedItemId(R.id.nav_profile);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        AccountGateHelper.verifyActiveSessionOnStart(this, AppConstants.ROLE_STUDENT);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean needsEmailVerify = AuthHelper.isLoggedIn() && !EmailVerificationHelper.isEmailVerified();
        binding.cardEmailVerifyBanner.setVisibility(needsEmailVerify ? View.VISIBLE : View.GONE);
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (notifListener != null) {
            notifListener.remove();
        }
    }
}
