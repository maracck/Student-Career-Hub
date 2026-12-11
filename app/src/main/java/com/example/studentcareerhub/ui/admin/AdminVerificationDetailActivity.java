package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.databinding.ActivityAdminVerificationDetailBinding;
import com.example.studentcareerhub.databinding.DialogRejectVerificationBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.util.DateUtil;
import com.example.studentcareerhub.util.MapTileHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;

import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.overlay.CopyrightOverlay;
import org.osmdroid.views.overlay.Marker;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Admin detail screen to inspect an employer's verification request and approve or reject it
 * inside a Firestore transaction.
 */
public class AdminVerificationDetailActivity extends AppCompatActivity {

    public static final String EXTRA_EMPLOYER_ID = "extra_employer_id";

    private ActivityAdminVerificationDetailBinding binding;
    private FirebaseFirestore db;
    private String employerId;
    private Employer currentEmployer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminVerificationDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), getString(R.string.admin_review_title));

        db = FirebaseFirestore.getInstance();
        employerId = getIntent().getStringExtra(EXTRA_EMPLOYER_ID);
        if (TextUtils.isEmpty(employerId)) {
            finish();
            return;
        }

        binding.btnApprove.setOnClickListener(v -> confirmApprove());
        binding.btnReject.setOnClickListener(v -> showRejectDialog());
        binding.btnViewPermit.setOnClickListener(v -> openPermitUrl());

        verifyAdminAndLoad();
    }

    private void verifyAdminAndLoad() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            redirectToLogin();
            return;
        }
        db.collection(AppConstants.COL_USERS)
                .document(currentUser.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!doc.exists() || !AppConstants.ROLE_ADMIN.equals(doc.getString("role"))) {
                        FirebaseAuth.getInstance().signOut();
                        redirectToLogin();
                        return;
                    }
                    loadEmployerDetails();
                    loadVerificationHistory();
                })
                .addOnFailureListener(e -> SnackbarHelper.show(
                        binding.getRoot(), "Failed to verify admin permissions."));
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadEmployerDetails() {
        db.collection(AppConstants.COL_EMPLOYERS)
                .document(employerId)
                .get()
                .addOnSuccessListener(doc -> {
                    if (isFinishing() || isDestroyed() || !doc.exists()) return;
                    currentEmployer = doc.toObject(Employer.class);
                    if (currentEmployer == null) return;
                    currentEmployer.uid = doc.getId();
                    bindEmployer(currentEmployer);
                })
                .addOnFailureListener(e -> SnackbarHelper.show(
                        binding.getRoot(), "Failed to load employer details."));
    }

    private void bindEmployer(@NonNull Employer employer) {
        String name = !TextUtils.isEmpty(employer.businessName)
                ? employer.businessName
                : "Unnamed Business";
        binding.tvBusinessName.setText(name);

        String status = employer.getEffectiveVerificationStatus();
        binding.chipStatus.setText(status);

        binding.tvSubmittedAt.setText(employer.verificationSubmittedAt != null
                ? "Submitted " + DateUtil.formatDate(employer.verificationSubmittedAt)
                : "Not submitted yet");

        if (AppConstants.VERIFICATION_REJECTED.equals(status)
                && !TextUtils.isEmpty(employer.rejectionReason)) {
            binding.tvRejectionReason.setVisibility(View.VISIBLE);
            binding.tvRejectionReason.setText("Rejection reason: " + employer.rejectionReason);
        } else {
            binding.tvRejectionReason.setVisibility(View.GONE);
        }

        String address = employer.getDisplayAddress();
        binding.tvAddress.setText("Address: " + (!address.isEmpty() ? address : "Not provided"));

        String contactPerson = !TextUtils.isEmpty(employer.contactPersonName)
                ? employer.contactPersonName : "Not provided";
        String contactRole = !TextUtils.isEmpty(employer.contactPersonRole)
                ? " (" + employer.contactPersonRole + ")" : "";
        binding.tvContactPerson.setText("Contact Person: " + contactPerson + contactRole);

        binding.tvContactNumber.setText("Contact Number: "
                + (!TextUtils.isEmpty(employer.contactNumber) ? employer.contactNumber : "Not provided"));

        boolean hasPermit = !TextUtils.isEmpty(employer.evidenceUrl);
        binding.btnViewPermit.setEnabled(hasPermit);
        binding.btnViewPermit.setText(hasPermit
                ? getString(R.string.admin_view_permit)
                : getString(R.string.admin_no_permit));

        binding.layoutDecisionBar.setVisibility(
                AppConstants.VERIFICATION_PENDING.equals(status) ? View.VISIBLE : View.GONE);

        setupReadOnlyMap(employer);
    }

    private void setupReadOnlyMap(@NonNull Employer employer) {
        double lat = (employer.latitude == 0.0 && employer.longitude == 0.0)
                ? AppConstants.DEFAULT_LAT : employer.latitude;
        double lng = (employer.latitude == 0.0 && employer.longitude == 0.0)
                ? AppConstants.DEFAULT_LNG : employer.longitude;

        GeoPoint pin = new GeoPoint(lat, lng);
        binding.mapView.setTileSource(MapTileHelper.getDefaultTileSource());
        binding.mapView.setMultiTouchControls(false);
        binding.mapView.setOnTouchListener((v, event) -> true);
        binding.mapView.getController().setZoom(AppConstants.DETAIL_MAP_ZOOM);
        binding.mapView.getController().setCenter(pin);

        binding.mapView.getOverlays().clear();
        binding.mapView.getOverlays().add(new CopyrightOverlay(this));

        Marker marker = new Marker(binding.mapView);
        marker.setPosition(pin);
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        marker.setTitle(!TextUtils.isEmpty(employer.businessName)
                ? employer.businessName : "Business Location");
        binding.mapView.getOverlays().add(marker);
        binding.mapView.invalidate();
    }

    private void loadVerificationHistory() {
        db.collection(AppConstants.COL_EMPLOYERS)
                .document(employerId)
                .collection(AppConstants.COL_VERIFICATION_HISTORY)
                .orderBy("reviewedAt", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (snapshots.isEmpty()) {
                        binding.tvHistoryList.setText(R.string.admin_no_history);
                        return;
                    }
                    StringBuilder sb = new StringBuilder();
                    for (DocumentSnapshot doc : snapshots.getDocuments()) {
                        String status = doc.getString("status");
                        Date reviewedAt = doc.getDate("reviewedAt");
                        String reason = doc.getString("reason");
                        if (sb.length() > 0) sb.append("\n\n");
                        sb.append(status != null ? status : "UNKNOWN");
                        if (reviewedAt != null) {
                            sb.append(" • ").append(DateUtil.formatDate(reviewedAt));
                        }
                        if (!TextUtils.isEmpty(reason)) {
                            sb.append("\nReason: ").append(reason);
                        }
                    }
                    binding.tvHistoryList.setText(sb.toString());
                });
    }

    private void openPermitUrl() {
        if (currentEmployer == null || TextUtils.isEmpty(currentEmployer.evidenceUrl)) {
            SnackbarHelper.show(binding.getRoot(), "No business permit URL available.");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(currentEmployer.evidenceUrl));
            startActivity(intent);
        } catch (Exception e) {
            SnackbarHelper.show(binding.getRoot(), "Could not open business permit link.");
        }
    }

    private void confirmApprove() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Approve verification?")
                .setMessage("This will mark the business as Verified and notify the employer.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.admin_approve, (d, w) -> submitDecision(true, null))
                .show();
    }

    private void showRejectDialog() {
        DialogRejectVerificationBinding dialogBinding =
                DialogRejectVerificationBinding.inflate(getLayoutInflater());

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Reject verification")
                .setView(dialogBinding.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.admin_reject, null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String selectedChipText = "";
            int checkedId = dialogBinding.chipGroupReasons.getCheckedChipId();
            if (checkedId != View.NO_ID) {
                Chip chip = dialogBinding.chipGroupReasons.findViewById(checkedId);
                if (chip != null && chip.getText() != null) {
                    selectedChipText = chip.getText().toString().trim();
                }
            }
            String note = dialogBinding.etNote.getText() != null
                    ? dialogBinding.etNote.getText().toString().trim() : "";

            String finalReason;
            if (!selectedChipText.isEmpty() && !note.isEmpty()) {
                finalReason = selectedChipText + " - " + note;
            } else if (!selectedChipText.isEmpty()) {
                finalReason = selectedChipText;
            } else {
                finalReason = note;
            }

            if (finalReason.isEmpty()) {
                dialogBinding.tilNote.setError("Select a reason or enter a note");
                return;
            }
            dialogBinding.tilNote.setError(null);
            dialog.dismiss();
            submitDecision(false, finalReason);
        }));

        dialog.show();
    }

    private void submitDecision(boolean approved, String rejectionReason) {
        FirebaseUser admin = FirebaseAuth.getInstance().getCurrentUser();
        if (admin == null) return;

        setDecisionButtonsEnabled(false);

        final DocumentReference employerRef = db.collection(AppConstants.COL_EMPLOYERS).document(employerId);
        final DocumentReference historyRef = employerRef
                .collection(AppConstants.COL_VERIFICATION_HISTORY)
                .document();
        final DocumentReference notifRef = db.collection(AppConstants.COL_NOTIFICATIONS).document();
        final String targetStatus = approved
                ? AppConstants.VERIFICATION_VERIFIED
                : AppConstants.VERIFICATION_REJECTED;
        final Date now = new Date();

        db.runTransaction(transaction -> {
            DocumentSnapshot snapshot = transaction.get(employerRef);
            if (!snapshot.exists()) {
                throw new IllegalStateException("Employer record not found.");
            }
            Employer latest = snapshot.toObject(Employer.class);
            if (latest == null
                    || !AppConstants.VERIFICATION_PENDING.equals(latest.getEffectiveVerificationStatus())) {
                throw new IllegalStateException("STATUS_CHANGED");
            }

            Map<String, Object> employerUpdates = new HashMap<>();
            employerUpdates.put("verificationStatus", targetStatus);
            employerUpdates.put("isVerified", approved);
            employerUpdates.put("pendingVerification", false);
            employerUpdates.put("reviewedBy", admin.getUid());
            employerUpdates.put("reviewedAt", now);
            if (approved) {
                employerUpdates.put("verifiedAt", now);
                employerUpdates.put("rejectionReason", "");
            } else {
                employerUpdates.put("rejectionReason", rejectionReason);
            }
            transaction.update(employerRef, employerUpdates);

            Map<String, Object> historyEntry = new HashMap<>();
            historyEntry.put("status", targetStatus);
            historyEntry.put("adminId", admin.getUid());
            historyEntry.put("reason", rejectionReason != null ? rejectionReason : "");
            historyEntry.put("reviewedAt", now);
            historyEntry.put("businessName", latest.businessName != null ? latest.businessName : "");
            historyEntry.put("address", latest.getDisplayAddress());
            historyEntry.put("evidenceUrl", latest.evidenceUrl != null ? latest.evidenceUrl : "");
            transaction.set(historyRef, historyEntry);

            Map<String, Object> notification = new HashMap<>();
            notification.put("userId", employerId);
            notification.put("type", "STATUS_CHANGE");
            notification.put("title", approved
                    ? "Business Verification Approved"
                    : "Business Verification Rejected");
            notification.put("body", approved
                    ? "Your business is now verified. Students will see your Verified badge."
                    : "Your verification was rejected: " + rejectionReason);
            notification.put("read", false);
            notification.put("createdAt", now);
            Map<String, Object> notifData = new HashMap<>();
            notifData.put("verificationStatus", targetStatus);
            notification.put("data", notifData);
            transaction.set(notifRef, notification);

            return null;
        }).addOnSuccessListener(unused -> {
            if (isFinishing() || isDestroyed()) return;
            SnackbarHelper.show(binding.getRoot(),
                    approved ? "Employer verified." : "Employer application rejected.");
            loadEmployerDetails();
            loadVerificationHistory();
        }).addOnFailureListener(e -> {
            if (isFinishing() || isDestroyed()) return;
            setDecisionButtonsEnabled(true);
            if (e.getMessage() != null && e.getMessage().contains("STATUS_CHANGED")) {
                SnackbarHelper.showLong(
                        binding.getRoot(),
                        "Application status changed (for example, withdrawn). Refreshing.");
                loadEmployerDetails();
            } else {
                SnackbarHelper.showLong(
                        binding.getRoot(), "Action failed: " + e.getMessage());
            }
        });
    }

    private void setDecisionButtonsEnabled(boolean enabled) {
        binding.btnApprove.setEnabled(enabled);
        binding.btnReject.setEnabled(enabled);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding.mapView != null) {
            binding.mapView.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (binding.mapView != null) {
            binding.mapView.onPause();
        }
    }
}
