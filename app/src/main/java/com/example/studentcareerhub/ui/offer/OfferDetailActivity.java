package com.example.studentcareerhub.ui.offer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track G).
 * Fixed public signature: {@link #start(Context, String)}.
 */
public class OfferDetailActivity extends AppCompatActivity {

    public static final String EXTRA_APPLICATION_ID = "extra_application_id";

    public static void start(@NonNull Context context, @NonNull String applicationId) {
        Intent intent = new Intent(context, OfferDetailActivity.class);
        intent.putExtra(EXTRA_APPLICATION_ID, applicationId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Job Offer");
        binding.tvStubTitle.setText("Offer Details");
        binding.tvStubSubtitle.setText("Written offer review, acceptance, and confirmation records will be completed in Track G.");
    }
}
