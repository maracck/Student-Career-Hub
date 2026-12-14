package com.example.studentcareerhub.ui.common;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.studentcareerhub.databinding.ActivityDocumentViewerBinding;
import com.example.studentcareerhub.util.DocumentUploadHelper;
import com.example.studentcareerhub.util.SnackbarHelper;
import com.example.studentcareerhub.util.ToolbarHelper;
import com.google.firebase.firestore.FirebaseFirestoreException;

/**
 * Basic authorized viewer for files uploaded via {@link DocumentUploadHelper}.
 * Supports reassembled chunked Firestore Base64 images and external PDF/document links.
 */
public class DocumentViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_REF = "extra_file_ref";
    public static final String EXTRA_TITLE = "extra_title";

    private ActivityDocumentViewerBinding binding;

    public static void open(
            @NonNull Context context,
            @NonNull String fileReferenceOrUrl,
            @Nullable String title) {
        Intent intent = new Intent(context, DocumentViewerActivity.class);
        intent.putExtra(EXTRA_FILE_REF, fileReferenceOrUrl);
        if (!TextUtils.isEmpty(title)) {
            intent.putExtra(EXTRA_TITLE, title);
        }
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityDocumentViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String title = getIntent().getStringExtra(EXTRA_TITLE);
        ToolbarHelper.setupSecondaryToolbar(
                this,
                binding.toolbar,
                binding.getRoot(),
                !TextUtils.isEmpty(title) ? title : "Document Viewer");

        String fileReferenceOrUrl = getIntent().getStringExtra(EXTRA_FILE_REF);
        if (TextUtils.isEmpty(fileReferenceOrUrl)) {
            showError("Missing file reference.", false);
            return;
        }

        loadDocument(fileReferenceOrUrl);
    }

    private void loadDocument(@NonNull String fileReferenceOrUrl) {
        binding.progressBar.setVisibility(View.VISIBLE);
        binding.scrollImageContainer.setVisibility(View.GONE);
        binding.layoutExternalContainer.setVisibility(View.GONE);
        binding.layoutErrorContainer.setVisibility(View.GONE);

        DocumentUploadHelper.loadFile(fileReferenceOrUrl, new DocumentUploadHelper.LoadFileCallback() {
            @Override
            public void onImageLoaded(Bitmap bitmap, String fileName) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                binding.scrollImageContainer.setVisibility(View.VISIBLE);
                binding.tvFileName.setText(fileName);
                binding.ivDocumentPreview.setImageBitmap(bitmap);
            }

            @Override
            public void onExternalUrlLoaded(String externalUrl, String mimeType, String fileName) {
                if (isFinishing() || isDestroyed()) return;
                binding.progressBar.setVisibility(View.GONE);
                binding.layoutExternalContainer.setVisibility(View.VISIBLE);
                binding.tvExternalTitle.setText(fileName);
                binding.tvExternalUrl.setText(externalUrl);
                binding.btnOpenExternal.setOnClickListener(v -> openInExternalApp(externalUrl));

                // Attempt inline preview for HTTPS URLs; Google Docs viewer renders PDFs cleanly
                binding.webViewPreview.getSettings().setJavaScriptEnabled(false);
                if (externalUrl.toLowerCase(java.util.Locale.US).endsWith(".pdf")
                        || (mimeType != null && mimeType.contains("pdf"))) {
                    String viewerUrl = "https://docs.google.com/gview?embedded=true&url="
                            + Uri.encode(externalUrl);
                    binding.webViewPreview.loadUrl(viewerUrl);
                } else {
                    binding.webViewPreview.loadUrl(externalUrl);
                }
            }

            @Override
            public void onError(Exception exception) {
                if (isFinishing() || isDestroyed()) return;
                boolean denied = exception instanceof FirebaseFirestoreException
                        && ((FirebaseFirestoreException) exception).getCode()
                        == FirebaseFirestoreException.Code.PERMISSION_DENIED;
                String msg = denied
                        ? "You do not have permission to view this private verification document."
                        : (exception.getMessage() != null ? exception.getMessage() : "Unable to load document.");
                showError(msg, denied);
            }
        });
    }

    private void openInExternalApp(@NonNull String externalUrl) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)));
        } catch (Exception e) {
            SnackbarHelper.show(binding.getRoot(), "No app found to open this file.");
        }
    }

    private void showError(@NonNull String message, boolean permissionDenied) {
        binding.progressBar.setVisibility(View.GONE);
        binding.scrollImageContainer.setVisibility(View.GONE);
        binding.layoutExternalContainer.setVisibility(View.GONE);
        binding.layoutErrorContainer.setVisibility(View.VISIBLE);
        binding.tvErrorTitle.setText(permissionDenied ? "Access Denied" : "Cannot Open Document");
        binding.tvErrorMessage.setText(message);
    }
}
