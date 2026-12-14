package com.example.studentcareerhub.ui.student;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.databinding.SectionStudentProfileScheduleBinding;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Schedule section of {@link StudentProfileFragment} (owned by Track C).
 */
public class StudentProfileScheduleSection {

    public interface HostCallbacks {
        void onScheduleChanged();
        boolean isPopulating();
    }

    private final Context context;
    private final SectionStudentProfileScheduleBinding binding;
    private final HostCallbacks callbacks;
    private boolean scheduleEditing = false;

    public StudentProfileScheduleSection(
            @NonNull Context context,
            @NonNull SectionStudentProfileScheduleBinding binding,
            @NonNull HostCallbacks callbacks) {
        this.context = context;
        this.binding = binding;
        this.callbacks = callbacks;
    }

    public void setup() {
        setupScheduleChips();
        binding.btnEditSchedule.setOnClickListener(v -> {
            scheduleEditing = !scheduleEditing;
            applyEditState();
        });
        applyEditState();
    }

    private void setupScheduleChips() {
        binding.cgAvailability.removeAllViews();
        for (String tag : AppConstants.SCHEDULE_TAGS) {
            Chip chip = new Chip(context);
            chip.setText(tag);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(true);
            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (callbacks.isPopulating()) return;
                if (isChecked) {
                    handleScheduleOverlap(tag);
                }
                callbacks.onScheduleChanged();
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

    public void populate(@NonNull Student student) {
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
    }

    @NonNull
    public List<String> getSelectedSchedules() {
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

    public void setEditing(boolean editing) {
        this.scheduleEditing = editing;
        applyEditState();
    }

    public void applyEditState() {
        for (int i = 0; i < binding.cgAvailability.getChildCount(); i++) {
            binding.cgAvailability.getChildAt(i).setEnabled(scheduleEditing);
        }
        binding.btnEditSchedule.setText(scheduleEditing ? "Done" : "Edit");
    }
}
