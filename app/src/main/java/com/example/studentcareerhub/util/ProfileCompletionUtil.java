package com.example.studentcareerhub.util;

import com.example.studentcareerhub.data.model.Student;

/**
 * Checks whether a student's profile meets the minimum requirements to apply for jobs.
 * Required: course, yearLevel, and at least 1 skill.
 */
public final class ProfileCompletionUtil {
    private ProfileCompletionUtil() {}

    public static boolean isComplete(Student student) {
        if (student == null) return false;
        if (student.course == null || student.course.trim().isEmpty()) return false;
        if (student.yearLevel == null || student.yearLevel.trim().isEmpty()) return false;
        if (student.skills == null || student.skills.isEmpty()) return false;
        return true;
    }

    public static int getCompletionPercentage(Student student) {
        if (student == null) return 0;
        int score = 0;
        if (student.course != null && !student.course.trim().isEmpty()) score += 20;
        if (student.yearLevel != null && !student.yearLevel.trim().isEmpty()) score += 20;
        if (student.skills != null && !student.skills.isEmpty()) score += 20;
        if (student.scheduleAvailable != null && !student.scheduleAvailable.isEmpty()) score += 20;
        if (student.resumeUrl != null && !student.resumeUrl.trim().isEmpty()) score += 20;
        return score;
    }

    public static String getMissingFieldsMessage(Student student) {
        if (student == null) return "Please complete your profile to apply for jobs.";
        StringBuilder sb = new StringBuilder("Please fill in: ");
        boolean first = true;
        if (student.course == null || student.course.trim().isEmpty()) {
            sb.append("Course");
            first = false;
        }
        if (student.yearLevel == null || student.yearLevel.trim().isEmpty()) {
            if (!first) sb.append(", ");
            sb.append("Year Level");
            first = false;
        }
        if (student.skills == null || student.skills.isEmpty()) {
            if (!first) sb.append(", ");
            sb.append("at least 1 Skill");
        }
        return sb.toString();
    }
}
