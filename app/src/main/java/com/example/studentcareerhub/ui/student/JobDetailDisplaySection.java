package com.example.studentcareerhub.ui.student;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.databinding.SectionJobDetailDisplayBinding;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.MapTileHelper;
import com.google.android.material.chip.Chip;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.CopyrightOverlay;
import org.osmdroid.views.overlay.Marker;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Display section of {@link JobDetailActivity} (owned by Track D).
 * Renders job metadata, badges, no-fee notice, report-job button, and employer profile link.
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
        binding.tvEmployerName.setText(job.employerName != null ? job.employerName : "");

        if (job.isVerified) {
            binding.ivVerifiedBadge.setVisibility(View.VISIBLE);
            binding.tvVerificationBadge.setText("Verified");
            binding.tvVerificationBadge.setTextColor(ContextCompat.getColor(activity, R.color.verified));
            binding.tvVerificationBadge.setBackgroundColor(ContextCompat.getColor(activity, R.color.primary_light));
        } else {
            binding.ivVerifiedBadge.setVisibility(View.GONE);
            binding.tvVerificationBadge.setText("Unverified");
            binding.tvVerificationBadge.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
            binding.tvVerificationBadge.setBackgroundColor(ContextCompat.getColor(activity, R.color.border));
        }

        NumberFormat nf = NumberFormat.getInstance(new Locale("en", "PH"));
        binding.tvSalary.setText("₱" + nf.format(job.salary) + "/day");

        binding.tvPostedDate.setText(job.createdAt != null
                ? "Posted " + DateUtil.getRelativeTime(job.createdAt)
                : "");

        binding.chipGroupTags.removeAllViews();
        if (job.category != null && !job.category.trim().isEmpty()) {
            Chip categoryChip = new Chip(activity);
            categoryChip.setText(job.category);
            categoryChip.setClickable(false);
            categoryChip.setCheckable(false);
            binding.chipGroupTags.addView(categoryChip);
        }
        for (String tag : job.getScheduleList()) {
            String trimmed = tag.trim();
            if (!trimmed.isEmpty()) {
                Chip scheduleChip = new Chip(activity);
                scheduleChip.setText(trimmed);
                scheduleChip.setClickable(false);
                scheduleChip.setCheckable(false);
                binding.chipGroupTags.addView(scheduleChip);
            }
        }

        binding.tvDescription.setText(job.description != null && !job.description.isEmpty()
                ? job.description
                : "No description provided.");

        binding.tvLocation.setText(job.location != null && !job.location.isEmpty()
                ? job.location
                : "Location not specified");

        setupMiniMap(job);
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
