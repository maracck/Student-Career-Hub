package com.example.studentcareerhub.ui.admin;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.databinding.ActivityStage0ToolsBinding;
import com.example.studentcareerhub.ui.common.DocumentViewerActivity;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.Stage0SeedHelper;
import com.example.studentcareerhub.util.ToolbarHelper;

/**
 * Admin / developer utility screen to execute Stage 0 migration, seed test accounts/jobs/18
 * statuses, and test image/PDF uploads via {@link DocumentUploadHelper}.
 */
public class Stage0ToolsActivity extends AppCompatActivity {

    private ActivityStage0ToolsBinding binding;
    @Nullable private String lastUploadedReference;

    private final ActivityResultLauncher<String[]> imagePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    uploadSelectedFile(uri, DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
                }
            });

    private final ActivityResultLauncher<String[]> pdfPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    uploadSelectedFile(uri, DocumentUploadHelper.Visibility.APPLICATION_SHARED);
                }
            });

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, Stage0ToolsActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityStage0ToolsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ToolbarHelper.setupSecondaryToolbar(
                this, binding.toolbar, binding.getRoot(), "Stage 0 Seed & Checks");

        Stage0SeedHelper.LogCallback callback = new Stage0SeedHelper.LogCallback() {
            @Override
            public void onLog(@NonNull String line) {
                runOnUiThread(() -> appendLog(line));
            }

            @Override
            public void onComplete(boolean success, @NonNull String summary) {
                runOnUiThread(() -> {
                    setButtonsEnabled(true);
                    appendLog((success ? "[OK] " : "[FAIL] ") + summary);
                });
            }
        };

        binding.btnRunMigration.setOnClickListener(v -> {
            setButtonsEnabled(false);
            Stage0SeedHelper.runOneTimeMigration(callback);
        });

        binding.btnSeedSampleData.setOnClickListener(v -> {
            setButtonsEnabled(false);
            Stage0SeedHelper.seedSampleData(callback);
        });

        binding.btnRunUploadAuditSelfTest.setOnClickListener(v -> {
            setButtonsEnabled(false);
            Stage0SeedHelper.runUploadAndAuditSelfTest(callback);
        });

        binding.btnPickTestImage.setOnClickListener(v ->
                imagePickerLauncher.launch(new String[]{"image/*"}));

        binding.btnPickTestPdf.setOnClickListener(v ->
                pdfPickerLauncher.launch(new String[]{"application/pdf"}));

        binding.btnOpenLastUploaded.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(lastUploadedReference)) {
                DocumentViewerActivity.open(this, lastUploadedReference, "Uploaded Test File");
            }
        });
    }

    private void uploadSelectedFile(
            @NonNull Uri uri,
            @NonNull DocumentUploadHelper.Visibility visibility) {
        setButtonsEnabled(false);
        appendLog("Uploading " + visibility.name() + " file...");
        DocumentUploadHelper.uploadFile(this, uri, visibility, new DocumentUploadHelper.UploadCallback() {
            @Override
            public void onSuccess(String fileReference, VerificationFileDoc metadata) {
                setButtonsEnabled(true);
                lastUploadedReference = fileReference;
                binding.btnOpenLastUploaded.setVisibility(View.VISIBLE);
                appendLog("[OK] Uploaded " + metadata.fileName + " -> " + fileReference
                        + " (storage=" + metadata.storageType + ", chunks=" + metadata.chunkCount + ")");
            }

            @Override
            public void onError(Exception exception) {
                setButtonsEnabled(true);
                appendLog("[FAIL] Upload error: " + exception.getMessage());
            }
        });
    }

    private void appendLog(@NonNull String line) {
        binding.tvLogOutput.append(line + "\n");
    }

    private void setButtonsEnabled(boolean enabled) {
        binding.btnRunMigration.setEnabled(enabled);
        binding.btnSeedSampleData.setEnabled(enabled);
        binding.btnRunUploadAuditSelfTest.setEnabled(enabled);
        binding.btnPickTestImage.setEnabled(enabled);
        binding.btnPickTestPdf.setEnabled(enabled);
    }
}
