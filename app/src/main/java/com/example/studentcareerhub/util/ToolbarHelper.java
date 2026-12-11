package com.example.studentcareerhub.util;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.studentcareerhub.R;
import com.google.android.material.appbar.MaterialToolbar;

/**
 * Shared helper for secondary screen toolbars and status-bar/navigation-bar window insets.
 */
public final class ToolbarHelper {

    private ToolbarHelper() {}

    /**
     * Configures a secondary screen toolbar with the standard back arrow and applies status bar
     * top padding to the insetTarget (usually the AppBarLayout or root container).
     */
    public static void setupSecondaryToolbar(
            @NonNull AppCompatActivity activity,
            @NonNull MaterialToolbar toolbar,
            @Nullable View insetTarget) {
        setupSecondaryToolbar(activity, toolbar, insetTarget, null);
    }

    public static void setupSecondaryToolbar(
            @NonNull AppCompatActivity activity,
            @NonNull MaterialToolbar toolbar,
            @Nullable View insetTarget,
            @Nullable CharSequence title) {
        if (title != null) {
            toolbar.setTitle(title);
        }
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar.setNavigationContentDescription("Navigate back");
        toolbar.setNavigationOnClickListener(v -> activity.getOnBackPressedDispatcher().onBackPressed());

        if (insetTarget != null) {
            applySystemBarInsets(insetTarget);
        }
    }

    /**
     * Applies top status bar and bottom navigation bar padding while preserving the view's
     * existing padding.
     */
    public static void applySystemBarInsets(@NonNull View target) {
        final int initialLeft = target.getPaddingLeft();
        final int initialTop = target.getPaddingTop();
        final int initialRight = target.getPaddingRight();
        final int initialBottom = target.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(target, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(
                    initialLeft + bars.left,
                    initialTop + bars.top,
                    initialRight + bars.right,
                    initialBottom + bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(target);
    }

    /**
     * Applies only top status-bar padding (useful for an AppBarLayout at the top of a screen).
     */
    public static void applyTopStatusBarInset(@NonNull View target) {
        final int initialLeft = target.getPaddingLeft();
        final int initialTop = target.getPaddingTop();
        final int initialRight = target.getPaddingRight();
        final int initialBottom = target.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(target, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars());
            v.setPadding(initialLeft, initialTop + bars.top, initialRight, initialBottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(target);
    }
}
