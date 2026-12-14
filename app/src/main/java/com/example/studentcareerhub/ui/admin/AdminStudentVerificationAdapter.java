package com.example.studentcareerhub.ui.admin;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;
import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.data.model.User;
import com.example.studentcareerhub.databinding.ItemAdminStudentBinding;
import com.example.studentcareerhub.util.DateUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Adapter for displaying student school ID verification records in {@link AdminVerificationsFragment}.
 */
public class AdminStudentVerificationAdapter
        extends RecyclerView.Adapter<AdminStudentVerificationAdapter.ViewHolder> {

    public static final class StudentVerificationItem {
        public final Student student;
        @Nullable public final User user;

        public StudentVerificationItem(@NonNull Student student, @Nullable User user) {
            this.student = student;
            this.user = user;
        }
    }

    public interface OnStudentClickListener {
        void onStudentClick(@NonNull StudentVerificationItem item);
    }

    private final List<StudentVerificationItem> items = new ArrayList<>();
    private final OnStudentClickListener listener;

    public AdminStudentVerificationAdapter(@NonNull OnStudentClickListener listener) {
        this.listener = listener;
    }

    public void setItems(@Nullable List<StudentVerificationItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAdminStudentBinding binding = ItemAdminStudentBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemAdminStudentBinding binding;

        ViewHolder(@NonNull ItemAdminStudentBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull StudentVerificationItem item) {
            Student student = item.student;
            User user = item.user;

            String name = (user != null && !TextUtils.isEmpty(user.name))
                    ? user.name.trim()
                    : "Student (" + student.uid + ")";
            binding.tvStudentName.setText(name);

            String school = !TextUtils.isEmpty(student.school) ? student.school.trim() : "School not set";
            String course = !TextUtils.isEmpty(student.course) ? student.course.trim() : "";
            binding.tvSchoolCourse.setText(!course.isEmpty() ? school + " • " + course : school);

            if (student.birthDate != null) {
                int age = AdminJobComplianceHelper.calculateAgeYears(student.birthDate, new Date());
                binding.tvBirthDateInfo.setText("Birth Date: " + DateUtil.formatDate(student.birthDate)
                        + (age >= 0 ? " (Age " + age + ")" : ""));
            } else {
                binding.tvBirthDateInfo.setText("Birth Date: Not provided");
            }

            String email = (user != null && !TextUtils.isEmpty(user.email)) ? user.email : student.uid;
            binding.tvStudentEmail.setText(email);

            boolean isSuspended = user != null
                    && AppConstants.ACCOUNT_STATE_SUSPENDED.equalsIgnoreCase(user.accountState);
            binding.chipSuspended.setVisibility(isSuspended ? View.VISIBLE : View.GONE);

            String status = resolveStudentStatus(student);
            binding.chipStatus.setText(formatStatusLabel(status));

            int textColor;
            int bgColor = ContextCompat.getColor(itemView.getContext(), R.color.primary_light);
            if (AppConstants.STUDENT_VERIFICATION_APPROVED.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.secondary_dark);
            } else if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.error);
            } else if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.primary);
            } else {
                textColor = ContextCompat.getColor(itemView.getContext(), R.color.text_secondary);
                bgColor = ContextCompat.getColor(itemView.getContext(), R.color.background);
            }
            binding.chipStatus.setTextColor(textColor);
            binding.chipStatus.setChipBackgroundColor(ColorStateList.valueOf(bgColor));

            binding.getRoot().setOnClickListener(v -> listener.onStudentClick(item));
        }

        private String formatStatusLabel(@NonNull String status) {
            if (AppConstants.STUDENT_VERIFICATION_APPROVED.equals(status)) return "Approved";
            if (AppConstants.STUDENT_VERIFICATION_PENDING.equals(status)) return "Pending";
            if (AppConstants.STUDENT_VERIFICATION_REJECTED.equals(status)) return "Rejected";
            return "Not Submitted";
        }
    }

    @NonNull
    public static String resolveStudentStatus(@NonNull Student student) {
        if (!TextUtils.isEmpty(student.verificationStatus)) {
            return student.verificationStatus;
        }
        return student.isVerified
                ? AppConstants.STUDENT_VERIFICATION_APPROVED
                : AppConstants.STUDENT_VERIFICATION_NOT_SUBMITTED;
    }
}
