package com.example.studentcareerhub.ui.employer;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Employer;
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityCreateJobBinding;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Activity for employers to create and publish a new job posting.
 */
public class CreateJobActivity extends AppCompatActivity {

    private static final String MAP_PICKER_CLASS =
            "com.example.studentcareerhub.ui.common.MapPickerActivity";
    private static final String EXTRA_LATITUDE = "extra_latitude";
    private static final String EXTRA_LONGITUDE = "extra_longitude";
    private static final String EXTRA_ADDRESS = "extra_address";

    private ActivityCreateJobBinding binding;
    private FirestoreHelper firestoreHelper;

    private String employerId;
    private String employerName = "";
    private boolean isEmployerVerified = false;
    private double selectedLat = AppConstants.DEFAULT_LAT;
    private double selectedLng = AppConstants.DEFAULT_LNG;

    private final ActivityResultLauncher<Intent> mapPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Intent data = result.getData();
                    selectedLat = data.getDoubleExtra(EXTRA_LATITUDE, AppConstants.DEFAULT_LAT);
                    selectedLng = data.getDoubleExtra(EXTRA_LONGITUDE, AppConstants.DEFAULT_LNG);
                    String address = data.getStringExtra(EXTRA_ADDRESS);
                    if (!TextUtils.isEmpty(address)) {
                        binding.etLocation.setText(address);
                        binding.tilLocation.setError(null);
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCreateJobBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        firestoreHelper = FirestoreHelper.getInstance();
        employerId = firestoreHelper.getCurrentUid();
        if (employerId == null) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupToolbar();
        setupCategoryDropdown();
        setupScheduleChips();
        setupListeners();
        loadEmployerProfile();
    }

    private void setupToolbar() {
        com.example.studentcareerhub.util.ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), getString(R.string.post_job));
    }

    private void setupCategoryDropdown() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_dropdown_item_1line,
                AppConstants.JOB_CATEGORIES
        );
        binding.actvCategory.setAdapter(adapter);
    }

    private void setupScheduleChips() {
        setupScheduleChips(this, binding.cgScheduleTags);
    }

    static void setupScheduleChips(android.content.Context context, com.google.android.material.chip.ChipGroup chipGroup) {
        chipGroup.removeAllViews();
        for (String tag : AppConstants.SCHEDULE_TAGS) {
            Chip chip = new Chip(context);
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!isChecked) return;
                handleScheduleOverlap(chipGroup, tag);
            });
            chipGroup.addView(chip);
        }
    }

    private static void handleScheduleOverlap(com.google.android.material.chip.ChipGroup chipGroup, String selectedTag) {
        boolean isWeekdayFlex = "Weekdays (Flexible)".equals(selectedTag);
        boolean isWeekendFlex = "Weekends (Flexible)".equals(selectedTag);
        boolean isSpecificWeekday = selectedTag.startsWith("MWF ") || selectedTag.startsWith("TTh ");
        boolean isSpecificWeekend = "Saturday".equals(selectedTag) || "Sunday".equals(selectedTag);

        for (int i = 0; i < chipGroup.getChildCount(); i++) {
            View child = chipGroup.getChildAt(i);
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

    static Double validateSalary(com.google.android.material.textfield.TextInputLayout tilSalary, String salaryStr) {
        if (salaryStr.isEmpty()) {
            tilSalary.setError("Salary is required (enter 0 for Unpaid)");
            return null;
        }
        try {
            double salary = Double.parseDouble(salaryStr);
            if (salary < 0) {
                tilSalary.setError("Salary cannot be negative");
                return null;
            }
            if (salary > 0 && salary < 100) {
                tilSalary.setError("Minimum paid rate is ₱100/day (or enter 0 for Unpaid)");
                return null;
            }
            if (salary > 50000) {
                tilSalary.setError("Maximum salary is ₱50,000/day");
                return null;
            }
            return salary;
        } catch (NumberFormatException e) {
            tilSalary.setError("Enter a valid number");
            return null;
        }
    }

    private void setupListeners() {
        binding.btnPickLocation.setOnClickListener(v -> launchMapPicker());
        binding.btnSubmitJob.setOnClickListener(v -> validateAndSubmit());
    }

    private void launchMapPicker() {
        Intent intent = new Intent();
        intent.setClassName(this, MAP_PICKER_CLASS);
        intent.putExtra(EXTRA_LATITUDE, selectedLat);
        intent.putExtra(EXTRA_LONGITUDE, selectedLng);
        mapPickerLauncher.launch(intent);
    }

    private void loadEmployerProfile() {
        firestoreHelper.employerDoc(employerId).get()
                .addOnSuccessListener(snapshot -> {
                    Employer employer = snapshot.toObject(Employer.class);
                    if (employer != null) {
                        employerName = employer.businessName != null ? employer.businessName : "";
                        isEmployerVerified = employer.isVerified;
                    }
                });
    }

    private void validateAndSubmit() {
        clearErrors();

        String title = getTrimmedText(binding.etJobTitle.getText());
        String category = getTrimmedText(binding.actvCategory.getText());
        String salaryStr = getTrimmedText(binding.etSalary.getText());
        String description = getTrimmedText(binding.etDescription.getText());
        String location = getTrimmedText(binding.etLocation.getText());
        List<String> selectedTags = getSelectedScheduleTags();

        boolean valid = true;

        if (title.isEmpty()) {
            binding.tilJobTitle.setError("Job title is required");
            valid = false;
        }
        if (category.isEmpty()) {
            binding.tilCategory.setError("Please select a category");
            valid = false;
        }

        Double parsedSalary = validateSalary(binding.tilSalary, salaryStr);
        double salary = parsedSalary != null ? parsedSalary : 0;
        if (parsedSalary == null) {
            valid = false;
        }

        if (description.isEmpty()) {
            binding.tilDescription.setError("Job description is required");
            valid = false;
        }
        if (selectedTags.isEmpty()) {
            com.example.studentcareerhub.util.SnackbarHelper.show(
                    binding.getRoot(), "Please select at least one schedule tag");
            valid = false;
        }
        if (location.isEmpty()) {
            binding.tilLocation.setError("Location is required");
            valid = false;
        }

        if (!valid) return;

        Job job = new Job();
        job.title = title;
        job.category = category;
        job.salary = salary;
        job.description = description;
        job.scheduleText = TextUtils.join(",", selectedTags);
        job.location = location;
        job.latitude = selectedLat;
        job.longitude = selectedLng;
        job.employerId = employerId;
        job.employerName = employerName;
        job.isVerified = isEmployerVerified;
        job.status = AppConstants.JOB_ACTIVE;
        job.createdAt = new Date();

        setLoading(true);
        firestoreHelper.jobsCol().add(job)
                .addOnSuccessListener(docRef -> {
                    setLoading(false);
                    Toast.makeText(this, R.string.job_posted, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    com.example.studentcareerhub.util.SnackbarHelper.show(
                            binding.getRoot(), getString(R.string.error_generic));
                });
    }

    private void clearErrors() {
        binding.tilJobTitle.setError(null);
        binding.tilCategory.setError(null);
        binding.tilSalary.setError(null);
        binding.tilDescription.setError(null);
        binding.tilLocation.setError(null);
    }

    private List<String> getSelectedScheduleTags() {
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < binding.cgScheduleTags.getChildCount(); i++) {
            View child = binding.cgScheduleTags.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                if (chip.isChecked()) {
                    tags.add(chip.getText().toString());
                }
            }
        }
        return tags;
    }

    private String getTrimmedText(CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSubmitJob.setEnabled(!loading);
        binding.btnPickLocation.setEnabled(!loading);
    }
}
