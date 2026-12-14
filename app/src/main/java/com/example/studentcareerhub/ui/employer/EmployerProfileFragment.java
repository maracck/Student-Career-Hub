package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentEmployerProfileBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.ui.auth.MyDataActivity;
import com.example.studentcareerhub.ui.auth.VerificationSubmissionActivity;
import com.example.studentcareerhub.ui.support.HelpActivity;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.ImageEncodingUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EmployerProfileFragment extends Fragment {

    private FragmentEmployerProfileBinding binding;
    private FirestoreHelper firestoreHelper;
    private String currentUid;
    private boolean isPopulating = false;
    private boolean personalEditing = false;
    private boolean businessEditing = false;

    private final ExecutorService uploadExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<PickVisualMediaRequest> logoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    uploadLogo(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentEmployerProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        firestoreHelper = FirestoreHelper.getInstance();
        currentUid = firestoreHelper.getCurrentUid();

        if (currentUid == null) {
            navigateToLogin();
            return;
        }

        setupRoleDropdown();
        setupListeners();
        applyPersonalEditState();
        applyBusinessEditState();
        loadProfileData();
        setupUnsavedChangesGuard();
    }

    private void setupUnsavedChangesGuard() {
        requireActivity().getOnBackPressedDispatcher().addCallback(
                getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (binding != null && binding.layoutSaveBar.getVisibility() == View.VISIBLE) {
                            new MaterialAlertDialogBuilder(requireContext())
                                    .setTitle("Unsaved Changes")
                                    .setMessage("You have unsaved profile changes. Discard them?")
                                    .setNegativeButton("Stay", null)
                                    .setPositiveButton("Discard", (dialog, which) -> {
                                        binding.layoutSaveBar.setVisibility(View.GONE);
                                        setEnabled(false);
                                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
                                    })
                                    .show();
                        } else {
                            setEnabled(false);
                            requireActivity().getOnBackPressedDispatcher().onBackPressed();
                        }
                    }
                });
    }

    private void setupRoleDropdown() {
        ArrayAdapter<String> roleAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                AppConstants.EMPLOYER_ROLES
        );
        binding.actvContactPersonRole.setAdapter(roleAdapter);
    }

    private void setupListeners() {
        binding.btnChangeLogo.setOnClickListener(view -> logoPickerLauncher.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        binding.btnPreviewPublicProfile.setOnClickListener(view ->
                EmployerPublicProfileActivity.start(requireContext(), currentUid));

        binding.btnRowVerification.setOnClickListener(view ->
                VerificationSubmissionActivity.start(requireContext()));
        binding.btnRowMyData.setOnClickListener(view ->
                MyDataActivity.start(requireContext()));
        binding.btnRowHelp.setOnClickListener(view ->
                HelpActivity.start(requireContext()));

        binding.btnEditPersonal.setOnClickListener(view -> {
            personalEditing = !personalEditing;
            applyPersonalEditState();
        });

        binding.btnEditBusiness.setOnClickListener(view -> {
            businessEditing = !businessEditing;
            applyBusinessEditState();
        });

        TextWatcher dirtyWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (!isPopulating && binding != null) {
                    binding.layoutSaveBar.setVisibility(View.VISIBLE);
                }
            }
        };
        binding.etContactPersonName.addTextChangedListener(dirtyWatcher);
        binding.actvContactPersonRole.setOnItemClickListener((parent, view, position, id) -> {
            if (!isPopulating && binding != null) {
                binding.layoutSaveBar.setVisibility(View.VISIBLE);
            }
        });
        binding.etBusinessName.addTextChangedListener(dirtyWatcher);
        binding.etAddressStreet.addTextChangedListener(dirtyWatcher);
        binding.etAddressBarangay.addTextChangedListener(dirtyWatcher);
        binding.etAddressCity.addTextChangedListener(dirtyWatcher);
        binding.etAddressProvince.addTextChangedListener(dirtyWatcher);
        binding.etContactNumber.addTextChangedListener(dirtyWatcher);
        binding.etCompanyDescription.addTextChangedListener(dirtyWatcher);

        binding.btnSaveProfile.setOnClickListener(view -> saveProfile());
        binding.btnLogout.setOnClickListener(view -> showLogoutConfirmation());
    }

    private void applyPersonalEditState() {
        if (binding == null) return;
        binding.etContactPersonName.setEnabled(personalEditing);
        binding.tilContactPersonName.setEnabled(personalEditing);
        binding.actvContactPersonRole.setEnabled(personalEditing);
        binding.tilContactPersonRole.setEnabled(personalEditing);
        if (personalEditing) {
            setupRoleDropdown();
            if (binding.actvContactPersonRole.getText() != null) {
                binding.actvContactPersonRole.setText(
                        binding.actvContactPersonRole.getText().toString(), false);
            }
        }
        binding.btnEditPersonal.setText(personalEditing ? "Done" : "Edit");
    }

    private void applyBusinessEditState() {
        if (binding == null) return;
        binding.etBusinessName.setEnabled(businessEditing);
        binding.tilBusinessName.setEnabled(businessEditing);
        binding.etAddressStreet.setEnabled(businessEditing);
        binding.tilAddressStreet.setEnabled(businessEditing);
        binding.etAddressBarangay.setEnabled(businessEditing);
        binding.tilAddressBarangay.setEnabled(businessEditing);
        binding.etAddressCity.setEnabled(businessEditing);
        binding.tilAddressCity.setEnabled(businessEditing);
        binding.etAddressProvince.setEnabled(businessEditing);
        binding.tilAddressProvince.setEnabled(businessEditing);
        binding.etContactNumber.setEnabled(businessEditing);
        binding.tilContactNumber.setEnabled(businessEditing);
        binding.etCompanyDescription.setEnabled(businessEditing);
        binding.tilCompanyDescription.setEnabled(businessEditing);
        binding.btnEditBusiness.setText(businessEditing ? "Done" : "Edit");
    }

    private void loadProfileData() {
        setLoading(true);

        firestoreHelper.userDoc(currentUid).get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded() || binding == null) return;
                    User user = snapshot.toObject(User.class);
                    if (user != null && !TextUtils.isEmpty(user.email)) {
                        binding.tvEmployerEmail.setText(user.email);
                    }
                });

        firestoreHelper.employerDoc(currentUid).get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);

                    Employer employer = snapshot.toObject(Employer.class);
                    isPopulating = true;
                    if (employer != null) {
                        if (!TextUtils.isEmpty(employer.contactPersonName)) {
                            binding.etContactPersonName.setText(employer.contactPersonName);
                        }
                        if (!TextUtils.isEmpty(employer.contactPersonRole)) {
                            binding.actvContactPersonRole.setText(employer.contactPersonRole, false);
                        }
                        String effectiveCompany = employer.getEffectiveCompanyName();
                        if (!effectiveCompany.isEmpty()) {
                            binding.etBusinessName.setText(effectiveCompany);
                        }

                        boolean hasStructuredAddress = !TextUtils.isEmpty(employer.addressStreet)
                                || !TextUtils.isEmpty(employer.addressBarangay)
                                || !TextUtils.isEmpty(employer.addressCity)
                                || !TextUtils.isEmpty(employer.addressProvince);
                        if (hasStructuredAddress) {
                            binding.etAddressStreet.setText(safeText(employer.addressStreet));
                            binding.etAddressBarangay.setText(safeText(employer.addressBarangay));
                            binding.etAddressCity.setText(safeText(employer.addressCity));
                            binding.etAddressProvince.setText(safeText(employer.addressProvince));
                        } else if (!TextUtils.isEmpty(employer.address)) {
                            binding.etAddressStreet.setText(employer.address);
                        }

                        if (!TextUtils.isEmpty(employer.contactNumber)) {
                            binding.etContactNumber.setText(employer.contactNumber);
                        }
                        if (!TextUtils.isEmpty(employer.description)) {
                            binding.etCompanyDescription.setText(employer.description);
                        }
                        AvatarLoader.load(binding.ivBusinessLogo, employer.photoBase64, employer.logoUrl);
                        updateVerificationUi(employer);
                    } else {
                        updateVerificationUi(null);
                    }
                    binding.layoutSaveBar.setVisibility(View.GONE);
                    isPopulating = false;
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void updateVerificationUi(@Nullable Employer employer) {
        if (!isAdded() || binding == null) return;

        String verificationStatus = employer != null
                ? employer.getEffectiveVerificationStatus()
                : AppConstants.VERIFICATION_UNVERIFIED;

        if (AppConstants.VERIFICATION_VERIFIED.equals(verificationStatus)) {
            binding.chipVerificationBadge.setText("Verified");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.verified)));
            binding.tvVerificationSubtitle.setText(
                    "Verified — the admin reviewed the submitted business documents.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
        } else if (AppConstants.VERIFICATION_PENDING.equals(verificationStatus)) {
            binding.chipVerificationBadge.setText("Pending");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.primary)));
            binding.tvVerificationSubtitle.setText("Your business documents are under review.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
        } else if (AppConstants.VERIFICATION_REJECTED.equals(verificationStatus)) {
            binding.chipVerificationBadge.setText("Rejected");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.error)));
            String reason = employer != null && !TextUtils.isEmpty(employer.rejectionReason)
                    ? "Rejected: " + employer.rejectionReason + ". Re-submit documents in Verification below."
                    : "Verification was rejected. Open Verification below to resubmit your documents.";
            binding.tvVerificationSubtitle.setText(reason);
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
        } else {
            binding.chipVerificationBadge.setText("Unverified");
            binding.chipVerificationBadge.setChipBackgroundColor(ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.text_secondary)));
            binding.tvVerificationSubtitle.setText(
                    "Open Verification below to submit your business documents.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
        }
    }

    private void uploadLogo(Uri imageUri) {
        if (currentUid == null || !isAdded() || binding == null) return;
        setLoading(true);
        android.content.ContentResolver resolver = requireContext().getContentResolver();

        uploadExecutor.execute(() -> {
            try {
                String base64 = ImageEncodingUtil.encodeImageToBase64(resolver, imageUri);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || binding == null) return;
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("photoBase64", base64);

                    firestoreHelper.employerDoc(currentUid)
                            .set(updates, SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                AvatarLoader.load(binding.ivBusinessLogo, base64, null);
                                SnackbarHelper.show(binding.getRoot(), "Logo updated");
                            })
                            .addOnFailureListener(exception -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                            });
                });
            } catch (Exception exception) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), "Could not process selected image.");
                });
            }
        });
    }

    private void saveProfile() {
        if (currentUid == null || binding == null) return;

        String contactPersonName = getTrimmedText(binding.etContactPersonName.getText());
        String contactPersonRole = getTrimmedText(binding.actvContactPersonRole.getText());
        String companyName = getTrimmedText(binding.etBusinessName.getText());
        String addressStreet = getTrimmedText(binding.etAddressStreet.getText());
        String addressBarangay = getTrimmedText(binding.etAddressBarangay.getText());
        String addressCity = getTrimmedText(binding.etAddressCity.getText());
        String addressProvince = getTrimmedText(binding.etAddressProvince.getText());
        String contactNumber = getTrimmedText(binding.etContactNumber.getText());
        String companyDescription = getTrimmedText(binding.etCompanyDescription.getText());

        boolean valid = true;
        if (TextUtils.isEmpty(companyName)) {
            binding.tilBusinessName.setError("Company name is required");
            valid = false;
        } else {
            binding.tilBusinessName.setError(null);
        }

        if (TextUtils.isEmpty(addressBarangay)) {
            binding.tilAddressBarangay.setError("Barangay is required");
            valid = false;
        } else {
            binding.tilAddressBarangay.setError(null);
        }

        if (TextUtils.isEmpty(addressCity)) {
            binding.tilAddressCity.setError("Town / City is required");
            valid = false;
        } else {
            binding.tilAddressCity.setError(null);
        }

        if (TextUtils.isEmpty(addressProvince)) {
            binding.tilAddressProvince.setError("Province is required");
            valid = false;
        } else {
            binding.tilAddressProvince.setError(null);
        }

        if (!TextUtils.isEmpty(contactNumber) && !contactNumber.matches("^(09|\\+639)\\d{9}$")) {
            binding.tilContactNumber.setError("Enter a valid PH mobile number (e.g., 09171234567)");
            valid = false;
        } else {
            binding.tilContactNumber.setError(null);
        }

        if (!valid) return;

        String fullAddress = JobPostingRules.buildStructuredAddress(
                addressStreet, addressBarangay, addressCity, addressProvince);

        setLoading(true);

        Map<String, Object> updates = new HashMap<>();
        updates.put("contactPersonName", contactPersonName);
        updates.put("contactPersonRole", contactPersonRole);
        updates.put("companyName", companyName);
        updates.put("businessName", companyName);
        updates.put("addressStreet", addressStreet);
        updates.put("addressBarangay", addressBarangay);
        updates.put("addressCity", addressCity);
        updates.put("addressProvince", addressProvince);
        updates.put("fullAddress", fullAddress);
        updates.put("address", fullAddress);
        updates.put("contactNumber", contactNumber);
        updates.put("description", companyDescription);

        firestoreHelper.employerDoc(currentUid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    personalEditing = false;
                    businessEditing = false;
                    applyPersonalEditState();
                    applyBusinessEditState();
                    binding.layoutSaveBar.setVisibility(View.GONE);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.profile_saved));
                })
                .addOnFailureListener(exception -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void showLogoutConfirmation() {
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout, (dialogInterface, which) -> {
                    FirebaseAuth.getInstance().signOut();
                    navigateToLogin();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setTextColor(ContextCompat.getColor(requireContext(), R.color.error));
    }

    private void navigateToLogin() {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        requireActivity().finish();
    }

    private void setLoading(boolean loading) {
        if (binding == null) return;
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSaveProfile.setEnabled(!loading);
        binding.btnChangeLogo.setEnabled(!loading);
        binding.btnPreviewPublicProfile.setEnabled(!loading);
    }

    @NonNull
    private static String safeText(@Nullable String value) {
        return value != null ? value.trim() : "";
    }

    @NonNull
    private static String getTrimmedText(@Nullable CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
