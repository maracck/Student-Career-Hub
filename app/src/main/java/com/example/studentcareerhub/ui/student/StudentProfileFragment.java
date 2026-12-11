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
import androidx.activity.result.PickVisualMediaRequest;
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
import com.example.studentcareerhub.util.AvatarLoader;
import com.example.studentcareerhub.util.CloudinaryUploadUtil;
import com.example.studentcareerhub.util.ImageEncodingUtil;
import com.example.studentcareerhub.util.ProfileCompletionUtil;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private boolean isPopulating = false;
    private boolean academicEditing = false;
    private boolean skillsEditing = false;
    private boolean scheduleEditing = false;

    private final ExecutorService uploadExecutor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String[]> resumePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleResumeSelected);

    private final ActivityResultLauncher<PickVisualMediaRequest> photoPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::handlePhotoSelected);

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

        setupSchoolDropdown();
        setupCourseDropdown();
        setupYearLevelDropdown();
        setupSkillDropdown();
        setupScheduleChips();
        setupListeners();
        applySectionEditStates();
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

    private void setupSchoolDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                AppConstants.SCHOOLS
        );
        binding.etSchool.setAdapter(adapter);
        binding.etSchool.setOnItemClickListener((parent, view, position, id) -> {
            String selected = (String) parent.getItemAtPosition(position);
            if (AppConstants.SCHOOL_OTHER.equals(selected)) {
                binding.etSchool.setText("", false);
                binding.etSchool.requestFocus();
            }
            if (!isPopulating) markDirty();
        });
    }

    private void setupCourseDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                AppConstants.COURSES
        );
        binding.etCourse.setAdapter(adapter);
    }

    private void setupSkillDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                AppConstants.COMMON_SKILLS
        );
        binding.etSkill.setAdapter(adapter);
        binding.etSkill.setOnItemClickListener((parent, view, position, id) -> addSkillFromInput());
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
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isPopulating) return;
                if (isChecked) {
                    handleScheduleOverlap(tag);
                }
                markDirty();
            });
            binding.cgAvailability.addView(chip);
        }
    }

    private void handleScheduleOverlap(String selectedTag) {
        boolean isWeekdayFlex = "Weekdays (Flexible)".equals(selectedTag);
        boolean isWeekendFlex = "Weekends (Flexible)".equals(selectedTag);
        boolean isSpecificWeekday = selectedTag.startsWith("MWF ") || selectedTag.startsWith("TTh ");
        boolean isSpecificWeekend = "Saturday".equals(selectedTag) || "Sunday".equals(selectedTag);

        for (int i = 0; i < binding.cgAvailability.getChildCount(); i++) {
            View child = binding.cgAvailability.getChildAt(i);
            if (!(child instanceof Chip)) continue;
            Chip other = (Chip) child;
            String otherTag = other.getText().toString();
            if (otherTag.equals(selectedTag) || !other.isChecked()) continue;

            if (isWeekdayFlex && (otherTag.startsWith("MWF ") || otherTag.startsWith("TTh "))) {
                other.setChecked(false);
            } else if (isSpecificWeekday && "Weekdays (Flexible)".equals(otherTag)) {
                other.setChecked(false);
            } else if (isWeekendFlex && ("Saturday".equals(otherTag) || "Sunday".equals(otherTag))) {
                other.setChecked(false);
            } else if (isSpecificWeekend && "Weekends (Flexible)".equals(otherTag)) {
                other.setChecked(false);
            }
        }
    }

    private void setupListeners() {
        binding.btnChangePhoto.setOnClickListener(v -> launchPhotoPicker());
        binding.ivProfilePicture.setOnClickListener(v -> launchPhotoPicker());

        binding.btnEditAcademic.setOnClickListener(v -> {
            academicEditing = !academicEditing;
            applySectionEditStates();
        });
        binding.btnEditSkills.setOnClickListener(v -> {
            skillsEditing = !skillsEditing;
            applySectionEditStates();
        });
        binding.btnEditSchedule.setOnClickListener(v -> {
            scheduleEditing = !scheduleEditing;
            applySectionEditStates();
        });

        binding.etSchool.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (!isPopulating) markDirty();
            }
        });
        binding.etCourse.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (!isPopulating) markDirty();
            }
        });
        binding.actvYearLevel.setOnItemClickListener((parent, view, position, id) -> {
            if (!isPopulating) markDirty();
        });

        binding.btnAddSkill.setOnClickListener(v -> addSkillFromInput());
        binding.etSkill.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addSkillFromInput();
                return true;
            }
            return false;
        });

        binding.btnUploadResume.setOnClickListener(v ->
                resumePickerLauncher.launch(new String[]{
                        "application/pdf",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                }));
        binding.btnRemoveResume.setOnClickListener(v -> removeResume());

        binding.btnSaveProfile.setOnClickListener(v -> saveProfile());
        binding.btnSignOut.setOnClickListener(v -> showLogoutConfirmation());
    }

    private void applySectionEditStates() {
        if (binding == null) return;
        binding.etSchool.setEnabled(academicEditing);
        binding.tilSchool.setEnabled(academicEditing);
        binding.etCourse.setEnabled(academicEditing);
        binding.tilCourse.setEnabled(academicEditing);
        binding.actvYearLevel.setEnabled(academicEditing);
        binding.tilYearLevel.setEnabled(academicEditing);
        if (academicEditing) {
            setupYearLevelDropdown();
            if (binding.actvYearLevel.getText() != null) {
                binding.actvYearLevel.setText(binding.actvYearLevel.getText().toString(), false);
            }
        }
        binding.btnEditAcademic.setText(academicEditing ? "Done" : "Edit");

        binding.layoutAddSkill.setVisibility(skillsEditing ? View.VISIBLE : View.GONE);
        for (int i = 0; i < binding.cgSkills.getChildCount(); i++) {
            View child = binding.cgSkills.getChildAt(i);
            if (child instanceof Chip) {
                ((Chip) child).setCloseIconVisible(skillsEditing);
            }
        }
        binding.btnEditSkills.setText(skillsEditing ? "Done" : "Edit");

        for (int i = 0; i < binding.cgAvailability.getChildCount(); i++) {
            binding.cgAvailability.getChildAt(i).setEnabled(scheduleEditing);
        }
        binding.btnEditSchedule.setText(scheduleEditing ? "Done" : "Edit");
    }

    private void markDirty() {
        if (binding != null) {
            binding.layoutSaveBar.setVisibility(View.VISIBLE);
        }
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
                            AvatarLoader.load(binding.ivProfilePicture, user.photoBase64, user.photoUrl);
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
        isPopulating = true;
        if (student.school != null) {
            binding.etSchool.setText(student.school, false);
        }
        if (student.course != null) {
            binding.etCourse.setText(student.course, false);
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
        applySectionEditStates();
        binding.layoutSaveBar.setVisibility(View.GONE);
        isPopulating = false;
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
        chip.setCloseIconVisible(skillsEditing);
        chip.setCheckable(false);
        chip.setClickable(false);
        chip.setOnCloseIconClickListener(v -> {
            skillsList.remove(trimmed);
            binding.cgSkills.removeView(chip);
            markDirty();
        });
        binding.cgSkills.addView(chip);
        if (!isPopulating) markDirty();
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
        String school = binding.etSchool.getText() != null
                ? binding.etSchool.getText().toString().trim()
                : "";
        if (AppConstants.SCHOOL_OTHER.equals(school)) {
            school = "";
        }
        String course = binding.etCourse.getText() != null
                ? binding.etCourse.getText().toString().trim()
                : "";
        String yearLevel = binding.actvYearLevel.getText() != null
                ? binding.actvYearLevel.getText().toString().trim()
                : "";
        List<String> skills = new ArrayList<>(skillsList);
        List<String> schedules = getSelectedSchedules();

        setLoading(true);

        final String finalSchool = school;
        Map<String, Object> updates = new HashMap<>();
        updates.put("school", finalSchool);
        updates.put("course", course);
        updates.put("yearLevel", yearLevel);
        updates.put("skills", skills);
        updates.put("scheduleAvailable", schedules);
        updates.put("resumeUrl", currentResumeUrl);

        firestoreHelper.studentDoc(uid).set(updates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    currentStudent.school = finalSchool;
                    currentStudent.course = course;
                    currentStudent.yearLevel = yearLevel;
                    currentStudent.skills = skills;
                    currentStudent.scheduleAvailable = schedules;
                    currentStudent.resumeUrl = currentResumeUrl;
                    academicEditing = false;
                    skillsEditing = false;
                    scheduleEditing = false;
                    applySectionEditStates();
                    binding.layoutSaveBar.setVisibility(View.GONE);
                    updateIncompleteBanner(currentStudent);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.profile_saved));
                })
                .addOnFailureListener(e -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void launchPhotoPicker() {
        photoPickerLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void handleResumeSelected(@Nullable Uri uri) {
        if (uri == null || binding == null || !isAdded()) return;

        String filename = getFileNameFromUri(uri);
        android.content.ContentResolver resolver = requireContext().getContentResolver();
        if (!CloudinaryUploadUtil.isAcceptedDocument(resolver, uri, filename, false)) {
            SnackbarHelper.showLong(binding.getRoot(), "Please choose a PDF, DOC, or DOCX file (max 5 MB).");
            return;
        }
        if (!CloudinaryUploadUtil.isConfigured()) {
            SnackbarHelper.showLong(binding.getRoot(), "Document upload is not configured yet.");
            return;
        }

        setLoading(true);
        binding.btnUploadResume.setEnabled(false);

        uploadExecutor.execute(() -> {
            try {
                String downloadUrl = CloudinaryUploadUtil.uploadDocument(resolver, uri, filename);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (binding == null || !isAdded()) return;
                    currentResumeUrl = downloadUrl;
                    currentStudent.resumeUrl = currentResumeUrl;
                    firestoreHelper.studentDoc(uid)
                            .set(Collections.singletonMap("resumeUrl", currentResumeUrl), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                binding.btnUploadResume.setEnabled(true);
                                updateResumeStatusView();
                                updateIncompleteBanner(currentStudent);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.resume_uploaded));
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                binding.btnUploadResume.setEnabled(true);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                            });
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    binding.btnUploadResume.setEnabled(true);
                    String msg = e.getMessage() != null ? e.getMessage() : getString(R.string.error_generic);
                    SnackbarHelper.showLong(binding.getRoot(), msg);
                });
            }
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

    private void handlePhotoSelected(@Nullable Uri uri) {
        if (uri == null || binding == null || !isAdded()) return;
        setLoading(true);
        android.content.ContentResolver resolver = requireContext().getContentResolver();

        uploadExecutor.execute(() -> {
            try {
                String base64 = ImageEncodingUtil.encodeImageToBase64(resolver, uri);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (binding == null || !isAdded()) return;
                    firestoreHelper.userDoc(uid)
                            .set(Collections.singletonMap("photoBase64", base64), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                AvatarLoader.load(binding.ivProfilePicture, base64, null);
                                SnackbarHelper.show(binding.getRoot(), "Profile photo updated");
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                SnackbarHelper.show(binding.getRoot(), getString(R.string.error_generic));
                            });
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    if (binding == null || !isAdded()) return;
                    setLoading(false);
                    SnackbarHelper.show(binding.getRoot(), "Could not process selected image.");
                });
            }
        });
    }

    private void removeResume() {
        if (binding == null || !isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Remove Resume")
                .setMessage("Remove your uploaded resume from your profile?")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Remove", (d, w) -> {
                    setLoading(true);
                    firestoreHelper.studentDoc(uid)
                            .set(Collections.singletonMap("resumeUrl", ""), SetOptions.merge())
                            .addOnSuccessListener(unused -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                currentResumeUrl = "";
                                currentStudent.resumeUrl = "";
                                updateResumeStatusView();
                                updateIncompleteBanner(currentStudent);
                                Toast.makeText(requireContext(), "Resume removed", Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(e -> {
                                if (binding == null || !isAdded()) return;
                                setLoading(false);
                                Toast.makeText(requireContext(), R.string.error_generic, Toast.LENGTH_SHORT).show();
                            });
                })
                .show();
    }

    private void updateResumeStatusView() {
        if (currentResumeUrl != null && !currentResumeUrl.trim().isEmpty()) {
            String displayName = "Resume uploaded";
            try {
                String path = Uri.parse(currentResumeUrl).getLastPathSegment();
                if (path != null && !path.isEmpty()) {
                    int slash = path.lastIndexOf('/');
                    displayName = slash >= 0 ? path.substring(slash + 1) : path;
                }
            } catch (Exception ignored) {}
            binding.tvResumeStatus.setText(displayName);
            binding.tvResumeStatus.setTextColor(requireContext().getColor(R.color.secondary_dark));
            binding.btnUploadResume.setText("Replace");
            binding.btnRemoveResume.setVisibility(View.VISIBLE);
        } else {
            binding.tvResumeStatus.setText("No resume uploaded");
            binding.tvResumeStatus.setTextColor(requireContext().getColor(R.color.text_secondary));
            binding.btnUploadResume.setText(R.string.upload_resume);
            binding.btnRemoveResume.setVisibility(View.GONE);
        }
    }

    private void updateIncompleteBanner(Student student) {
        int pct = ProfileCompletionUtil.getCompletionPercentage(student);
        binding.progressCompletion.setProgress(pct);
        binding.tvCompletionPercent.setText("Profile " + pct + "% complete");

        if (ProfileCompletionUtil.isComplete(student)) {
            binding.cardIncompleteBanner.setVisibility(View.GONE);
        } else {
            binding.cardIncompleteBanner.setVisibility(View.VISIBLE);
            binding.tvIncompleteDetails.setText(ProfileCompletionUtil.getMissingFieldsMessage(student));
        }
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
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
