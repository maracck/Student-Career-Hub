package com.example.studentcareerhub.util;

import android.content.ContentResolver;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.BuildConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Uploads PDF/DOC/DOCX documents (resumes, business permits) to Cloudinary via an unsigned preset.
 */
public final class CloudinaryUploadUtil {

    public static final int MAX_DOCUMENT_BYTES = 5 * 1024 * 1024; // 5 MB

    private static final Set<String> ACCEPTED_MIME_TYPES = new HashSet<>(Arrays.asList(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "image/jpeg",
            "image/png"
    ));

    private static final Set<String> ACCEPTED_EXTENSIONS = new HashSet<>(Arrays.asList(
            "pdf", "doc", "docx", "jpg", "jpeg", "png"
    ));

    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient();

    private CloudinaryUploadUtil() {}

    public static boolean isConfigured() {
        return !TextUtils.isEmpty(BuildConfig.CLOUDINARY_CLOUD_NAME)
                && !TextUtils.isEmpty(BuildConfig.CLOUDINARY_UPLOAD_PRESET);
    }

    public static boolean isAcceptedDocument(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri uri,
            @NonNull String fileName,
            boolean allowImages) {
        String mimeType = contentResolver.getType(uri);
        if (!TextUtils.isEmpty(mimeType)) {
            if (mimeType.startsWith("image/")) {
                return allowImages && ACCEPTED_MIME_TYPES.contains(mimeType.toLowerCase(Locale.US));
            }
            if (ACCEPTED_MIME_TYPES.contains(mimeType.toLowerCase(Locale.US))) {
                return true;
            }
        }
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex >= 0 && dotIndex < fileName.length() - 1) {
            String ext = fileName.substring(dotIndex + 1).toLowerCase(Locale.US);
            if (!allowImages && ("jpg".equals(ext) || "jpeg".equals(ext) || "png".equals(ext))) {
                return false;
            }
            return ACCEPTED_EXTENSIONS.contains(ext);
        }
        return false;
    }

    @NonNull
    public static String uploadDocument(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri documentUri,
            @NonNull String documentFileName) throws IOException, JSONException {
        if (!isConfigured()) {
            throw new IOException("Cloudinary is not configured in local.properties");
        }

        ByteArrayOutputStream documentBytesStream = new ByteArrayOutputStream();
        try (InputStream documentInputStream = contentResolver.openInputStream(documentUri)) {
            if (documentInputStream == null) {
                throw new IOException("Unable to read selected file");
            }
            byte[] readBuffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = documentInputStream.read(readBuffer)) != -1) {
                documentBytesStream.write(readBuffer, 0, bytesRead);
                if (documentBytesStream.size() > MAX_DOCUMENT_BYTES) {
                    throw new IOException("File exceeds the 5 MB size limit");
                }
            }
        }

        String documentMimeType = contentResolver.getType(documentUri);
        if (TextUtils.isEmpty(documentMimeType)) {
            documentMimeType = "application/octet-stream";
        }

        RequestBody uploadRequestBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("upload_preset", BuildConfig.CLOUDINARY_UPLOAD_PRESET)
                .addFormDataPart("file", documentFileName, RequestBody.create(
                        documentBytesStream.toByteArray(),
                        MediaType.parse(documentMimeType)))
                .build();

        String resourceType = documentMimeType.startsWith("image/") ? "image" : "raw";

        Request uploadRequest = new Request.Builder()
                .url("https://api.cloudinary.com/v1_1/"
                        + BuildConfig.CLOUDINARY_CLOUD_NAME + "/" + resourceType + "/upload")
                .post(uploadRequestBody)
                .build();

        try (Response uploadResponse = HTTP_CLIENT.newCall(uploadRequest).execute()) {
            if (!uploadResponse.isSuccessful()) {
                throw new IOException("Upload failed with code " + uploadResponse.code());
            }
            if (uploadResponse.body() == null) {
                throw new IOException("Empty response from upload server");
            }
            return new JSONObject(uploadResponse.body().string()).getString("secure_url");
        }
    }
}
