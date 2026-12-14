package com.example.studentcareerhub.ui.support;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityStage0StubBinding;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Stage 0 cross-track stub (owned by Track P).
 */
public class HelpActivity extends AppCompatActivity {

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, HelpActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ActivityStage0StubBinding binding = ActivityStage0StubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ToolbarHelper.setupSecondaryToolbar(this, binding.toolbar, binding.getRoot(), "Help & Support");
        binding.tvStubTitle.setText("Help & Problem Reporting");
        binding.tvStubSubtitle.setText("General support and problem reporting will be completed in Track P.");
    }
}
