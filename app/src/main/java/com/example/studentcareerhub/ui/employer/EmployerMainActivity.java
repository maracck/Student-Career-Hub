package com.example.studentcareerhub.ui.employer;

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
import com.example.studentcareerhub.databinding.ActivityEmployerMainBinding;
import com.example.studentcareerhub.ui.auth.EmailVerificationActivity;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.EmailVerificationHelper;
import com.example.studentcareerhub.util.NotificationBellHelper;
import com.example.studentcareerhub.util.NotificationHelper;
import com.google.firebase.firestore.ListenerRegistration;
import com.example.studentcareerhub.BuildConfig;
import android.util.Log;
public class EmployerMainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_PROFILE = "extra_open_profile";

    private ActivityEmployerMainBinding binding;
    private ListenerRegistration notifListener;

    private final ActivityResultLauncher<String> notifPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), isGranted -> {
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEmployerMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        Log.d("CartoKey", "length=" + BuildConfig.CARTO_API_KEY.length());

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_employer);
        if (navHostFragment != null) {
            NavController navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavEmployer, navController);
            if (getIntent().getBooleanExtra(EXTRA_OPEN_PROFILE, false)) {
                binding.bottomNavEmployer.setSelectedItemId(R.id.nav_employer_profile);
            }
        }

        notifListener = NotificationBellHelper.attach(this, binding.toolbar);
        NotificationHelper.createChannels(this);
        requestNotificationPermissionIfNeeded();
        binding.btnBannerVerifyEmail.setOnClickListener(view ->
                EmailVerificationActivity.start(this, AppConstants.ROLE_EMPLOYER, true));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_PROFILE, false) && binding != null) {
            binding.bottomNavEmployer.setSelectedItemId(R.id.nav_employer_profile);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        AccountGateHelper.verifyActiveSessionOnStart(this, AppConstants.ROLE_EMPLOYER);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean needsEmailVerify = AuthHelper.isLoggedIn() && !EmailVerificationHelper.isEmailVerified();
        binding.cardEmailVerifyBanner.setVisibility(needsEmailVerify ? View.VISIBLE : View.GONE);
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this,
                        Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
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
