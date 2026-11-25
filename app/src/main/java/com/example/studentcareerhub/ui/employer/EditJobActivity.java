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
import com.example.studentcareerhub.data.model.Job;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.ActivityCreateJobBinding;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Activity for employers to edit an existing job posting.
 */
public class EditJobActivity extends AppCompatActivity {

    public static final String EXTRA_JOB_ID = "extra_job_id";

    private static final String MAP_PICKER_CLASS =
            "com.example.studentcareerhub.ui.common.MapPickerActivity";
    private static final String EXTRA_LATITUDE = "extra_latitude";
    private static final String EXTRA_LONGITUDE = "extra_longitude";
    private static final String EXTRA_ADDRESS = "extra_address";

    private ActivityCreateJobBinding binding;
    private FirestoreHelper firestoreHelper;

    private String jobId;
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

        jobId = getIntent().getStringExtra(EXTRA_JOB_ID);
        if (TextUtils.isEmpty(jobId)) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        firestoreHelper = FirestoreHelper.getInstance();

        setupToolbarAndButton();
        setupCategoryDropdown();
        setupScheduleChips();
        setupListeners();
        loadJobDetails();
    }

    private void setupToolbarAndButton() {
        binding.toolbar.setTitle(R.string.edit_job);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnSubmitJob.setText("Save Changes");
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
        binding.cgScheduleTags.removeAllViews();
        for (String tag : AppConstants.SCHEDULE_TAGS) {
            Chip chip = new Chip(this);
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            binding.cgScheduleTags.addView(chip);
        }
    }

    private void setupListeners() {
        binding.btnPickLocation.setOnClickListener(v -> launchMapPicker());
        binding.btnSubmitJob.setOnClickListener(v -> validateAndSave());
    }

    private void launchMapPicker() {
        Intent intent = new Intent();
        intent.setClassName(this, MAP_PICKER_CLASS);
        intent.putExtra(EXTRA_LATITUDE, selectedLat);
        intent.putExtra(EXTRA_LONGITUDE, selectedLng);
        mapPickerLauncher.launch(intent);
    }

    private void loadJobDetails() {
        setLoading(true);
        firestoreHelper.jobDoc(jobId).get()
                .addOnSuccessListener(snapshot -> {
                    setLoading(false);
                    Job job = snapshot.toObject(Job.class);
                    if (job == null) {
                        Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    populateFields(job);
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
                    finish();
                });
    }

    private void populateFields(Job job) {
        if (job.title != null) {
            binding.etJobTitle.setText(job.title);
        }
        if (job.category != null) {
            binding.actvCategory.setText(job.category, false);
        }
        if (job.salary > 0) {
            if (job.salary == Math.floor(job.salary)) {
                binding.etSalary.setText(String.format(Locale.US, "%.0f", job.salary));
            } else {
                binding.etSalary.setText(String.valueOf(job.salary));
            }
        }
        if (job.description != null) {
            binding.etDescription.setText(job.description);
        }
        if (job.location != null) {
            binding.etLocation.setText(job.location);
        }

        if (job.latitude != 0 || job.longitude != 0) {
            selectedLat = job.latitude;
            selectedLng = job.longitude;
        }

        List<String> scheduleList = job.getScheduleList();
        for (int i = 0; i < binding.cgScheduleTags.getChildCount(); i++) {
            View child = binding.cgScheduleTags.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                chip.setChecked(scheduleList.contains(chip.getText().toString()));
            }
        }
    }

    private void validateAndSave() {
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

        double salary = 0;
        if (salaryStr.isEmpty()) {
            binding.tilSalary.setError("Salary is required");
            valid = false;
        } else {
            try {
                salary = Double.parseDouble(salaryStr);
                if (salary <= 0) {
                    binding.tilSalary.setError("Salary must be greater than 0");
                    valid = false;
                }
            } catch (NumberFormatException e) {
                binding.tilSalary.setError("Enter a valid number");
                valid = false;
            }
        }

        if (description.isEmpty()) {
            binding.tilDescription.setError("Job description is required");
            valid = false;
        }
        if (selectedTags.isEmpty()) {
            Toast.makeText(this, "Please select at least one schedule tag", Toast.LENGTH_SHORT).show();
            valid = false;
        }
        if (location.isEmpty()) {
            binding.tilLocation.setError("Location is required");
            valid = false;
        }

        if (!valid) return;

        Map<String, Object> updates = new HashMap<>();
        updates.put("title", title);
        updates.put("category", category);
        updates.put("salary", salary);
        updates.put("description", description);
        updates.put("scheduleText", TextUtils.join(",", selectedTags));
        updates.put("location", location);
        updates.put("latitude", selectedLat);
        updates.put("longitude", selectedLng);

        setLoading(true);
        firestoreHelper.jobDoc(jobId).update(updates)
                .addOnSuccessListener(unused -> {
                    setLoading(false);
                    Toast.makeText(this, R.string.job_updated, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show();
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
