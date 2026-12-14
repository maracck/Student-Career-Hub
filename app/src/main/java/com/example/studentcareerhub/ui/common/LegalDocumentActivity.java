package com.example.studentcareerhub.ui.common;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.databinding.ActivityLegalDocumentBinding;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.card.MaterialCardView;

/**
 * Static Privacy Policy and Terms of Service screen explaining data collection, visibility rules,
 * safety retention of chat messages, zero-fee rules, and minor safeguards.
 */
public class LegalDocumentActivity extends AppCompatActivity {

    public static final String EXTRA_DOCUMENT_TYPE = "extra_document_type";
    public static final String DOC_PRIVACY_POLICY = "PRIVACY_POLICY";
    public static final String DOC_TERMS_OF_SERVICE = "TERMS_OF_SERVICE";

    private ActivityLegalDocumentBinding binding;

    public static void openPrivacyPolicy(@NonNull Context context) {
        Intent intent = new Intent(context, LegalDocumentActivity.class);
        intent.putExtra(EXTRA_DOCUMENT_TYPE, DOC_PRIVACY_POLICY);
        context.startActivity(intent);
    }

    public static void openTermsOfService(@NonNull Context context) {
        Intent intent = new Intent(context, LegalDocumentActivity.class);
        intent.putExtra(EXTRA_DOCUMENT_TYPE, DOC_TERMS_OF_SERVICE);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLegalDocumentBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String initialDoc = getIntent().getStringExtra(EXTRA_DOCUMENT_TYPE);
        boolean showTermsInitially = DOC_TERMS_OF_SERVICE.equals(initialDoc);

        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                showTermsInitially ? getString(R.string.terms_of_service_title) : getString(R.string.privacy_policy_title));

        binding.chipGroupLegalTabs.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int checkedId = checkedIds.get(0);
            if (checkedId == R.id.chipTermsOfService) {
                renderTermsOfService();
            } else {
                renderPrivacyPolicy();
            }
        });

        if (showTermsInitially) {
            binding.chipTermsOfService.setChecked(true);
            renderTermsOfService();
        } else {
            binding.chipPrivacyPolicy.setChecked(true);
            renderPrivacyPolicy();
        }
    }

    private void renderPrivacyPolicy() {
        binding.toolbar.setTitle(getString(R.string.privacy_policy_title));
        binding.layoutSectionsContainer.removeAllViews();

        addHeaderBanner(
                "Privacy Policy — Student Career Hub",
                "Effective for Student, Employer, and Admin accounts. Explains what we collect, why we collect it, who can view it, and how safety records are retained.");

        addSectionCard(
                "1. Information We Collect & Why",
                "• Account & Identity: Name, email address, account role, and optional 2FA setup for account security.\n"
                        + "• Student Verification & Age: Birth date (required at sign-up to enforce minimum working age and under-18 safeguards; locked after verification) and school ID documents uploaded for admin verification.\n"
                        + "• Employer Verification: Business name, address, contact details, and business permits/registration documents.\n"
                        + "• Applications & Resumes: Cover letter, availability, expected rate, contact number, screening answers, uploaded or generated resume, and your privacy consent timestamp.\n"
                        + "• Schedule Data: Class schedule and availability used strictly on-device to calculate job matches and warn you about schedule conflicts.");

        addSectionCard(
                "2. Who Can See Your Information",
                "• Employers viewing your application can see your public student profile (school, course, year level, skills), your application details (cover letter, availability, expected rate, contact number, screening answers), your attached resume, and your Verified Student badge.\n"
                        + "• Employers NEVER see your private verification documents (school ID) or your class schedule / schedule conflict flags.\n"
                        + "• Administrators can review verification documents, job postings, misconduct reports, support threads, and audit logs to keep the platform safe.");

        addSectionCard(
                "3. Chat Message Retention for Safety Investigations",
                "• All in-app messages sent through Student Career Hub are retained permanently and cannot be edited or deleted after sending.\n"
                        + "• Conversations are accessible only to the conversation participants and platform administrators.\n"
                        + "• By platform policy, administrators open a conversation only when it is attached to a filed misconduct report for safety investigation.");

        addSectionCard(
                "4. Your Data Rights & Controls",
                "• You can inspect and update editable profile information, review your recorded consents, view or remove uploaded files, and submit an account deletion request at any time in My Data & Privacy.\n"
                        + "• When you remove a resume from your profile, previously submitted applications preserve the resume snapshot you shared with those employers.");

        binding.scrollLegalContent.scrollTo(0, 0);
    }

    private void renderTermsOfService() {
        binding.toolbar.setTitle(getString(R.string.terms_of_service_title));
        binding.layoutSectionsContainer.removeAllViews();

        addHeaderBanner(
                "Terms of Service — Student Career Hub",
                "Rules that govern job postings, student applications, zero-fee protections, and safe employment conduct.");

        addSectionCard(
                "1. Strict Zero-Fee & No-Deposit Rule",
                "• Employers must NEVER charge students application fees, registration fees, training deposits, uniform deposits, or advance payments.\n"
                        + "• Any employer or job posting requesting money or deposits violates these Terms and should be reported immediately using the Report button on the job, profile, or chat.");

        addSectionCard(
                "2. Verification & Account Accuracy",
                "• Students must verify their email address and complete admin school-ID verification before submitting job applications. Unverified students may browse jobs, view employer profiles, save jobs, and inspect match details.\n"
                        + "• Once a student account is verified, the student's birth date is locked against non-admin edits.\n"
                        + "• Employers must maintain accurate business details, undergo verification review, and submit job postings for admin approval before going live.");

        addSectionCard(
                "3. Working Age & Minor Safeguards",
                "• The minimum working age on Student Career Hub is 15 years old.\n"
                        + "• Applicants aged 15 to 17 are protected under DOLE / RA 9231 minor-work guidelines: maximum 8 hours/day, 40 hours/week, no work between 10:00 PM and 6:00 AM, and no hazardous jobs.\n"
                        + "• SPES job postings apply an upper age bound of 30 and remain subject to additional PESO eligibility requirements such as enrollment and family income.");

        addSectionCard(
                "4. Applications, Offers & Enforcement",
                "• Accepting an offer is blocked if it overlaps with your class schedule, a committed job, or another non-expired open offer.\n"
                        + "• Written offers require an expiration date and automatically expire once passed.\n"
                        + "• Fraudulent postings, harassment, unpaid compensation, or abusive behavior may result in job removal or account suspension. Suspended users may submit an appeal through the in-app support thread.");

        binding.scrollLegalContent.scrollTo(0, 0);
    }

    private void addHeaderBanner(@NonNull String title, @NonNull String subtitle) {
        float density = getResources().getDisplayMetrics().density;
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = Math.round(12 * density);
        card.setLayoutParams(params);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.primary_light));
        card.setRadius(14 * density);
        card.setCardElevation(0f);
        card.setStrokeColor(ContextCompat.getColor(this, R.color.primary));
        card.setStrokeWidth(Math.max(1, Math.round(density)));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int paddingPx = Math.round(16 * density);
        content.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(null, Typeface.BOLD);

        TextView tvSubtitle = new TextView(this);
        tvSubtitle.setText(subtitle);
        tvSubtitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvSubtitle.setTextSize(13f);
        tvSubtitle.setPadding(0, Math.round(6 * density), 0, 0);

        content.addView(tvTitle);
        content.addView(tvSubtitle);
        card.addView(content);
        binding.layoutSectionsContainer.addView(card);
    }

    private void addSectionCard(@NonNull String heading, @NonNull String body) {
        float density = getResources().getDisplayMetrics().density;
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = Math.round(12 * density);
        card.setLayoutParams(params);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.surface));
        card.setRadius(14 * density);
        card.setCardElevation(0f);
        card.setStrokeColor(ContextCompat.getColor(this, R.color.border));
        card.setStrokeWidth(Math.max(1, Math.round(density)));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int paddingPx = Math.round(16 * density);
        content.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        TextView tvHeading = new TextView(this);
        tvHeading.setText(heading);
        tvHeading.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvHeading.setTextSize(15f);
        tvHeading.setTypeface(null, Typeface.BOLD);

        TextView tvBody = new TextView(this);
        tvBody.setText(body);
        tvBody.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvBody.setTextSize(13.5f);
        tvBody.setLineSpacing(0f, 1.25f);
        tvBody.setPadding(0, Math.round(8 * density), 0, 0);

        content.addView(tvHeading);
        content.addView(tvBody);
        card.addView(content);
        binding.layoutSectionsContainer.addView(card);
    }
}
