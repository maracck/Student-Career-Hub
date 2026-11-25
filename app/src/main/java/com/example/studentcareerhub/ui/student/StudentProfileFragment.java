package com.example.studentcareerhub.ui.student;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.FragmentStudentProfileBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import com.example.studentcareerhub.util.ProfileCompletionUtil;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StudentProfileFragment extends Fragment {

    private static final String[] YEAR_LEVELS = {
            "1st Year",
            "2nd Year",
            "3rd Year",
            "4th Year",
            "5th Year / Irregular"
    };

    private FragmentStudentProfileBinding binding;
    private FirestoreHelper firestoreHelper;
    private String uid;

    private final List<String> skillsList = new ArrayList<>();
    private String currentResumeUrl = "";
    private Student currentStudent = new Student();

    private final ActivityResultLauncher<String[]> resumePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleResumeSelected);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentStudentProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        firestoreHelper = FirestoreHelper.getInstance();
        uid = firestoreHelper.getCurrentUid();
        if (uid == null) {
            navigateToLogin();
            return;
        }

        setupYearLevelDropdown();
        setupScheduleChips();
        setupListeners();
        loadProfileData();
    }

    private void setupYearLevelDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                YEAR_LEVELS
        );
        binding.actvYearLevel.setAdapter(adapter);
    }

    private void setupScheduleChips() {
        binding.cgAvailability.removeAllViews();
        for (String tag : AppConstants.SCHEDULE_TAGS) {
            Chip chip = new Chip(requireContext());
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            binding.cgAvailability.addView(chip);
        }
    }

    private void setupListeners() {
        binding.btnAddSkill.setOnClickListener(v -> addSkillFromInput());
        binding.etSkill.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addSkillFromInput();
                return true;
            }
            return false;
        });

        binding.btnUploadResume.setOnClickListener(v ->
                resumePickerLauncher.launch(new String[]{"application/pdf", "image/*"}));

        binding.btnSaveProfile.setOnClickListener(v -> saveProfile());
        binding.btnSignOut.setOnClickListener(v -> showLogoutConfirmation());
    }

    private void loadProfileData() {
        setLoading(true);

        FirebaseUser authUser = FirebaseAuth.getInstance().getCurrentUser();
        if (authUser != null) {
            if (authUser.getDisplayName() != null && !authUser.getDisplayName().isEmpty()) {
                binding.tvProfileName.setText(authUser.getDisplayName());
            }
            if (authUser.getEmail() != null) {
                binding.tvProfileEmail.setText(authUser.getEmail());
            }
        }

        firestoreHelper.userDoc(uid).get()
                .addOnSuccessListener(snapshot -> {
                    if (binding == null || !isAdded()) return;
                    if (snapshot.exists()) {
                        User user = snapshot.toObject(User.class);
                        if (user != null) {
                            if (user.name != null && !user.name.isEmpty()) {
                                binding.tvProfileName.setText(user.name);
                            }
                            if (user.email != null && !user.email.isEmpty()) {
                                binding.tvProfileEmail.setText(user.email);
                            }
                        }
                    }
                });

        firestoreHelper.studentDoc(uid).get()
                .addOnSuccessListener(snapshot -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    if (snapshot.exists()) {
                        Student loaded = snapshot.toObject(Student.class);
                        if (loaded != null) {
                            currentStudent = loaded;
                        }
                    }
                    populateStudentFields(currentStudent);
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                    updateIncompleteBanner(currentStudent);
                });
    }

    private void populateStudentFields(Student student) {
        if (student.course != null) {
            binding.etCourse.setText(student.course);
        }
        if (student.yearLevel != null) {
            binding.actvYearLevel.setText(student.yearLevel, false);
        }

        skillsList.clear();
        binding.cgSkills.removeAllViews();
        if (student.skills != null) {
            for (String skill : student.skills) {
                addSkillChip(skill);
            }
        }

        List<String> available = student.scheduleAvailable != null
                ? student.scheduleAvailable
                : Collections.emptyList();
        for (int i = 0; i < binding.cgAvailability.getChildCount(); i++) {
            View child = binding.cgAvailability.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                chip.setChecked(available.contains(chip.getText().toString()));
            }
        }

        currentResumeUrl = student.resumeUrl != null ? student.resumeUrl : "";
        updateResumeStatusView();
        updateIncompleteBanner(student);
    }

    private void addSkillFromInput() {
        String raw = binding.etSkill.getText() != null
                ? binding.etSkill.getText().toString().trim()
                : "";
        if (raw.isEmpty()) return;

        addSkillChip(raw);
        binding.etSkill.setText("");
    }

    private void addSkillChip(String skill) {
        String trimmed = skill.trim();
        if (trimmed.isEmpty()) return;

        for (String existing : skillsList) {
            if (existing.equalsIgnoreCase(trimmed)) {
                return;
            }
        }

        skillsList.add(trimmed);
        Chip chip = new Chip(requireContext());
        chip.setText(trimmed);
        chip.setCloseIconVisible(true);
        chip.setCheckable(false);
        chip.setClickable(false);
        chip.setOnCloseIconClickListener(v -> {
            skillsList.remove(trimmed);
            binding.cgSkills.removeView(chip);
        });
        binding.cgSkills.addView(chip);
    }

    private List<String> getSelectedSchedules() {
        List<String> selected = new ArrayList<>();
        for (int i = 0; i < binding.cgAvailability.getChildCount(); i++) {
            View child = binding.cgAvailability.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                if (chip.isChecked()) {
                    selected.add(chip.getText().toString());
                }
            }
        }
        return selected;
    }

    private void saveProfile() {
        String course = binding.etCourse.getText() != null
                ? binding.etCourse.getText().toString().trim()
                : "";
        String yearLevel = binding.actvYearLevel.getText() != null
                ? binding.actvYearLevel.getText().toString().trim()
                : "";
        List<String> skills = new ArrayList<>(skillsList);
        List<String> schedules = getSelectedSchedules();

        setLoading(true);

        Map<String, Object> updates = new HashMap<>();
        updates.put("course", course);
        updates.put("yearLevel", yearLevel);
        updates.put("skills", skills);
        updates.put("scheduleAvailable", schedules);
        updates.put("resumeUrl", currentResumeUrl);

        firestoreHelper.studentDoc(uid).set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    currentStudent.course = course;
                    currentStudent.yearLevel = yearLevel;
                    currentStudent.skills = skills;
                    currentStudent.scheduleAvailable = schedules;
                    currentStudent.resumeUrl = currentResumeUrl;
                    updateIncompleteBanner(currentStudent);
                    Toast.makeText(requireContext(), R.string.profile_saved, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private void handleResumeSelected(@Nullable Uri uri) {
        if (uri == null || binding == null || !isAdded()) return;

        String filename = getFileNameFromUri(uri);
        setLoading(true);
        binding.btnUploadResume.setEnabled(false);

        StorageReference resumeRef = FirebaseStorage.getInstance()
                .getReference()
                .child("resumes")
                .child(uid)
                .child(filename);

        resumeRef.putFile(uri)
                .continueWithTask(task -> {
                    if (!task.isSuccessful() && task.getException() != null) {
                        throw task.getException();
                    }
                    return resumeRef.getDownloadUrl();
                })
                .addOnSuccessListener(downloadUri -> {
                    if (binding == null || !isAdded()) return;
                    currentResumeUrl = downloadUri.toString();
                    currentStudent.resumeUrl = currentResumeUrl;

                    firestoreHelper.studentDoc(uid)
                            .set(Collections.singletonMap("resumeUrl", currentResumeUrl), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                binding.btnUploadResume.setEnabled(true);
                                updateResumeStatusView();
                                Toast.makeText(requireContext(), R.string.resume_uploaded, Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                binding.btnUploadResume.setEnabled(true);
                                Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                            });
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    binding.btnUploadResume.setEnabled(true);
                    Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                });
    }

    private String getFileNameFromUri(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = requireContext().getContentResolver()
                    .query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) {
                        result = cursor.getString(index);
                    }
                }
            }
        }
        if (result == null || result.trim().isEmpty()) {
            result = "resume_" + System.currentTimeMillis();
        }
        return result;
    }

    private void updateResumeStatusView() {
        if (currentResumeUrl != null && !currentResumeUrl.trim().isEmpty()) {
            binding.tvResumeStatus.setText(R.string.resume_uploaded);
            binding.tvResumeStatus.setTextColor(requireContext().getColor(R.color.secondary_dark));
        } else {
            binding.tvResumeStatus.setText("No resume uploaded");
            binding.tvResumeStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
        }
    }

    private void updateIncompleteBanner(Student student) {
        if (ProfileCompletionUtil.isComplete(student)) {
            binding.cardIncompleteBanner.setVisibility(View.GONE);
        } else {
            binding.cardIncompleteBanner.setVisibility(View.VISIBLE);
            binding.tvIncompleteDetails.setText(ProfileCompletionUtil.getMissingFieldsMessage(student));
        }
    }

    private void showLogoutConfirmation() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.confirm, (dialog, which) -> {
                    FirebaseAuth.getInstance().signOut();
                    navigateToLogin();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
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
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
