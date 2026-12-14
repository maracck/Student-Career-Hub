package com.example.studentcareerhub.ui.employer;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityEmployerPublicProfileBinding;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Public-facing employer profile accessible from job details and employer preview.
 * Shows only public company details, verification status with a transparent explanation of
 * what was checked, and a Report Employer action. Private verification/account fields are
 * never displayed here.
 */
public class EmployerPublicProfileActivity extends AppCompatActivity {

    public static final String EXTRA_EMPLOYER_ID = "extra_employer_id";

    private ActivityEmployerPublicProfileBinding binding;
    private String employerId;

    public static void start(@NonNull Context context, @NonNull String employerId) {
        Intent intent = new Intent(context, EmployerPublicProfileActivity.class);
        intent.putExtra(EXTRA_EMPLOYER_ID, employerId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityEmployerPublicProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Employer Profile");

        employerId = getIntent().getStringExtra(EXTRA_EMPLOYER_ID);
        if (TextUtils.isEmpty(employerId)) {
            SnackbarHelper.show(binding.getRoot(), "Employer not found.");
            finish();
            return;
        }

        String currentUid = AuthHelper.getCurrentUid();
        if (employerId.equals(currentUid)) {
            binding.btnReportEmployer.setVisibility(View.GONE);
        } else {
            binding.btnReportEmployer.setOnClickListener(view ->
                    ReportFormActivity.start(
                            this,
                            AppConstants.REPORT_TARGET_EMPLOYER,
                            employerId,
                            null));
        }

        loadPublicEmployerProfile();
    }

    private void loadPublicEmployerProfile() {
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.scrollContent.setVisibility(View.GONE);

        FirestoreHelper.getInstance().employerDoc(employerId).get()
                .addOnSuccessListener(snapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.scrollContent.setVisibility(View.VISIBLE);

                    Employer employer = snapshot.toObject(Employer.class);
                    if (employer == null) {
                        SnackbarHelper.show(binding.getRoot(), "Employer profile unavailable.");
                        return;
                    }
                    bindPublicProfile(employer);
                })
                .addOnFailureListener(exception -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.progressBar.setVisibility(View.GONE);
                    binding.scrollContent.setVisibility(View.VISIBLE);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void bindPublicProfile(@NonNull Employer employer) {
        AvatarLoader.load(binding.ivBusinessLogo, employer.photoBase64, employer.logoUrl);

        String companyName = employer.getEffectiveCompanyName();
        binding.tvCompanyName.setText(!companyName.isEmpty() ? companyName : "Employer");

        boolean isVerified = AppConstants.VERIFICATION_VERIFIED
                .equals(employer.getEffectiveVerificationStatus());
        if (isVerified) {
            binding.chipVerificationBadge.setText("Verified Employer");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.verified)));
            binding.cardVerificationInfo.setCardBackgroundColor(
                    ContextCompat.getColor(this, R.color.primary_light));
            binding.tvVerificationInfoTitle.setText("What Verified Means");
            binding.tvVerificationExplanation.setText(
                    "The admin reviewed the submitted business documents. Verification confirms "
                            + "that documents were reviewed — it does not guarantee job safety. "
                            + "Never pay any fee to apply.");
        } else {
            binding.chipVerificationBadge.setText("Unverified Employer");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.text_secondary)));
            binding.cardVerificationInfo.setCardBackgroundColor(
                    ContextCompat.getColor(this, R.color.warning_banner_bg));
            binding.tvVerificationInfoTitle.setText("Unverified Account");
            binding.tvVerificationExplanation.setText(
                    "This employer has not been verified by an admin yet. Exercise caution, "
                            + "keep communication in-app, and never pay application or placement fees.");
        }

        binding.tvDescription.setText(!TextUtils.isEmpty(employer.description)
                ? employer.description.trim()
                : "No company description provided yet.");

        String displayAddress = employer.getDisplayAddress();
        binding.tvAddress.setText(!displayAddress.isEmpty()
                ? displayAddress
                : "Address not provided");

        StringBuilder contactPersonBuilder = new StringBuilder();
        if (!TextUtils.isEmpty(employer.contactPersonName)) {
            contactPersonBuilder.append(employer.contactPersonName.trim());
        }
        if (!TextUtils.isEmpty(employer.contactPersonRole)) {
            if (contactPersonBuilder.length() > 0) {
                contactPersonBuilder.append(" (").append(employer.contactPersonRole.trim()).append(")");
            } else {
                contactPersonBuilder.append(employer.contactPersonRole.trim());
            }
        }
        binding.tvContactPerson.setText(contactPersonBuilder.length() > 0
                ? contactPersonBuilder.toString()
                : "Not provided");

        binding.tvContactNumber.setText(!TextUtils.isEmpty(employer.contactNumber)
                ? employer.contactNumber.trim()
                : "Not provided");
    }
}
