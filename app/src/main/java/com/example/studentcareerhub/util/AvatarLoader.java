package com.example.studentcareerhub.util;

import android.text.TextUtils;
import android.util.Base64;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.example.studentcareerhub.R;

/**
 * Shared circular avatar loader supporting Base64 images with URL fallback and placeholder.
 */
public final class AvatarLoader {

    private AvatarLoader() {}

    public static void load(
            @NonNull ImageView imageView,
            @Nullable String photoBase64,
            @Nullable String fallbackUrl) {
        load(imageView, photoBase64, fallbackUrl, R.drawable.ic_person);
    }

    public static void load(
            @NonNull ImageView imageView,
            @Nullable String photoBase64,
            @Nullable String fallbackUrl,
            @DrawableRes int placeholderRes) {
        if (!TextUtils.isEmpty(photoBase64)) {
            try {
                byte[] imageBytes = Base64.decode(photoBase64, Base64.DEFAULT);
                Glide.with(imageView)
                        .load(imageBytes)
                        .circleCrop()
                        .placeholder(placeholderRes)
                        .error(placeholderRes)
                        .into(imageView);
                return;
            } catch (IllegalArgumentException ignored) {
                // Fall through to URL or placeholder if Base64 string is malformed
            }
        }

        if (!TextUtils.isEmpty(fallbackUrl)) {
            Glide.with(imageView)
                    .load(fallbackUrl)
                    .circleCrop()
                    .placeholder(placeholderRes)
                    .error(placeholderRes)
                    .into(imageView);
            return;
        }

        Glide.with(imageView).clear(imageView);
        imageView.setImageResource(placeholderRes);
    }
}
