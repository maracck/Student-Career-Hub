package com.example.studentcareerhub.util;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.studentcareerhub.BuildConfig;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CloudinaryUploadHelper {

    private static final String TAG = "CloudinaryUploadHelper";
    private static final int MAX_IMAGE_DIMENSION = 1024;
    private static final int JPEG_QUALITY = 85;
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024; // 10 MB Cloudinary free limit
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 45_000;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public interface UploadCallback {
        void onSuccess(@NonNull String secureUrl);
        void onError(@NonNull String errorMessage);
    }

    private CloudinaryUploadHelper() {}

    public static void uploadImage(@NonNull Context context,
                                   @NonNull Uri uri,
                                   @NonNull UploadCallback callback) {
        final Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                byte[] bytes;
                String mimeType = "image/jpeg";
                String fileName = "photo_" + System.currentTimeMillis() + ".jpg";

                try {
                    bytes = decodeAndCompressImage(appContext, uri);
                } catch (Exception decodeEx) {
                    Log.w(TAG, "ImageDecoder failed, falling back to raw stream", decodeEx);
                    bytes = readUriBytes(appContext, uri);
                    String detected = appContext.getContentResolver().getType(uri);
                    if (!TextUtils.isEmpty(detected)) {
                        mimeType = detected;
                    }
                }

                String url = performMultipartUpload("image", bytes, fileName, mimeType);
                MAIN_HANDLER.post(() -> callback.onSuccess(url));
            } catch (Exception e) {
                Log.e(TAG, "Image upload failed", e);
                String msg = e.getMessage() != null ? e.getMessage() : "Upload failed";
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    public static void uploadFile(@NonNull Context context,
                                  @NonNull Uri uri,
                                  @NonNull String fileName,
                                  @NonNull UploadCallback callback) {
        final Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                byte[] bytes = readUriBytes(appContext, uri);
                String mimeType = appContext.getContentResolver().getType(uri);
                if (TextUtils.isEmpty(mimeType)) {
                    mimeType = "application/octet-stream";
                }
                String safeName = TextUtils.isEmpty(fileName)
                        ? "file_" + System.currentTimeMillis()
                        : fileName.replaceAll("[\\r\\n\"]", "_");

                String url = performMultipartUpload("auto", bytes, safeName, mimeType);
                MAIN_HANDLER.post(() -> callback.onSuccess(url));
            } catch (Exception e) {
                Log.e(TAG, "File upload failed", e);
                String msg = e.getMessage() != null ? e.getMessage() : "Upload failed";
                MAIN_HANDLER.post(() -> callback.onError(msg));
            }
        });
    }

    private static byte[] decodeAndCompressImage(Context context, Uri uri) throws IOException {
        ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);
        Bitmap bitmap = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int maxDim = Math.max(width, height);
            if (maxDim > MAX_IMAGE_DIMENSION) {
                float scale = (float) MAX_IMAGE_DIMENSION / maxDim;
                decoder.setTargetSize(
                        Math.max(1, Math.round(width * scale)),
                        Math.max(1, Math.round(height * scale))
                );
            }
        });
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)) {
                throw new IOException("Failed to compress image");
            }
            byte[] result = baos.toByteArray();
            if (result.length > MAX_FILE_BYTES) {
                throw new IOException("Image exceeds 10 MB limit");
            }
            return result;
        } finally {
            bitmap.recycle();
        }
    }

    private static byte[] readUriBytes(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        try (InputStream is = resolver.openInputStream(uri)) {
            if (is == null) {
                throw new IOException("Unable to open selected file");
            }
            BufferedInputStream bis = new BufferedInputStream(is);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = bis.read(buffer)) != -1) {
                total += read;
                if (total > MAX_FILE_BYTES) {
                    throw new IOException("File exceeds 10 MB upload limit");
                }
                baos.write(buffer, 0, read);
            }
            if (total == 0) {
                throw new IOException("Selected file is empty");
            }
            return baos.toByteArray();
        }
    }

    private static String performMultipartUpload(String resourceType,
                                                 byte[] fileBytes,
                                                 String fileName,
                                                 String mimeType) throws Exception {
        String cloudName = BuildConfig.CLOUDINARY_CLOUD_NAME;
        String uploadPreset = BuildConfig.CLOUDINARY_UPLOAD_PRESET;
        if (TextUtils.isEmpty(cloudName) || TextUtils.isEmpty(uploadPreset)) {
            throw new IllegalStateException("Cloudinary is not configured in local.properties");
        }

        String boundary = "----SCHBoundary" + UUID.randomUUID().toString().replace("-", "");
        String endpoint = "https://api.cloudinary.com/v1_1/" + cloudName + "/" + resourceType + "/upload";

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (DataOutputStream out = new DataOutputStream(conn.getOutputStream())) {
            // upload_preset field
            out.writeBytes("--" + boundary + "\r\n");
            out.writeBytes("Content-Disposition: form-data; name=\"upload_preset\"\r\n\r\n");
            out.write(uploadPreset.getBytes(StandardCharsets.UTF_8));
            out.writeBytes("\r\n");

            // file field
            out.writeBytes("--" + boundary + "\r\n");
            out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n");
            out.writeBytes("Content-Type: " + mimeType + "\r\n\r\n");
            out.write(fileBytes);
            out.writeBytes("\r\n");

            out.writeBytes("--" + boundary + "--\r\n");
            out.flush();
        }

        int responseCode = conn.getResponseCode();
        InputStream responseStream = responseCode >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String responseBody = readStream(responseStream);
        conn.disconnect();

        if (responseCode < 200 || responseCode >= 300) {
            String errorMsg = "Upload failed (HTTP " + responseCode + ")";
            try {
                JSONObject errJson = new JSONObject(responseBody);
                JSONObject errObj = errJson.optJSONObject("error");
                if (errObj != null && !TextUtils.isEmpty(errObj.optString("message"))) {
                    errorMsg = errObj.optString("message");
                }
            } catch (Exception ignored) {}
            throw new IOException(errorMsg);
        }

        JSONObject json = new JSONObject(responseBody);
        String secureUrl = json.optString("secure_url");
        if (TextUtils.isEmpty(secureUrl)) {
            String rawUrl = json.optString("url");
            if (!TextUtils.isEmpty(rawUrl)) {
                secureUrl = rawUrl.replace("http://", "https://");
            }
        }
        if (TextUtils.isEmpty(secureUrl)) {
            throw new IOException("Upload succeeded but no URL was returned");
        }
        return secureUrl;
    }

    private static String readStream(InputStream is) throws IOException {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }
}
