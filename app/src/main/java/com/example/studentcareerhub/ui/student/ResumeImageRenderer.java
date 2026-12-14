package com.example.studentcareerhub.ui.student;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.Locale;

/**
 * Generates a clean JPEG resume page from a student's profile and draft resume details so it
 * can be uploaded via {@link com.example.studentcareerhub.util.DocumentUploadHelper} and viewed
 * cleanly inside {@link com.example.studentcareerhub.ui.common.DocumentViewerActivity}.
 */
public final class ResumeImageRenderer {

    public static final int PAGE_WIDTH_PX = 1080;
    public static final int PAGE_HEIGHT_PX = 1528;
    private static final int MARGIN_X = 72;
    private static final int CONTENT_WIDTH = PAGE_WIDTH_PX - (MARGIN_X * 2);

    private ResumeImageRenderer() {}

    public static final class ResumeDraft {
        public String fullName;
        public String email;
        public String mobileNumber;
        public String school;
        public String course;
        public String yearLevel;
        public String skillsText;
        public String availabilityText;
        public String summary;
        public String experience;
        public String achievements;
    }

    /**
     * Validates a resume draft; returns {@code null} when valid, or a user-facing error message.
     */
    @Nullable
    public static String validateDraft(@Nullable ResumeDraft draft) {
        if (draft == null || isBlank(draft.fullName)) {
            return "Full name is required to generate your resume.";
        }
        boolean hasEducation = !isBlank(draft.school) || !isBlank(draft.course) || !isBlank(draft.yearLevel);
        boolean hasBody = !isBlank(draft.summary) || !isBlank(draft.skillsText) || !isBlank(draft.experience);
        if (!hasEducation && !hasBody) {
            return "Please enter at least your education, skills, summary, or experience.";
        }
        return null;
    }

    /**
     * Produces a safe JPEG file name for the generated resume.
     */
    @NonNull
    public static String buildSafeFileName(@Nullable String fullName) {
        String base = isBlank(fullName) ? "student" : fullName.trim().toLowerCase(Locale.US);
        String sanitized = base.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (sanitized.isEmpty()) {
            sanitized = "student";
        }
        if (sanitized.length() > 36) {
            sanitized = sanitized.substring(0, 36);
        }
        return "resume_" + sanitized + ".jpg";
    }

    /**
     * Renders the resume draft into an in-memory JPEG byte array compressed for Firestore upload.
     */
    @NonNull
    public static byte[] renderResumeToJpegBytes(@NonNull ResumeDraft draft) {
        Bitmap pageBitmap = Bitmap.createBitmap(PAGE_WIDTH_PX, PAGE_HEIGHT_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(pageBitmap);
        canvas.drawColor(Color.WHITE);

        // Indigo top header band matching app brand colors
        Paint headerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        headerPaint.setColor(Color.parseColor("#4F46E5"));
        canvas.drawRect(0, 0, PAGE_WIDTH_PX, 236, headerPaint);

        TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        namePaint.setColor(Color.WHITE);
        namePaint.setTextSize(46f);
        namePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        TextPaint contactPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        contactPaint.setColor(Color.parseColor("#E0E7FF"));
        contactPaint.setTextSize(24f);

        String displayName = !isBlank(draft.fullName) ? draft.fullName.trim() : "Student Applicant";
        int headerY = 58;
        headerY = drawWrappedText(canvas, displayName, namePaint, MARGIN_X, headerY, CONTENT_WIDTH);

        StringBuilder contactLine = new StringBuilder();
        if (!isBlank(draft.email)) contactLine.append(draft.email.trim());
        if (!isBlank(draft.mobileNumber)) {
            if (contactLine.length() > 0) contactLine.append("  •  ");
            contactLine.append(draft.mobileNumber.trim());
        }
        if (contactLine.length() > 0) {
            drawWrappedText(canvas, contactLine.toString(), contactPaint, MARGIN_X, headerY + 12, CONTENT_WIDTH);
        }

        TextPaint headingPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        headingPaint.setColor(Color.parseColor("#3730A3"));
        headingPaint.setTextSize(24f);
        headingPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dividerPaint.setColor(Color.parseColor("#CBD5E1"));
        dividerPaint.setStrokeWidth(2f);

        TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(Color.parseColor("#0F172A"));
        bodyPaint.setTextSize(24f);

        TextPaint subtlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        subtlePaint.setColor(Color.parseColor("#475569"));
        subtlePaint.setTextSize(21f);

        int cursorY = 276;

        String educationText = buildEducationText(draft);
        if (!educationText.isEmpty()) {
            cursorY = drawSection(canvas, "EDUCATION", educationText, headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        if (!isBlank(draft.summary)) {
            cursorY = drawSection(canvas, "CAREER SUMMARY", draft.summary.trim(),
                    headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        if (!isBlank(draft.skillsText)) {
            cursorY = drawSection(canvas, "SKILLS", draft.skillsText.trim(),
                    headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        if (!isBlank(draft.experience)) {
            cursorY = drawSection(canvas, "EXPERIENCE & PROJECTS", draft.experience.trim(),
                    headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        if (!isBlank(draft.availabilityText)) {
            cursorY = drawSection(canvas, "AVAILABILITY", draft.availabilityText.trim(),
                    headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        if (!isBlank(draft.achievements) && cursorY < PAGE_HEIGHT_PX - 120) {
            cursorY = drawSection(canvas, "ACHIEVEMENTS & CERTIFICATIONS", draft.achievements.trim(),
                    headingPaint, dividerPaint, bodyPaint, cursorY);
        }

        drawWrappedText(
                canvas,
                "Generated via Student Career Hub",
                subtlePaint,
                MARGIN_X,
                PAGE_HEIGHT_PX - 56,
                CONTENT_WIDTH);

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        pageBitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream);
        pageBitmap.recycle();
        return outputStream.toByteArray();
    }

    private static String buildEducationText(@NonNull ResumeDraft draft) {
        StringBuilder builder = new StringBuilder();
        if (!isBlank(draft.school)) {
            builder.append(draft.school.trim());
        }
        StringBuilder programLine = new StringBuilder();
        if (!isBlank(draft.course)) {
            programLine.append(draft.course.trim());
        }
        if (!isBlank(draft.yearLevel)) {
            if (programLine.length() > 0) programLine.append(" — ");
            programLine.append(draft.yearLevel.trim());
        }
        if (programLine.length() > 0) {
            if (builder.length() > 0) builder.append("\n");
            builder.append(programLine);
        }
        return builder.toString();
    }

    private static int drawSection(
            @NonNull Canvas canvas,
            @NonNull String title,
            @NonNull String body,
            @NonNull TextPaint headingPaint,
            @NonNull Paint dividerPaint,
            @NonNull TextPaint bodyPaint,
            int startY) {
        if (startY >= PAGE_HEIGHT_PX - 110) {
            return startY;
        }
        int y = drawWrappedText(canvas, title, headingPaint, MARGIN_X, startY, CONTENT_WIDTH);
        y += 8;
        canvas.drawLine(MARGIN_X, y, PAGE_WIDTH_PX - MARGIN_X, y, dividerPaint);
        y += 14;
        y = drawWrappedText(canvas, body, bodyPaint, MARGIN_X, y, CONTENT_WIDTH);
        return y + 26;
    }

    private static int drawWrappedText(
            @NonNull Canvas canvas,
            @NonNull String text,
            @NonNull TextPaint paint,
            int x,
            int y,
            int width) {
        StaticLayout layout = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.1f)
                .build();
        canvas.save();
        canvas.translate(x, y);
        layout.draw(canvas);
        canvas.restore();
        return y + layout.getHeight();
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }
}
