package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentEmployerProfileBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.CloudinaryUploadUtil;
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

    private final ActivityResultLauncher<String[]> permitPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    uploadPermit(uri);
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
                new androidx.activity.OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (binding != null && binding.layoutSaveBar.getVisibility() == View.VISIBLE) {
                            new MaterialAlertDialogBuilder(requireContext())
                                    .setTitle("Unsaved Changes")
                                    .setMessage("You have unsaved profile changes. Discard them?")
                                    .setNegativeButton("Stay", null)
                                    .setPositiveButton("Discard", (d, w) -> {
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
        android.widget.ArrayAdapter<String> roleAdapter = new android.widget.ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                com.example.studentcareerhub.data.AppConstants.EMPLOYER_ROLES
        );
        binding.actvContactPersonRole.setAdapter(roleAdapter);
    }

    private void setupListeners() {
        binding.btnChangeLogo.setOnClickListener(v -> logoPickerLauncher.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        binding.btnUploadPermit.setOnClickListener(v ->
                permitPickerLauncher.launch(new String[]{
                        "application/pdf",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "image/*"
                }));

        binding.btnEditPersonal.setOnClickListener(v -> {
            personalEditing = !personalEditing;
            applyPersonalEditState();
        });

        binding.btnEditBusiness.setOnClickListener(v -> {
            businessEditing = !businessEditing;
            applyBusinessEditState();
        });

        android.text.TextWatcher dirtyWatcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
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
        binding.etAddress.addTextChangedListener(dirtyWatcher);
        binding.etContactNumber.addTextChangedListener(dirtyWatcher);

        binding.btnSaveProfile.setOnClickListener(v -> saveProfile());

        binding.btnLogout.setOnClickListener(v -> showLogoutConfirmation());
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
        binding.etAddress.setEnabled(businessEditing);
        binding.tilAddress.setEnabled(businessEditing);
        binding.etContactNumber.setEnabled(businessEditing);
        binding.tilContactNumber.setEnabled(businessEditing);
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
                        if (!TextUtils.isEmpty(employer.businessName)) {
                            binding.etBusinessName.setText(employer.businessName);
                        }
                        if (!TextUtils.isEmpty(employer.address)) {
                            binding.etAddress.setText(employer.address);
                        }
                        if (!TextUtils.isEmpty(employer.contactNumber)) {
                            binding.etContactNumber.setText(employer.contactNumber);
                        }
                        AvatarLoader.load(binding.ivBusinessLogo, employer.photoBase64, employer.logoUrl);
                        updateVerificationUi(employer.isVerified, employer.pendingVerification);
                    } else {
                        updateVerificationUi(false, false);
                    }
                    binding.layoutSaveBar.setVisibility(View.GONE);
                    isPopulating = false;
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void updateVerificationUi(boolean isVerified, boolean pendingVerification) {
        if (!isAdded() || binding == null) return;

        if (isVerified) {
            binding.chipVerificationBadge.setText("Verified");
            binding.chipVerificationBadge.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.verified)));
            binding.tvVerificationSubtitle.setText("Your business is verified and trusted by students.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
            binding.btnUploadPermit.setVisibility(View.GONE);
        } else if (pendingVerification) {
            binding.chipVerificationBadge.setText("Pending");
            binding.chipVerificationBadge.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.primary)));
            binding.tvVerificationSubtitle.setText("Your business permit is under review.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
            binding.btnUploadPermit.setVisibility(View.GONE);
        } else {
            binding.chipVerificationBadge.setText("Unverified");
            binding.chipVerificationBadge.setChipBackgroundColor(android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.text_secondary)));
            binding.tvVerificationSubtitle.setText("Upload your business permit to get a Verified badge.");
            binding.tvVerificationSubtitle.setVisibility(View.VISIBLE);
            binding.btnUploadPermit.setVisibility(View.VISIBLE);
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
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                            });
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), "Could not process selected image.");
                });
            }
        });
    }

    private void uploadPermit(Uri documentUri) {
        if (currentUid == null || !isAdded() || binding == null) return;
        android.content.ContentResolver resolver = requireContext().getContentResolver();
        String fileName = "permit_" + System.currentTimeMillis();
        try (android.database.Cursor cursor = resolver.query(documentUri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) fileName = cursor.getString(idx);
            }
        }
        if (!CloudinaryUploadUtil.isAcceptedDocument(resolver, documentUri, fileName, true)) {
            SnackbarHelper.showLong(binding.getRoot(), "Accepted formats: PDF, DOC, DOCX, JPG, PNG (max 5 MB).");
            return;
        }
        if (!CloudinaryUploadUtil.isConfigured()) {
            SnackbarHelper.showLong(binding.getRoot(), "Document upload is not configured yet.");
            return;
        }

        final String finalFileName = fileName;
        setLoading(true);

        uploadExecutor.execute(() -> {
            try {
                String secureUrl = CloudinaryUploadUtil.uploadDocument(resolver, documentUri, finalFileName);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || binding == null) return;
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("evidenceUrl", secureUrl);
                    updates.put("pendingVerification", true);

                    firestoreHelper.employerDoc(currentUid)
                            .set(updates, SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                updateVerificationUi(false, true);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.permit_uploaded));
                            })
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                            });
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    String msg = e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic);
                    SnackbarHelper.showLong(binding.getRoot(), msg);
                });
            }
        });
    }

    private void saveProfile() {
        if (currentUid == null || binding == null) return;

        String contactPersonName = binding.etContactPersonName.getText() != null
                ? binding.etContactPersonName.getText().toString().trim() : "";
        String contactPersonRole = binding.actvContactPersonRole.getText() != null
                ? binding.actvContactPersonRole.getText().toString().trim() : "";
        String businessName = binding.etBusinessName.getText() != null
                ? binding.etBusinessName.getText().toString().trim() : "";
        String address = binding.etAddress.getText() != null
                ? binding.etAddress.getText().toString().trim() : "";
        String contactNumber = binding.etContactNumber.getText() != null
                ? binding.etContactNumber.getText().toString().trim() : "";

        if (TextUtils.isEmpty(businessName)) {
            binding.tilBusinessName.setError("Business name is required");
            return;
        }
        binding.tilBusinessName.setError(null);

        if (!TextUtils.isEmpty(contactNumber) && !contactNumber.matches("^(09|\\+639)\\d{9}$")) {
            binding.tilContactNumber.setError("Enter a valid PH mobile number (e.g., 09171234567)");
            return;
        }
        binding.tilContactNumber.setError(null);

        setLoading(true);

        Map<String, Object> updates = new HashMap<>();
        updates.put("contactPersonName", contactPersonName);
        updates.put("contactPersonRole", contactPersonRole);
        updates.put("businessName", businessName);
        updates.put("address", address);
        updates.put("contactNumber", contactNumber);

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
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void showLogoutConfirmation() {
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout, (d, which) -> {
                    FirebaseAuth.getInstance().signOut();
                    navigateToLogin();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.error));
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
        binding.btnUploadPermit.setEnabled(!loading);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
