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
import com.example.studentcareerhub.ui.employer.EmployerMainActivity;
import com.example.studentcareerhub.ui.student.StudentMainActivity;

/**
 * Full-screen confirmation shown after account registration with role-specific next steps.
 */
public class AccountCreatedActivity extends AppCompatActivity {

    public static final String EXTRA_ROLE = "extra_role";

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
        Intent intent;
        if (AppConstants.ROLE_EMPLOYER.equals(role)) {
            intent = new Intent(this, EmployerMainActivity.class);
            intent.putExtra(EmployerMainActivity.EXTRA_OPEN_PROFILE, openProfile);
        } else {
            intent = new Intent(this, StudentMainActivity.class);
            intent.putExtra(StudentMainActivity.EXTRA_OPEN_PROFILE, openProfile);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
