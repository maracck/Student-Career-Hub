package com.example.studentcareerhub.ui.common;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import com.example.studentcareerhub.R;
import com.example.studentcareerhub.databinding.ActivityOnboardingBinding;
import com.example.studentcareerhub.ui.auth.LoginActivity;
import java.util.ArrayList;
import java.util.List;

public class OnboardingActivity extends AppCompatActivity {

    private ActivityOnboardingBinding binding;
    private OnboardingAdapter adapter;
    private List<SlideItem> slides;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOnboardingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupSlides();
        setupIndicators();

        binding.viewPagerOnboarding.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                updateIndicators(position);
                if (position == slides.size() - 1) {
                    binding.btnNext.setText("Get Started");
                } else {
                    binding.btnNext.setText("Next");
                }
            }
        });

        binding.btnNext.setOnClickListener(v -> {
            int current = binding.viewPagerOnboarding.getCurrentItem();
            if (current < slides.size() - 1) {
                binding.viewPagerOnboarding.setCurrentItem(current + 1);
            } else {
                finishOnboarding();
            }
        });
    }

    private void setupSlides() {
        slides = new ArrayList<>();
        slides.add(new SlideItem(
                R.drawable.ic_home,
                "Verified Opportunities",
                "Find verified part-time jobs from trusted businesses near you."
        ));
        slides.add(new SlideItem(
                R.drawable.ic_assignment,
                "Schedule Matching",
                "Filter jobs that fit your class schedule. Balance your work and study easily."
        ));
        slides.add(new SlideItem(
                R.drawable.ic_chat,
                "Real-time Messaging",
                "Chat directly with employers. Get immediate responses and track interviews."
        ));

        adapter = new OnboardingAdapter(slides);
        binding.viewPagerOnboarding.setAdapter(adapter);
    }

    private void setupIndicators() {
        ImageView[] indicators = new ImageView[slides.size()];
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        layoutParams.setMargins(8, 0, 8, 0);

        for (int i = 0; i < indicators.length; i++) {
            indicators[i] = new ImageView(getApplicationContext());
            indicators[i].setImageDrawable(getResources().getDrawable(R.drawable.dot_indicator));
            indicators[i].setImageTintList(ColorStateList.valueOf(getResources().getColor(R.color.text_placeholder)));
            indicators[i].setLayoutParams(layoutParams);
            binding.layoutIndicators.addView(indicators[i]);
        }
    }

    private void updateIndicators(int position) {
        int childCount = binding.layoutIndicators.getChildCount();
        for (int i = 0; i < childCount; i++) {
            ImageView imageView = (ImageView) binding.layoutIndicators.getChildAt(i);
            if (i == position) {
                imageView.setImageTintList(ColorStateList.valueOf(getResources().getColor(R.color.primary)));
            } else {
                imageView.setImageTintList(ColorStateList.valueOf(getResources().getColor(R.color.text_placeholder)));
            }
        }
    }

    private void finishOnboarding() {
        SharedPreferences preferences = getSharedPreferences("app_prefs", MODE_PRIVATE);
        preferences.edit().putBoolean("onboarding_complete", true).apply();

        startActivity(new Intent(OnboardingActivity.this, LoginActivity.class));
        finish();
    }

    // Slide item data class
    private static class SlideItem {
        int imageRes;
        String title;
        String description;

        SlideItem(int imageRes, String title, String description) {
            this.imageRes = imageRes;
            this.title = title;
            this.description = description;
        }
    }

    // ViewPager2 Adapter
    private static class OnboardingAdapter extends RecyclerView.Adapter<OnboardingAdapter.ViewHolder> {

        private final List<SlideItem> items;

        OnboardingAdapter(List<SlideItem> items) {
            this.items = items;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_onboarding_slide, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            SlideItem item = items.get(position);
            holder.ivImage.setImageResource(item.imageRes);
            holder.tvTitle.setText(item.title);
            holder.tvDescription.setText(item.description);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            ImageView ivImage;
            TextView tvTitle;
            TextView tvDescription;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                ivImage = itemView.findViewById(R.id.ivSlideImage);
                tvTitle = itemView.findViewById(R.id.tvSlideTitle);
                tvDescription = itemView.findViewById(R.id.tvSlideDescription);
            }
        }
    }
}
