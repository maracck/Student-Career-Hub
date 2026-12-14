package com.example.studentcareerhub.ui.student;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.RadioButton;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.databinding.BottomSheetFiltersBinding;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.chip.Chip;
import java.util.ArrayList;
import java.util.List;

public class FilterBottomSheet extends BottomSheetDialogFragment {

    public enum SortBy {
        BEST_MATCH,
        NEWEST,
        SALARY_DESC,
        NEAREST
    }

    public static class FilterState {
        public String category = "All Categories";
        public double minSalary = 0;
        public List<String> selectedSchedules = new ArrayList<>();
        public boolean matchMySchedule = false;
        public boolean verifiedOnly = false;
        public SortBy sortBy = SortBy.BEST_MATCH;

        public FilterState() {}

        public FilterState(FilterState other) {
            if (other != null) {
                this.category = other.category;
                this.minSalary = other.minSalary;
                this.selectedSchedules = new ArrayList<>(other.selectedSchedules);
                this.matchMySchedule = other.matchMySchedule;
                this.verifiedOnly = other.verifiedOnly;
                this.sortBy = other.sortBy;
            }
        }
    }

    public interface OnFiltersAppliedListener {
        void onFiltersApplied(FilterState filterState);
    }

    private BottomSheetFiltersBinding binding;
    private FilterState initialState = new FilterState();
    private List<String> studentSchedules = new ArrayList<>();
    private boolean hasDetailedSchedule = false;
    private OnFiltersAppliedListener listener;

    public static FilterBottomSheet newInstance(FilterState currentState, @Nullable List<String> studentSchedules) {
        return newInstance(currentState, studentSchedules, false);
    }

    public static FilterBottomSheet newInstance(
            FilterState currentState,
            @Nullable List<String> studentSchedules,
            boolean hasDetailedSchedule) {
        FilterBottomSheet sheet = new FilterBottomSheet();
        sheet.initialState = new FilterState(currentState);
        if (studentSchedules != null) {
            sheet.studentSchedules = new ArrayList<>(studentSchedules);
        }
        sheet.hasDetailedSchedule = hasDetailedSchedule;
        return sheet;
    }

    public void setOnFiltersAppliedListener(OnFiltersAppliedListener listener) {
        this.listener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = BottomSheetFiltersBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        setupCategoryDropdown();
        setupSalarySlider();
        setupScheduleChips();
        setupInitialValues();
        setupButtons();
    }

    private void setupCategoryDropdown() {
        List<String> categories = new ArrayList<>();
        categories.add("All Categories");
        categories.addAll(AppConstants.JOB_CATEGORIES);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                categories
        );
        binding.actvCategory.setAdapter(adapter);
    }

    private void setupSalarySlider() {
        binding.sliderMinSalary.addOnChangeListener((slider, value, fromUser) -> updateSalaryLabel(value));
    }

    private void updateSalaryLabel(float value) {
        int amount = (int) value;
        if (amount <= 0) {
            binding.tvMinSalaryValue.setText("₱0/day (Any)");
        } else {
            binding.tvMinSalaryValue.setText("₱" + amount + "/day");
        }
    }

    private void setupScheduleChips() {
        binding.chipGroupSchedule.removeAllViews();
        for (String tag : AppConstants.SCHEDULE_TAGS) {
            Chip chip = new Chip(requireContext());
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            binding.chipGroupSchedule.addView(chip);
        }

        binding.switchMatchSchedule.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                boolean hasAnySchedule = (studentSchedules != null && !studentSchedules.isEmpty()) || hasDetailedSchedule;
                if (!hasAnySchedule) {
                    Toast.makeText(requireContext(),
                            "No schedule set in your profile yet.",
                            Toast.LENGTH_SHORT).show();
                } else if (studentSchedules != null && !studentSchedules.isEmpty()) {
                    selectScheduleChips(studentSchedules);
                }
            }
        });
    }

    private void selectScheduleChips(List<String> schedulesToSelect) {
        for (int i = 0; i < binding.chipGroupSchedule.getChildCount(); i++) {
            View child = binding.chipGroupSchedule.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                String text = chip.getText().toString();
                boolean shouldCheck = false;
                for (String s : schedulesToSelect) {
                    if (s != null && s.trim().equalsIgnoreCase(text.trim())) {
                        shouldCheck = true;
                        break;
                    }
                }
                chip.setChecked(shouldCheck);
            }
        }
    }

    private void setupInitialValues() {
        binding.actvCategory.setText(
                initialState.category != null ? initialState.category : "All Categories",
                false
        );

        float salaryVal = (float) Math.max(0, Math.min(2000, initialState.minSalary));
        // Snap to stepSize 50
        salaryVal = Math.round(salaryVal / 50f) * 50f;
        binding.sliderMinSalary.setValue(salaryVal);
        updateSalaryLabel(salaryVal);

        binding.switchMatchSchedule.setChecked(initialState.matchMySchedule);
        if (initialState.selectedSchedules != null && !initialState.selectedSchedules.isEmpty()) {
            selectScheduleChips(initialState.selectedSchedules);
        }

        binding.switchVerifiedOnly.setChecked(initialState.verifiedOnly);

        if (initialState.sortBy == SortBy.SALARY_DESC) {
            binding.rbSortSalary.setChecked(true);
        } else if (initialState.sortBy == SortBy.NEAREST) {
            binding.rbSortNearest.setChecked(true);
        } else if (initialState.sortBy == SortBy.NEWEST) {
            binding.rbSortNewest.setChecked(true);
        } else {
            binding.rbSortBestMatch.setChecked(true);
        }
    }

    private void setupButtons() {
        binding.btnResetFilters.setOnClickListener(v -> {
            binding.actvCategory.setText("All Categories", false);
            binding.sliderMinSalary.setValue(0f);
            updateSalaryLabel(0f);
            binding.switchMatchSchedule.setChecked(false);
            for (int i = 0; i < binding.chipGroupSchedule.getChildCount(); i++) {
                View child = binding.chipGroupSchedule.getChildAt(i);
                if (child instanceof Chip) {
                    ((Chip) child).setChecked(false);
                }
            }
            binding.switchVerifiedOnly.setChecked(false);
            binding.rbSortBestMatch.setChecked(true);
        });

        binding.btnApplyFilters.setOnClickListener(v -> {
            FilterState result = new FilterState();
            String selectedCat = binding.actvCategory.getText() != null
                    ? binding.actvCategory.getText().toString().trim()
                    : "All Categories";
            result.category = selectedCat.isEmpty() ? "All Categories" : selectedCat;
            result.minSalary = binding.sliderMinSalary.getValue();
            result.matchMySchedule = binding.switchMatchSchedule.isChecked();
            result.verifiedOnly = binding.switchVerifiedOnly.isChecked();

            List<String> schedules = new ArrayList<>();
            for (int i = 0; i < binding.chipGroupSchedule.getChildCount(); i++) {
                View child = binding.chipGroupSchedule.getChildAt(i);
                if (child instanceof Chip && ((Chip) child).isChecked()) {
                    schedules.add(((Chip) child).getText().toString());
                }
            }
            result.selectedSchedules = schedules;

            int checkedRadioId = binding.rgSortBy.getCheckedRadioButtonId();
            if (checkedRadioId == R.id.rbSortSalary) {
                result.sortBy = SortBy.SALARY_DESC;
            } else if (checkedRadioId == R.id.rbSortNearest) {
                result.sortBy = SortBy.NEAREST;
            } else if (checkedRadioId == R.id.rbSortNewest) {
                result.sortBy = SortBy.NEWEST;
            } else {
                result.sortBy = SortBy.BEST_MATCH;
            }

            if (listener != null) {
                listener.onFiltersApplied(result);
            }
            dismiss();
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
