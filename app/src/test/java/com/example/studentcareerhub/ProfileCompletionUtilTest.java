package com.example.studentcareerhub;

import com.example.studentcareerhub.data.model.Student;
import com.example.studentcareerhub.util.ProfileCompletionUtil;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProfileCompletionUtilTest {

    @Test
    public void isComplete_nullOrMissingFields_returnsFalse() {
        assertFalse(ProfileCompletionUtil.isComplete(null));

        Student s = new Student();
        assertFalse(ProfileCompletionUtil.isComplete(s));

        s.course = "BS Computer Science";
        s.yearLevel = "3rd Year";
        assertFalse(ProfileCompletionUtil.isComplete(s));

        s.skills = Collections.emptyList();
        assertFalse(ProfileCompletionUtil.isComplete(s));
    }

    @Test
    public void isComplete_requiredFieldsPresent_returnsTrue() {
        Student s = new Student();
        s.course = "BS Computer Science";
        s.yearLevel = "3rd Year";
        s.skills = Arrays.asList("Customer Service");
        assertTrue(ProfileCompletionUtil.isComplete(s));
    }

    @Test
    public void getCompletionPercentage_allFieldsFilled_returns100() {
        Student s = new Student();
        s.school = "Camarines Norte State College (CNSC)";
        s.course = "BS Computer Science";
        s.yearLevel = "3rd Year";
        s.skills = Collections.singletonList("Data Entry");
        s.scheduleAvailable = Collections.singletonList("MWF Morning");
        s.resumeUrl = "https://res.cloudinary.com/demo/raw/upload/resume.pdf";
        assertEquals(100, ProfileCompletionUtil.getCompletionPercentage(s));
    }

    @Test
    public void getCompletionPercentage_halfFieldsFilled_returns50() {
        Student s = new Student();
        s.course = "BS Information Technology";
        s.yearLevel = "2nd Year";
        s.skills = Collections.singletonList("Sales / Marketing");
        assertEquals(50, ProfileCompletionUtil.getCompletionPercentage(s));
    }
}
