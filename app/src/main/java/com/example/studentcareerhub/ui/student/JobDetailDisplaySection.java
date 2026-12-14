package com.example.studentcareerhub.ui.student;

import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionJobDetailDisplayBinding;
import com.example.studentcareerhub.service.schedule.MinorSafeguardChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.ui.admin.ReportFormActivity;
import com.example.studentcareerhub.ui.employer.EmployerPublicProfileActivity;
import com.example.studentcareerhub.ui.employer.JobPostingRules;
import com.example.studentcareerhub.util.AuthHelper;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.MapTileHelper;
import com.google.android.material.chip.Chip;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.CopyrightOverlay;
import org.osmdroid.views.overlay.Marker;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Display section of {@link JobDetailActivity} (owned by Track D).
 * Renders job metadata, verification badge with explanation, no-fee notice,
 * report-job button, and clickable employer public profile link.
 */
public class JobDetailDisplaySection {

    private final AppCompatActivity activity;
    private final SectionJobDetailDisplayBinding binding;

    public JobDetailDisplaySection(
            @NonNull AppCompatActivity activity,
            @NonNull SectionJobDetailDisplayBinding binding) {
        this.activity = activity;
        this.binding = binding;
    }

    public void bindJobData(@NonNull Job job) {
        binding.tvJobTitle.setText(job.title != null ? job.title : "");
        binding.tvEmployerName.setText(!TextUtils.isEmpty(job.employerName) ? job.employerName : "Employer");

        updateVerificationBadge(job.isVerified);

        if (!TextUtils.isEmpty(job.employerId)) {
            View.OnClickListener openProfileListener = view ->
                    EmployerPublicProfileActivity.start(activity, job.employerId);
            binding.layoutEmployerRow.setOnClickListener(openProfileListener);
            binding.tvEmployerName.setOnClickListener(openProfileListener);
            binding.tvViewEmployerProfile.setVisibility(View.VISIBLE);
            refreshEmployerVerification(job.employerId);
        } else {
            binding.layoutEmployerRow.setOnClickListener(null);
            binding.tvViewEmployerProfile.setVisibility(View.GONE);
        }

        binding.tvSalary.setText(JobPostingRules.formatCompensation(job));
        binding.tvPostedDate.setText(job.createdAt != null
                ? "Posted " + DateUtil.getRelativeTime(job.createdAt)
                : "");

        bindTags(job);
        bindScheduleAndEligibility(job);

        binding.tvDescription.setText(job.description != null && !job.description.isEmpty()
                ? job.description
                : "No overview provided.");

        if (!TextUtils.isEmpty(job.responsibilities)) {
            binding.layoutResponsibilities.setVisibility(View.VISIBLE);
            binding.tvResponsibilities.setText(job.responsibilities);
        } else {
            binding.layoutResponsibilities.setVisibility(View.GONE);
        }

        if (!TextUtils.isEmpty(job.qualifications)) {
            binding.layoutQualifications.setVisibility(View.VISIBLE);
            binding.tvQualifications.setText(job.qualifications);
        } else {
            binding.layoutQualifications.setVisibility(View.GONE);
        }

        binding.tvLocation.setText(job.location != null && !job.location.isEmpty()
                ? job.location
                : "Location not specified");

        String currentUid = AuthHelper.getCurrentUid();
        boolean isOwnJob = !TextUtils.isEmpty(currentUid) && currentUid.equals(job.employerId);
        if (isOwnJob || TextUtils.isEmpty(job.jobId)) {
            binding.btnReportJob.setVisibility(View.GONE);
        } else {
            binding.btnReportJob.setVisibility(View.VISIBLE);
            binding.btnReportJob.setOnClickListener(view ->
                    ReportFormActivity.start(
                            activity,
                            AppConstants.REPORT_TARGET_JOB,
                            job.jobId,
                            null));
        }

        setupMiniMap(job);
    }

    private void updateVerificationBadge(boolean isVerified) {
        if (isVerified) {
            binding.ivVerifiedBadge.setVisibility(View.VISIBLE);
            binding.tvVerificationBadge.setText("Verified");
            binding.tvVerificationBadge.setTextColor(ContextCompat.getColor(activity, R.color.verified));
            binding.tvVerificationBadge.setBackgroundColor(
                    ContextCompat.getColor(activity, R.color.primary_light));
            binding.tvVerificationExplanation.setText(
                    "Verified — the admin reviewed the submitted business documents.");
        } else {
            binding.ivVerifiedBadge.setVisibility(View.GONE);
            binding.tvVerificationBadge.setText("Unverified");
            binding.tvVerificationBadge.setTextColor(
                    ContextCompat.getColor(activity, R.color.text_secondary));
            binding.tvVerificationBadge.setBackgroundColor(
                    ContextCompat.getColor(activity, R.color.border));
            binding.tvVerificationExplanation.setText(
                    "Unverified employer — business documents have not been reviewed yet.");
        }
    }

    private void refreshEmployerVerification(@NonNull String employerId) {
        FirestoreHelper.getInstance().employerDoc(employerId).get()
                .addOnSuccessListener(snapshot -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    Employer employer = snapshot.toObject(Employer.class);
                    if (employer == null) return;
                    String companyName = employer.getEffectiveCompanyName();
                    if (!companyName.isEmpty()) {
                        binding.tvEmployerName.setText(companyName);
                    }
                    boolean verified = AppConstants.VERIFICATION_VERIFIED
                            .equals(employer.getEffectiveVerificationStatus());
                    updateVerificationBadge(verified);
                });
    }

    private void bindTags(@NonNull Job job) {
        binding.chipGroupTags.removeAllViews();

        if (!TextUtils.isEmpty(job.jobType)) {
            addReadOnlyChip(JobPostingRules.jobTypeToLabel(job.jobType));
        }
        if (job.category != null && !job.category.trim().isEmpty()) {
            addReadOnlyChip(job.category.trim());
        }
        if (job.isHazardous) {
            addReadOnlyChip("18+ Hazardous");
        }
        for (String tag : job.getScheduleList()) {
            String trimmed = tag.trim();
            if (!trimmed.isEmpty()) {
                addReadOnlyChip(trimmed);
            }
        }
    }

    private void addReadOnlyChip(@NonNull String label) {
        Chip chip = new Chip(activity);
        chip.setText(label);
        chip.setClickable(false);
        chip.setCheckable(false);
        binding.chipGroupTags.addView(chip);
    }

    private void bindScheduleAndEligibility(@NonNull Job job) {
        Set<String> normalizedDays = ScheduleTimeUtil.normalizeDays(job.workDays);
        String daysText = !normalizedDays.isEmpty()
                ? ScheduleTimeUtil.joinDays(normalizedDays)
                : (!TextUtils.isEmpty(job.scheduleText) ? job.scheduleText : "Flexible / Not specified");
        String timeRange = ScheduleTimeUtil.formatDisplayRange(job.startTime, job.endTime);
        StringBuilder scheduleBuilder = new StringBuilder("Schedule: ").append(daysText);
        if (!TextUtils.isEmpty(timeRange)) {
            scheduleBuilder.append(" • ").append(timeRange);
        }
        if (job.hoursPerWeek > 0) {
            scheduleBuilder.append(String.format(Locale.US, " (%.1f hrs/wk)", job.hoursPerWeek));
        }
        binding.tvJobSchedule.setText(scheduleBuilder.toString());

        List<String> dateParts = new ArrayList<>();
        if (job.startDate != null || job.endDate != null) {
            String startLabel = job.startDate != null ? DateUtil.formatDate(job.startDate) : "TBD";
            String endLabel = job.endDate != null ? DateUtil.formatDate(job.endDate) : "Ongoing";
            dateParts.add("Work period: " + startLabel + " – " + endLabel);
        }
        if (job.applicationDeadline != null) {
            boolean passed = ScheduleTimeUtil.isDeadlinePassed(job.applicationDeadline, new Date());
            dateParts.add("Deadline: " + DateUtil.formatDate(job.applicationDeadline)
                    + (passed ? " (Closed for new applications)" : ""));
        }
        if (!dateParts.isEmpty()) {
            binding.tvJobDates.setVisibility(View.VISIBLE);
            binding.tvJobDates.setText(TextUtils.join("\n", dateParts));
        } else {
            binding.tvJobDates.setVisibility(View.GONE);
        }

        int slotsNeeded = Math.max(1, job.slotsNeeded);
        int slotsRemaining = Math.max(0, slotsNeeded - Math.max(0, job.slotsFilled));
        int effectiveMinAge = Math.max(AppConstants.MINIMUM_WORKING_AGE, job.minimumAge);
        StringBuilder eligibilityBuilder = new StringBuilder();
        eligibilityBuilder.append(String.format(Locale.US,
                "Slots: %d of %d remaining • Minimum age: %d",
                slotsRemaining, slotsNeeded, effectiveMinAge));
        if (job.maximumAge != null && job.maximumAge > 0) {
            eligibilityBuilder.append(" • Max age: ").append(job.maximumAge);
        }
        if (job.isHazardous) {
            eligibilityBuilder.append("\nHazardous work (RA 9231: 18+ only)");
        }
        if (JobPostingRules.isOjtJobType(job.jobType) && job.schoolEndorsementRequired) {
            eligibilityBuilder.append("\nSchool endorsement / MOA required");
        }
        if (JobPostingRules.isSpesJobType(job.jobType)) {
            eligibilityBuilder.append("\n").append(MinorSafeguardChecker.SPES_OTHER_CONDITIONS_NOTICE);
        }
        binding.tvJobSlotsAndAge.setText(eligibilityBuilder.toString());

        if (!TextUtils.isEmpty(job.region)) {
            binding.tvJobRegion.setVisibility(View.VISIBLE);
            binding.tvJobRegion.setText("Region: " + job.region);
        } else {
            binding.tvJobRegion.setVisibility(View.GONE);
        }
    }

    private void setupMiniMap(@NonNull Job job) {
        double lat = (job.latitude == 0.0 && job.longitude == 0.0) ? AppConstants.DEFAULT_LAT : job.latitude;
        double lng = (job.latitude == 0.0 && job.longitude == 0.0) ? AppConstants.DEFAULT_LNG : job.longitude;

        GeoPoint jobGeoPoint = new GeoPoint(lat, lng);
        binding.miniMapView.setTileSource(MapTileHelper.getDefaultTileSource());
        binding.miniMapView.setMultiTouchControls(false);
        binding.miniMapView.setOnTouchListener((v, event) -> true);
        binding.miniMapView.getController().setZoom(AppConstants.DETAIL_MAP_ZOOM);
        binding.miniMapView.getController().setCenter(jobGeoPoint);

        binding.miniMapView.getOverlays().clear();
        binding.miniMapView.getOverlays().add(new CopyrightOverlay(activity));
        Marker jobMarker = new Marker(binding.miniMapView);
        jobMarker.setPosition(jobGeoPoint);
        jobMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        jobMarker.setTitle(job.title != null ? job.title : "Job Location");
        binding.miniMapView.getOverlays().add(jobMarker);
        binding.miniMapView.invalidate();
    }

    public void onResume() {
        binding.miniMapView.onResume();
    }

    public void onPause() {
        binding.miniMapView.onPause();
    }

    public void onDestroy() {
        binding.miniMapView.onDetach();
    }
}
