package com.example.studentcareerhub.ui.auth;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.ActivityAccountCreatedBinding;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Full-screen confirmation shown after account registration with role-specific next steps.
 */
public class AccountCreatedActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";
    public static final String EXTRA_NEEDS_EMAIL_VERIFY = "extra_needs_email_verify";

    private ActivityAccountCreatedBinding binding;
    private String role;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAccountCreatedBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        role = getIntent().getStringExtra(EXTRA_ROLE);
        if (role == null) {
            role = AppConstants.ROLE_STUDENT;
        }

        bindCopyForRole();
        playSuccessAnimation();

        binding.btnPrimaryAction.setOnClickListener(v -> navigateToDashboard(true));
        binding.btnSecondarySkip.setOnClickListener(v -> navigateToDashboard(false));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                navigateToDashboard(false);
            }
        });
    }

    private void bindCopyForRole() {
        if (AppConstants.ROLE_EMPLOYER.equals(role)) {
            binding.tvHeading.setText(R.string.account_created_employer_heading);
            binding.tvSupporting.setText(R.string.account_created_employer_supporting);
            binding.btnPrimaryAction.setText(R.string.account_created_employer_primary);
        } else {
            binding.tvHeading.setText(R.string.account_created_student_heading);
            binding.tvSupporting.setText(R.string.account_created_student_supporting);
            binding.btnPrimaryAction.setText(R.string.account_created_student_primary);
        }
    }

    private void playSuccessAnimation() {
        if (areAnimationsDisabled()) {
            binding.ivSuccessCheck.setImageResource(R.drawable.ic_check_circle_static);
            return;
        }
        binding.ivSuccessCheck.setImageResource(R.drawable.avd_account_created);
        Drawable drawable = binding.ivSuccessCheck.getDrawable();
        if (drawable instanceof Animatable) {
            ((Animatable) drawable).start();
        }
    }

    private boolean areAnimationsDisabled() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            return true;
        }
        float scale = Settings.Global.getFloat(
                getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        return scale == 0f;
    }

    private void navigateToDashboard(boolean openProfile) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        AccountGateHelper.routeAuthenticatedUser(
                this,
                currentUser,
                false,
                openProfile,
                null);
    }
}
