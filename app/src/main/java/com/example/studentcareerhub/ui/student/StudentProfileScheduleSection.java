package com.example.studentcareerhub.ui.student;

import android.app.TimePickerDialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.example.studentcareerhub.databinding.SectionStudentProfileScheduleBinding;
import com.example.studentcareerhub.service.schedule.ScheduleConflictChecker;
import com.example.studentcareerhub.service.schedule.ScheduleTimeUtil;
import com.example.studentcareerhub.util.AuditLogger;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Schedule section of {@link StudentProfileFragment} (owned by Track C).
 * Manages quick availability tags, structured class schedule blocks (private to
 * student),
 * structured available working-hour blocks, and preferred weekly hours cap.
 */
public class StudentProfileScheduleSection {

    public static final String AUDIT_SCHEDULE_UPDATED = "SCHEDULE_UPDATED";

    public interface HostCallbacks {
        void onScheduleChanged();

        boolean isPopulating();
    }

    private final Context context;
    private final SectionStudentProfileScheduleBinding binding;
    private final HostCallbacks callbacks;
    private boolean scheduleEditing = false;
    private boolean hasPendingDetailedChanges = false;
    private boolean internalPopulating = false;
    private boolean isSaving = false;

    private final List<Student.ScheduleBlock> classScheduleBlocks = new ArrayList<>();
    private final List<Student.ScheduleBlock> availabilityBlocks = new ArrayList<>();
    @Nullable
    private Student boundStudent;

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
        binding.tvWorkingStudentHoursNotice.setText(ScheduleConflictChecker.WORKING_STUDENT_HOURS_NOTICE);

        binding.btnEditSchedule.setOnClickListener(v -> {
            scheduleEditing = !scheduleEditing;
            applyEditState();
        });

        binding.btnAddClassBlock.setOnClickListener(v -> showScheduleBlockDialog(true));
        binding.btnAddAvailabilityBlock.setOnClickListener(v -> showScheduleBlockDialog(false));
        binding.btnSaveScheduleDetails.setOnClickListener(v -> saveDetailedSchedule());

        binding.etMaxHoursPerWeek.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (callbacks.isPopulating() || internalPopulating)
                    return;
                hasPendingDetailedChanges = true;
                updateSaveButtonVisibility();
            }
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
                if (callbacks.isPopulating() || internalPopulating)
                    return;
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
            if (!(child instanceof Chip))
                continue;
            Chip other = (Chip) child;
            String otherTag = other.getText().toString();
            if (otherTag.equals(selectedTag) || !other.isChecked())
                continue;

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
        this.boundStudent = student;
        internalPopulating = true;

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

        classScheduleBlocks.clear();
        if (student.classSchedule != null) {
            for (Student.ScheduleBlock classBlock : student.classSchedule) {
                if (classBlock != null) {
                    classScheduleBlocks.add(new Student.ScheduleBlock(
                            classBlock.dayOfWeek, classBlock.startTime, classBlock.endTime, classBlock.label));
                }
            }
        }

        availabilityBlocks.clear();
        if (student.availability != null) {
            for (Student.ScheduleBlock availabilityBlock : student.availability) {
                if (availabilityBlock != null) {
                    availabilityBlocks.add(new Student.ScheduleBlock(
                            availabilityBlock.dayOfWeek,
                            availabilityBlock.startTime,
                            availabilityBlock.endTime,
                            availabilityBlock.label));
                }
            }
        }

        if (student.maxHoursPerWeek > 0) {
            binding.etMaxHoursPerWeek.setText(String.valueOf(student.maxHoursPerWeek));
        } else {
            binding.etMaxHoursPerWeek.setText("");
        }

        hasPendingDetailedChanges = false;
        renderScheduleBlockLists();
        internalPopulating = false;
        applyEditState();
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

    @NonNull
    public List<Student.ScheduleBlock> getClassScheduleBlocks() {
        return new ArrayList<>(classScheduleBlocks);
    }

    @NonNull
    public List<Student.ScheduleBlock> getAvailabilityBlocks() {
        return new ArrayList<>(availabilityBlocks);
    }

    public int getMaxHoursPerWeek() {
        return parseMaxHoursInput();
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
        binding.btnAddClassBlock.setVisibility(scheduleEditing ? View.VISIBLE : View.GONE);
        binding.btnAddAvailabilityBlock.setVisibility(scheduleEditing ? View.VISIBLE : View.GONE);
        binding.etMaxHoursPerWeek.setEnabled(scheduleEditing);
        binding.tilMaxHoursPerWeek.setEnabled(scheduleEditing);

        renderScheduleBlockLists();
        updateSaveButtonVisibility();
    }

    private void updateSaveButtonVisibility() {
        boolean showSave = !isSaving && (scheduleEditing || hasPendingDetailedChanges);
        binding.btnSaveScheduleDetails.setVisibility(showSave ? View.VISIBLE : View.GONE);
        binding.btnSaveScheduleDetails.setEnabled(!isSaving);
        binding.pbScheduleSaving.setVisibility(isSaving ? View.VISIBLE : View.GONE);
    }

    private void renderScheduleBlockLists() {
        renderBlockList(
                binding.llClassScheduleList,
                binding.tvEmptyClassSchedule,
                classScheduleBlocks,
                true);
        renderBlockList(
                binding.llAvailabilityBlocksList,
                binding.tvEmptyAvailabilityBlocks,
                availabilityBlocks,
                false);
    }

    private void renderBlockList(
            @NonNull LinearLayout container,
            @NonNull TextView emptyView,
            @NonNull List<Student.ScheduleBlock> blocks,
            boolean isClassSchedule) {
        container.removeAllViews();
        emptyView.setVisibility(blocks.isEmpty() ? View.VISIBLE : View.GONE);

        int dp8 = dpToPx(8);
        int dp12 = dpToPx(12);
        for (int index = 0; index < blocks.size(); index++) {
            Student.ScheduleBlock block = blocks.get(index);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp12, dp8, dp8, dp8);
            row.setBackgroundColor(ContextCompat.getColor(context, R.color.background));

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.bottomMargin = dp8;
            row.setLayoutParams(rowParams);

            LinearLayout textColumn = new LinearLayout(context);
            textColumn.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textColumn.setLayoutParams(textParams);

            String normalizedDay = ScheduleTimeUtil.normalizeDay(block.dayOfWeek);
            String dayDisplay = normalizedDay != null ? normalizedDay : safeText(block.dayOfWeek);
            String timeDisplay = ScheduleTimeUtil.formatDisplayRange(block.startTime, block.endTime);
            String defaultLabel = isClassSchedule ? "Class" : "Free to work";
            String labelText = !ScheduleTimeUtil.isBlank(block.label) ? block.label.trim() : defaultLabel;

            TextView tvTitle = new TextView(context);
            tvTitle.setText(dayDisplay + " · " + timeDisplay);
            tvTitle.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            tvTitle.setTextSize(14f);
            tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
            textColumn.addView(tvTitle);

            TextView tvLabel = new TextView(context);
            tvLabel.setText(labelText);
            tvLabel.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            tvLabel.setTextSize(12f);
            textColumn.addView(tvLabel);

            row.addView(textColumn);

            if (scheduleEditing) {
                MaterialButton removeButton = new MaterialButton(
                        context, null, com.google.android.material.R.attr.borderlessButtonStyle);
                removeButton.setText("Remove");
                removeButton.setTextColor(ContextCompat.getColor(context, R.color.error));
                removeButton.setTextSize(12f);
                final int removeIndex = index;
                removeButton.setOnClickListener(v -> {
                    blocks.remove(removeIndex);
                    hasPendingDetailedChanges = true;
                    renderScheduleBlockLists();
                    updateSaveButtonVisibility();
                });
                row.addView(removeButton);
            }

            container.addView(row);
        }
    }

    private void showScheduleBlockDialog(boolean isClassSchedule) {
        int dp16 = dpToPx(16);
        int dp10 = dpToPx(10);

        LinearLayout dialogLayout = new LinearLayout(context);
        dialogLayout.setOrientation(LinearLayout.VERTICAL);
        dialogLayout.setPadding(dp16, dp10, dp16, 0);

        TextInputLayout tilDay = new TextInputLayout(
                context, null, com.google.android.material.R.attr.textInputOutlinedExposedDropdownMenuStyle);
        tilDay.setHint("Day of week");
        AutoCompleteTextView actvDay = new AutoCompleteTextView(context);
        actvDay.setInputType(android.text.InputType.TYPE_NULL);
        ArrayAdapter<String> dayAdapter = new ArrayAdapter<>(
                context,
                android.R.layout.simple_dropdown_item_1line,
                ScheduleTimeUtil.DAY_CODES);
        actvDay.setAdapter(dayAdapter);
        actvDay.setText("MON", false);
        tilDay.addView(actvDay);
        dialogLayout.addView(tilDay);

        final int[] startMinute = { isClassSchedule ? 8 * 60 : 13 * 60 };
        final int[] endMinute = { isClassSchedule ? 10 * 60 : 17 * 60 };

        LinearLayout timeRow = new LinearLayout(context);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams timeRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        timeRowParams.topMargin = dp10;
        timeRow.setLayoutParams(timeRowParams);

        MaterialButton btnStartTime = new MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnStartTime.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        btnStartTime.setText("Start: " + ScheduleTimeUtil.formatDisplayTime(startMinute[0]));

        MaterialButton btnEndTime = new MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        endParams.setMarginStart(dp10);
        btnEndTime.setLayoutParams(endParams);
        btnEndTime.setText("End: " + ScheduleTimeUtil.formatDisplayTime(endMinute[0]));

        btnStartTime.setOnClickListener(v -> new TimePickerDialog(
                context,
                (picker, hourOfDay, minute) -> {
                    startMinute[0] = hourOfDay * 60 + minute;
                    btnStartTime.setText("Start: " + ScheduleTimeUtil.formatDisplayTime(startMinute[0]));
                },
                startMinute[0] / 60,
                startMinute[0] % 60,
                false).show());

        btnEndTime.setOnClickListener(v -> new TimePickerDialog(
                context,
                (picker, hourOfDay, minute) -> {
                    endMinute[0] = hourOfDay * 60 + minute;
                    btnEndTime.setText("End: " + ScheduleTimeUtil.formatDisplayTime(endMinute[0]));
                },
                endMinute[0] / 60,
                endMinute[0] % 60,
                false).show());

        timeRow.addView(btnStartTime);
        timeRow.addView(btnEndTime);
        dialogLayout.addView(timeRow);

        TextInputLayout tilLabel = new TextInputLayout(
                context, null, com.google.android.material.R.attr.textInputOutlinedStyle);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp10;
        tilLabel.setLayoutParams(labelParams);
        tilLabel.setHint(isClassSchedule ? "Subject / Class Label (optional)" : "Slot Label (optional)");
        TextInputEditText etLabel = new TextInputEditText(context);
        tilLabel.addView(etLabel);
        dialogLayout.addView(tilLabel);

        new MaterialAlertDialogBuilder(context)
                .setTitle(isClassSchedule ? "Add Class Schedule" : "Add Free Working Hours")
                .setView(dialogLayout)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", (dialog, which) -> {
                    String selectedDay = ScheduleTimeUtil.normalizeDay(
                            actvDay.getText() != null ? actvDay.getText().toString() : "MON");
                    if (selectedDay == null)
                        selectedDay = "MON";
                    if (endMinute[0] <= startMinute[0]) {
                        Toast.makeText(context, "End time must be after start time.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String label = etLabel.getText() != null ? etLabel.getText().toString().trim() : "";
                    Student.ScheduleBlock newBlock = new Student.ScheduleBlock(
                            selectedDay,
                            ScheduleTimeUtil.formatStorageTime(startMinute[0]),
                            ScheduleTimeUtil.formatStorageTime(endMinute[0]),
                            label);
                    if (isClassSchedule) {
                        classScheduleBlocks.add(newBlock);
                    } else {
                        availabilityBlocks.add(newBlock);
                    }
                    hasPendingDetailedChanges = true;
                    renderScheduleBlockLists();
                    updateSaveButtonVisibility();
                })
                .show();
    }

    private void saveDetailedSchedule() {
        String studentUid = FirestoreHelper.getInstance().getCurrentUid();
        if (studentUid == null || studentUid.trim().isEmpty()) {
            SnackbarHelper.show(binding.getRoot(), "Please sign in again to save your schedule.");
            return;
        }

        int maxHoursPerWeek = parseMaxHoursInput();
        if (maxHoursPerWeek < 0 || maxHoursPerWeek > 168) {
            binding.tilMaxHoursPerWeek.setError("Enter a valid weekly hour limit (0–168).");
            return;
        }
        binding.tilMaxHoursPerWeek.setError(null);

        List<String> selectedTags = getSelectedSchedules();
        List<Student.ScheduleBlock> savedClasses = new ArrayList<>(classScheduleBlocks);
        List<Student.ScheduleBlock> savedAvailability = new ArrayList<>(availabilityBlocks);

        isSaving = true;
        updateSaveButtonVisibility();

        Map<String, Object> scheduleUpdates = new HashMap<>();
        scheduleUpdates.put("classSchedule", savedClasses);
        scheduleUpdates.put("availability", savedAvailability);
        scheduleUpdates.put("maxHoursPerWeek", maxHoursPerWeek);
        scheduleUpdates.put("scheduleAvailable", selectedTags);

        FirestoreHelper.getInstance().studentDoc(studentUid)
                .set(scheduleUpdates, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    isSaving = false;
                    hasPendingDetailedChanges = false;
                    scheduleEditing = false;

                    if (boundStudent != null) {
                        boundStudent.classSchedule = savedClasses;
                        boundStudent.availability = savedAvailability;
                        boundStudent.maxHoursPerWeek = maxHoursPerWeek;
                        boundStudent.scheduleAvailable = selectedTags;
                    }

                    String auditDetails = String.format(
                            Locale.US,
                            "classBlocks=%d, availabilityBlocks=%d, maxHoursPerWeek=%d, tags=%d",
                            savedClasses.size(),
                            savedAvailability.size(),
                            maxHoursPerWeek,
                            selectedTags.size());
                    AuditLogger.log(
                            studentUid,
                            AppConstants.ROLE_STUDENT,
                            AUDIT_SCHEDULE_UPDATED,
                            AppConstants.COL_STUDENTS,
                            studentUid,
                            auditDetails);

                    applyEditState();
                    SnackbarHelper.show(binding.getRoot(), "Schedule & availability saved.");
                })
                .addOnFailureListener(exception -> {
                    isSaving = false;
                    updateSaveButtonVisibility();
                    SnackbarHelper.show(binding.getRoot(), "Failed to save schedule. Please try again.");
                });
    }

    private int parseMaxHoursInput() {
        String raw = binding.etMaxHoursPerWeek.getText() != null
                ? binding.etMaxHoursPerWeek.getText().toString().trim()
                : "";
        if (raw.isEmpty())
            return 0;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    @NonNull
    private static String safeText(@Nullable String value) {
        return value != null ? value.trim() : "";
    }

    private int dpToPx(int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
