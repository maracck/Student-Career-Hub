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
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentEmployerProfileBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.HashMap;
import java.util.Map;

public class EmployerProfileFragment extends Fragment {

    private FragmentEmployerProfileBinding binding;
    private FirestoreHelper firestoreHelper;
    private String currentUid;
    private boolean isPopulating = false;
    private boolean businessEditing = false;

    private final ActivityResultLauncher<String> logoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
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

        setupListeners();
        applyBusinessEditState();
        loadProfileData();
    }

    private void setupListeners() {
        binding.btnChangeLogo.setOnClickListener(v -> logoPickerLauncher.launch("image/*"));

        binding.btnUploadPermit.setOnClickListener(v ->
                permitPickerLauncher.launch(new String[]{"application/pdf", "image/*"}));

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
        binding.etBusinessName.addTextChangedListener(dirtyWatcher);
        binding.etAddress.addTextChangedListener(dirtyWatcher);
        binding.etContactNumber.addTextChangedListener(dirtyWatcher);

        binding.btnSaveProfile.setOnClickListener(v -> saveProfile());

        binding.btnLogout.setOnClickListener(v -> showLogoutConfirmation());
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
                        if (!TextUtils.isEmpty(employer.businessName)) {
                            binding.etBusinessName.setText(employer.businessName);
                        }
                        if (!TextUtils.isEmpty(employer.address)) {
                            binding.etAddress.setText(employer.address);
                        }
                        if (!TextUtils.isEmpty(employer.contactNumber)) {
                            binding.etContactNumber.setText(employer.contactNumber);
                        }
                        if (!TextUtils.isEmpty(employer.logoUrl)) {
                            loadLogoImage(employer.logoUrl);
                        }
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
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private void loadLogoImage(String logoUrl) {
        if (!isAdded() || binding == null) return;
        Glide.with(this)
                .load(logoUrl)
                .circleCrop()
                .placeholder(R.drawable.ic_person)
                .error(R.drawable.ic_person)
                .into(binding.ivBusinessLogo);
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
        if (currentUid == null) return;
        setLoading(true);

        StorageReference logoRef = FirebaseStorage.getInstance()
                .getReference("logos/" + currentUid + "/logo.jpg");

        logoRef.putFile(imageUri)
                .continueWithTask(task -> {
                    if (!task.isSuccessful() && task.getException() != null) {
                        throw task.getException();
                    }
                    return logoRef.getDownloadUrl();
                })
                .addOnSuccessListener(downloadUri -> {
                    String logoUrl = downloadUri.toString();
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("logoUrl", logoUrl);

                    firestoreHelper.employerDoc(currentUid)
                            .set(updates, SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                loadLogoImage(logoUrl);
                                Toast.makeText(requireContext(), "Logo updated", Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                            });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private void uploadPermit(Uri documentUri) {
        if (currentUid == null) return;
        setLoading(true);

        StorageReference permitRef = FirebaseStorage.getInstance()
                .getReference("permits/" + currentUid + "/permit");

        permitRef.putFile(documentUri)
                .continueWithTask(task -> {
                    if (!task.isSuccessful() && task.getException() != null) {
                        throw task.getException();
                    }
                    return permitRef.getDownloadUrl();
                })
                .addOnSuccessListener(downloadUri -> {
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("evidenceUrl", downloadUri.toString());
                    updates.put("pendingVerification", true);

                    firestoreHelper.employerDoc(currentUid)
                            .set(updates, SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                updateVerificationUi(false, true);
                                Toast.makeText(requireContext(), R.string.permit_uploaded, Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (!isAdded() || binding == null) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                            });
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private void saveProfile() {
        if (currentUid == null || binding == null) return;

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
        updates.put("businessName", businessName);
        updates.put("address", address);
        updates.put("contactNumber", contactNumber);

        firestoreHelper.employerDoc(currentUid)
                .set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    businessEditing = false;
                    applyBusinessEditState();
                    binding.layoutSaveBar.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), R.string.profile_saved, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    if (!isAdded() || binding == null) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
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
