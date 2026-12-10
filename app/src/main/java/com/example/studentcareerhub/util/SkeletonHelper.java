package com.example.studentcareerhub.util;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.studentcareerhub.R;

/**
 * Lightweight pulsing skeleton placeholder shown on first load before RecyclerView data arrives.
 */
public final class SkeletonHelper {

    private static final String TAG_SKELETON = "skeleton_overlay";

    private SkeletonHelper() {}

    public static void show(@NonNull RecyclerView recyclerView, int cardCount) {
        if (!(recyclerView.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) recyclerView.getParent();
        if (parent.findViewWithTag(TAG_SKELETON) != null) return;

        Context ctx = recyclerView.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int pad = (int) (12 * density);
        int gap = (int) (10 * density);

        LinearLayout container = new LinearLayout(ctx);
        container.setTag(TAG_SKELETON);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, pad);
        container.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        int borderColor = ContextCompat.getColor(ctx, R.color.border);
        int surfaceColor = ContextCompat.getColor(ctx, R.color.surface);

        for (int i = 0; i < cardCount; i++) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(surfaceColor);
            cardBg.setCornerRadius(12 * density);
            cardBg.setStroke((int) density, borderColor);
            card.setBackground(cardBg);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = gap;
            card.setLayoutParams(cardLp);

            card.addView(createBar(ctx, density, 0.55f, 16, borderColor, (int) (8 * density)));
            card.addView(createBar(ctx, density, 0.35f, 12, borderColor, (int) (10 * density)));
            card.addView(createBar(ctx, density, 0.75f, 12, borderColor, 0));

            container.addView(card);
        }

        ObjectAnimator pulse = ObjectAnimator.ofFloat(container, View.ALPHA, 0.4f, 0.95f);
        pulse.setDuration(700);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        container.setTag(R.id.tag_skeleton_animator, pulse);
        pulse.start();

        int index = parent.indexOfChild(recyclerView);
        parent.addView(container, Math.max(0, index));
        recyclerView.setVisibility(View.GONE);
    }

    public static void hide(@NonNull RecyclerView recyclerView) {
        if (!(recyclerView.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) recyclerView.getParent();
        View skeleton = parent.findViewWithTag(TAG_SKELETON);
        if (skeleton != null) {
            Object anim = skeleton.getTag(R.id.tag_skeleton_animator);
            if (anim instanceof ObjectAnimator) {
                ((ObjectAnimator) anim).cancel();
            }
            parent.removeView(skeleton);
        }
    }

    private static View createBar(
            Context ctx,
            float density,
            float widthFraction,
            int heightDp,
            int color,
            int bottomMarginPx) {
        View bar = new View(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(6 * density);
        bar.setBackground(bg);

        int screenWidth = ctx.getResources().getDisplayMetrics().widthPixels;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                (int) (screenWidth * widthFraction * 0.75f),
                (int) (heightDp * density));
        lp.bottomMargin = bottomMarginPx;
        bar.setLayoutParams(lp);
        return bar;
    }
}
