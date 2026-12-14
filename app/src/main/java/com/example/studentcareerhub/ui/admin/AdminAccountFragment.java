package com.example.studentcareerhub.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.FragmentAdminAccountBinding;
import com.example.studentcareerhub.ui.auth.MfaEnrollmentActivity;
import com.example.studentcareerhub.ui.auth.MyDataActivity;
import com.example.studentcareerhub.util.AuthHelper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Admin account tab showing profile details and sign-out action.
 */
public class AdminAccountFragment extends Fragment {

    private FragmentAdminAccountBinding binding;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminAccountBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        loadAdminProfile();

        binding.btnManageMfa.setOnClickListener(v ->
                MfaEnrollmentActivity.start(requireContext(), AppConstants.ROLE_ADMIN, false, false));

        binding.btnAdminMyData.setOnClickListener(v ->
                MyDataActivity.start(requireContext()));

        binding.btnSignOut.setOnClickListener(v -> {
            AuthHelper.signOut(requireContext());
            requireActivity().finish();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadAdminProfile();
    }

    private void loadAdminProfile() {
        if (!isAdded() || binding == null) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        binding.tvAdminEmail.setText(user.getEmail() != null ? user.getEmail() : "");
        String emailState = user.isEmailVerified() ? "Verified" : "Not verified";

        FirebaseFirestore.getInstance()
                .collection(AppConstants.COL_USERS)
                .document(user.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (!isAdded() || binding == null || !doc.exists()) return;
                    String name = doc.getString("name");
                    String email = doc.getString("email");
                    boolean mfaEnabled = Boolean.TRUE.equals(doc.getBoolean("mfaEnabled"));
                    binding.tvAdminName.setText(name != null && !name.isEmpty() ? name : "Admin");
                    if (email != null && !email.isEmpty()) {
                        binding.tvAdminEmail.setText(email);
                    }
                    binding.tvAdminSecurityStatus.setText(
                            "Email: " + emailState + "  •  2FA: " + (mfaEnabled ? "Enabled" : "Required"));
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
