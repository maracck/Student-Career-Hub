package com.example.studentcareerhub.util;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.media.ExifInterface;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.data.remote.FirestoreHelper;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shared upload helper for school IDs, business verification documents, resumes, and application
 * files. Enforces Firestore's 1 MiB document size limit by compressing images and splitting
 * payloads into chunk documents when needed, and uploads PDFs via the free external host with
 * a metadata document saved in Firestore.
 */
public final class DocumentUploadHelper {

    public enum Visibility {
        PRIVATE_VERIFICATION,
        APPLICATION_SHARED
    }

    public interface UploadCallback {
        void onSuccess(String fileReference, VerificationFileDoc metadata);
        void onError(Exception exception);
    }

    public interface LoadFileCallback {
        void onImageLoaded(Bitmap bitmap, String fileName);
        void onExternalUrlLoaded(String externalUrl, String mimeType, String fileName);
        void onError(Exception exception);
    }

    public interface DeleteCallback {
        void onSuccess();
        void onError(Exception exception);
    }

    public static final int MAX_FIRESTORE_DOC_BYTES = 1024 * 1024; // 1 MiB
    public static final int MAX_BASE64_CHUNK_CHARS = 700_000;
    public static final int MAX_IMAGE_SIDE_PIXELS = 1280;
    public static final int JPEG_QUALITY_PERCENT = 78;
    public static final String SCHEME_FIRESTORE = "firestore://";

    private static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool();

    private DocumentUploadHelper() {}

    private static void postToMain(@NonNull Runnable action) {
        new Handler(Looper.getMainLooper()).post(action);
    }

    /**
     * Uploads a user-selected image or PDF/document with the given visibility scope.
     */
    public static void uploadFile(
            @NonNull Context context,
            @NonNull Uri fileUri,
            @NonNull Visibility visibility,
            @NonNull UploadCallback callback) {
        String ownerUid = AuthHelper.getCurrentUid();
        if (TextUtils.isEmpty(ownerUid)) {
            postError(callback, new IllegalStateException("You must be signed in to upload files."));
            return;
        }

        Context appContext = context.getApplicationContext();
        ContentResolver resolver = appContext.getContentResolver();
        String fileName = resolveFileName(resolver, fileUri);
        String mimeType = resolveMimeType(resolver, fileUri, fileName);

        if (!isSupportedType(mimeType, fileName)) {
            postError(callback, new IllegalArgumentException(
                    "Unsupported file type. Upload a JPG, PNG, WebP, or PDF file."));
            return;
        }

        IO_EXECUTOR.execute(() -> {
            try {
                if (isImageMime(mimeType, fileName)) {
                    byte[] compressedJpeg = compressImageToJpeg(resolver, fileUri);
                    uploadCompressedImageBytes(ownerUid, fileName, "image/jpeg",
                            compressedJpeg, visibility, callback);
                } else {
                    if (!CloudinaryUploadUtil.isConfigured()) {
                        postError(callback, new IllegalStateException(
                                "External PDF host is not configured in local.properties."));
                        return;
                    }
                    String externalUrl = CloudinaryUploadUtil.uploadDocument(resolver, fileUri, fileName);
                    saveExternalUrlDoc(ownerUid, fileName, mimeType, externalUrl, visibility, callback);
                }
            } catch (Exception exception) {
                postError(callback, exception);
            }
        });
    }

    /**
     * Uploads raw or pre-compressed JPEG/PNG bytes as a single or chunked Firestore document set.
     * Useful for generated images and Stage 0 verification tests.
     */
    public static void uploadImageBytes(
            @NonNull String ownerUid,
            @NonNull String fileName,
            @NonNull String mimeType,
            @NonNull byte[] imageBytes,
            @NonNull Visibility visibility,
            @NonNull UploadCallback callback) {
        if (TextUtils.isEmpty(ownerUid)) {
            postError(callback, new IllegalArgumentException("ownerUid is required."));
            return;
        }
        IO_EXECUTOR.execute(() -> {
            try {
                uploadCompressedImageBytes(ownerUid, fileName, mimeType, imageBytes, visibility, callback);
            } catch (Exception exception) {
                postError(callback, exception);
            }
        });
    }

    private static void uploadCompressedImageBytes(
            @NonNull String ownerUid,
            @NonNull String fileName,
            @NonNull String mimeType,
            @NonNull byte[] imageBytes,
            @NonNull Visibility visibility,
            @NonNull UploadCallback callback) {
        String base64Payload = Base64.encodeToString(imageBytes, Base64.NO_WRAP);
        List<String> chunks = splitBase64IntoChunks(base64Payload, MAX_BASE64_CHUNK_CHARS);
        if (chunks.isEmpty()) {
            postError(callback, new IOException("Image payload is empty."));
            return;
        }

        String fileId = UUID.randomUUID().toString();
        CollectionReference targetCollection = resolveCollection(ownerUid, visibility);
        Date uploadTimestamp = new Date();

        VerificationFileDoc rootDoc = new VerificationFileDoc();
        rootDoc.fileId = fileId;
        rootDoc.parentFileId = fileId;
        rootDoc.isChunk = false;
        rootDoc.chunkIndex = 0;
        rootDoc.chunkCount = chunks.size();
        rootDoc.ownerUid = ownerUid;
        rootDoc.visibility = visibility.name();
        rootDoc.fileName = fileName;
        rootDoc.mimeType = mimeType;
        rootDoc.storageType = VerificationFileDoc.STORAGE_FIRESTORE_BASE64;
        rootDoc.base64Data = chunks.get(0);
        rootDoc.byteSize = imageBytes.length;
        rootDoc.uploadedAt = uploadTimestamp;

        if (estimateFirestoreDocBytes(rootDoc) >= MAX_FIRESTORE_DOC_BYTES) {
            postError(callback, new IOException("Encoded document exceeds Firestore 1 MiB limit."));
            return;
        }

        List<WriteBatch> batches = new ArrayList<>();
        FirebaseFirestore db = FirestoreHelper.getInstance().getDb();
        WriteBatch currentBatch = db.batch();
        int opsInBatch = 0;

        currentBatch.set(targetCollection.document(fileId), rootDoc);
        opsInBatch++;

        for (int index = 1; index < chunks.size(); index++) {
            VerificationFileDoc chunkDoc = new VerificationFileDoc();
            chunkDoc.fileId = fileId + "_chunk_" + index;
            chunkDoc.parentFileId = fileId;
            chunkDoc.isChunk = true;
            chunkDoc.chunkIndex = index;
            chunkDoc.chunkCount = chunks.size();
            chunkDoc.ownerUid = ownerUid;
            chunkDoc.visibility = visibility.name();
            chunkDoc.fileName = fileName;
            chunkDoc.mimeType = mimeType;
            chunkDoc.storageType = VerificationFileDoc.STORAGE_FIRESTORE_BASE64;
            chunkDoc.base64Data = chunks.get(index);
            chunkDoc.byteSize = imageBytes.length;
            chunkDoc.uploadedAt = uploadTimestamp;

            if (estimateFirestoreDocBytes(chunkDoc) >= MAX_FIRESTORE_DOC_BYTES) {
                postError(callback, new IOException("Chunk document exceeds Firestore 1 MiB limit."));
                return;
            }

            if (opsInBatch >= 450) {
                batches.add(currentBatch);
                currentBatch = db.batch();
                opsInBatch = 0;
            }
            currentBatch.set(targetCollection.document(chunkDoc.fileId), chunkDoc);
            opsInBatch++;
        }
        batches.add(currentBatch);

        List<Task<Void>> commitTasks = new ArrayList<>();
        for (WriteBatch batch : batches) {
            commitTasks.add(batch.commit());
        }

        String fileReference = buildFileReference(ownerUid, fileId, visibility);
        Tasks.whenAllComplete(commitTasks)
                .addOnSuccessListener(tasks -> {
                    for (Task<?> task : tasks) {
                        if (!task.isSuccessful()) {
                            Exception error = task.getException() != null
                                    ? task.getException()
                                    : new IOException("Failed to write file chunks.");
                            postError(callback, error);
                            return;
                        }
                    }
                    postSuccess(callback, fileReference, rootDoc);
                })
                .addOnFailureListener(exception -> postError(callback, exception));
    }

    private static void saveExternalUrlDoc(
            @NonNull String ownerUid,
            @NonNull String fileName,
            @NonNull String mimeType,
            @NonNull String externalUrl,
            @NonNull Visibility visibility,
            @NonNull UploadCallback callback) {
        String fileId = UUID.randomUUID().toString();
        CollectionReference targetCollection = resolveCollection(ownerUid, visibility);

        VerificationFileDoc doc = new VerificationFileDoc();
        doc.fileId = fileId;
        doc.parentFileId = fileId;
        doc.isChunk = false;
        doc.chunkIndex = 0;
        doc.chunkCount = 1;
        doc.ownerUid = ownerUid;
        doc.visibility = visibility.name();
        doc.fileName = fileName;
        doc.mimeType = mimeType;
        doc.storageType = VerificationFileDoc.STORAGE_EXTERNAL_URL;
        doc.externalUrl = externalUrl;
        doc.uploadedAt = new Date();

        String fileReference = buildFileReference(ownerUid, fileId, visibility);
        targetCollection.document(fileId).set(doc)
                .addOnSuccessListener(unused -> postSuccess(callback, fileReference, doc))
                .addOnFailureListener(exception -> postError(callback, exception));
    }

    /**
     * Resolves a {@code firestore://...} reference or an external {@code https://...} URL and
     * returns either a decoded {@link Bitmap} or the external document URL.
     */
    public static void loadFile(
            @Nullable String fileReferenceOrUrl,
            @NonNull LoadFileCallback callback) {
        if (TextUtils.isEmpty(fileReferenceOrUrl)) {
            postToMain(() -> callback.onError(new IllegalArgumentException("Empty file reference.")));
            return;
        }

        String trimmed = fileReferenceOrUrl.trim();
        if (!trimmed.startsWith(SCHEME_FIRESTORE)) {
            postToMain(() -> callback.onExternalUrlLoaded(trimmed, guessMimeFromUrl(trimmed), "Document"));
            return;
        }

        DocumentReference rootRef = parseFileReference(trimmed);
        if (rootRef == null) {
            postToMain(() -> callback.onError(new IllegalArgumentException("Invalid file reference: " + trimmed)));
            return;
        }

        rootRef.get()
                .addOnSuccessListener(rootSnapshot -> {
                    if (!rootSnapshot.exists()) {
                        callback.onError(new IOException("File document not found."));
                        return;
                    }
                    VerificationFileDoc rootDoc = rootSnapshot.toObject(VerificationFileDoc.class);
                    if (rootDoc == null) {
                        callback.onError(new IOException("Could not parse file metadata."));
                        return;
                    }
                    String resolvedName = !TextUtils.isEmpty(rootDoc.fileName) ? rootDoc.fileName : "Document";
                    if (VerificationFileDoc.STORAGE_EXTERNAL_URL.equals(rootDoc.storageType)
                            && !TextUtils.isEmpty(rootDoc.externalUrl)) {
                        callback.onExternalUrlLoaded(rootDoc.externalUrl, rootDoc.mimeType, resolvedName);
                        return;
                    }

                    int chunkCount = Math.max(1, rootDoc.chunkCount);
                    if (chunkCount == 1) {
                        decodeAndDeliverBitmap(rootDoc.base64Data, resolvedName, callback);
                        return;
                    }

                    CollectionReference parentCollection = rootRef.getParent();
                    String baseFileId = !TextUtils.isEmpty(rootDoc.parentFileId)
                            ? rootDoc.parentFileId
                            : rootSnapshot.getId();
                    List<Task<DocumentSnapshot>> chunkTasks = new ArrayList<>();
                    for (int index = 1; index < chunkCount; index++) {
                        chunkTasks.add(parentCollection.document(baseFileId + "_chunk_" + index).get());
                    }

                    Tasks.whenAllSuccess(chunkTasks)
                            .addOnSuccessListener(results -> {
                                List<String> orderedChunks = new ArrayList<>();
                                orderedChunks.add(rootDoc.base64Data != null ? rootDoc.base64Data : "");
                                for (Object result : results) {
                                    DocumentSnapshot snap = (DocumentSnapshot) result;
                                    VerificationFileDoc chunk = snap.toObject(VerificationFileDoc.class);
                                    orderedChunks.add(chunk != null && chunk.base64Data != null ? chunk.base64Data : "");
                                }
                                String fullBase64 = reassembleBase64Chunks(orderedChunks);
                                decodeAndDeliverBitmap(fullBase64, resolvedName, callback);
                            })
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Deletes a Firestore-backed file and all of its chunk documents (for "My data" or cleanup).
     */
    public static void deleteUploadedFile(
            @Nullable String fileReference,
            @Nullable DeleteCallback callback) {
        if (TextUtils.isEmpty(fileReference) || !fileReference.startsWith(SCHEME_FIRESTORE)) {
            if (callback != null) postToMain(callback::onSuccess);
            return;
        }
        DocumentReference rootRef = parseFileReference(fileReference);
        if (rootRef == null) {
            if (callback != null) {
                postToMain(() -> callback.onError(new IllegalArgumentException("Invalid file reference.")));
            }
            return;
        }
        rootRef.get()
                .addOnSuccessListener(snapshot -> {
                    if (!snapshot.exists()) {
                        if (callback != null) callback.onSuccess();
                        return;
                    }
                    VerificationFileDoc rootDoc = snapshot.toObject(VerificationFileDoc.class);
                    int chunkCount = rootDoc != null ? Math.max(1, rootDoc.chunkCount) : 1;
                    String baseId = rootDoc != null && !TextUtils.isEmpty(rootDoc.parentFileId)
                            ? rootDoc.parentFileId : snapshot.getId();
                    WriteBatch batch = FirestoreHelper.getInstance().getDb().batch();
                    batch.delete(rootRef);
                    CollectionReference parentCol = rootRef.getParent();
                    for (int index = 1; index < chunkCount; index++) {
                        batch.delete(parentCol.document(baseId + "_chunk_" + index));
                    }
                    batch.commit()
                            .addOnSuccessListener(unused -> {
                                if (callback != null) callback.onSuccess();
                            })
                            .addOnFailureListener(e -> {
                                if (callback != null) callback.onError(e);
                            });
                })
                .addOnFailureListener(e -> {
                    if (callback != null) callback.onError(e);
                });
    }

    private static void decodeAndDeliverBitmap(
            @Nullable String base64Payload,
            @NonNull String fileName,
            @NonNull LoadFileCallback callback) {
        if (TextUtils.isEmpty(base64Payload)) {
            postToMain(() -> callback.onError(new IOException("No image data stored in document.")));
            return;
        }
        IO_EXECUTOR.execute(() -> {
            try {
                byte[] decodedBytes = Base64.decode(base64Payload, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.length);
                if (bitmap == null) {
                    postToMain(() -> callback.onError(new IOException("Unable to decode stored image.")));
                } else {
                    postToMain(() -> callback.onImageLoaded(bitmap, fileName));
                }
            } catch (Exception exception) {
                postToMain(() -> callback.onError(exception));
            }
        });
    }

    @NonNull
    public static List<String> splitBase64IntoChunks(@Nullable String base64Payload, int maxChunkChars) {
        List<String> chunks = new ArrayList<>();
        if (base64Payload == null || base64Payload.isEmpty()) {
            return chunks;
        }
        int safeChunkSize = Math.max(1, maxChunkChars);
        int length = base64Payload.length();
        for (int start = 0; start < length; start += safeChunkSize) {
            int end = Math.min(length, start + safeChunkSize);
            chunks.add(base64Payload.substring(start, end));
        }
        return chunks;
    }

    @NonNull
    public static String reassembleBase64Chunks(@Nullable List<String> orderedChunks) {
        if (orderedChunks == null || orderedChunks.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String chunk : orderedChunks) {
            if (chunk != null) {
                builder.append(chunk);
            }
        }
        return builder.toString();
    }

    /**
     * Conservative upper-bound estimate of a {@link VerificationFileDoc} serialized in Firestore
     * (field names + string UTF-8 bytes + framing overhead) to verify it stays strictly under 1 MiB.
     */
    public static int estimateFirestoreDocBytes(@NonNull VerificationFileDoc fileDoc) {
        int bytes = 512; // fixed overhead for timestamps, booleans, ints, and field keys
        bytes += utf8Len(fileDoc.fileId);
        bytes += utf8Len(fileDoc.parentFileId);
        bytes += utf8Len(fileDoc.ownerUid);
        bytes += utf8Len(fileDoc.visibility);
        bytes += utf8Len(fileDoc.fileName);
        bytes += utf8Len(fileDoc.mimeType);
        bytes += utf8Len(fileDoc.storageType);
        bytes += utf8Len(fileDoc.base64Data);
        bytes += utf8Len(fileDoc.externalUrl);
        return bytes;
    }

    private static int utf8Len(@Nullable String value) {
        return value == null ? 0 : value.getBytes(StandardCharsets.UTF_8).length;
    }

    @NonNull
    public static String buildFileReference(
            @NonNull String ownerUid,
            @NonNull String fileId,
            @NonNull Visibility visibility) {
        if (visibility == Visibility.PRIVATE_VERIFICATION) {
            return SCHEME_FIRESTORE
                    + AppConstants.COL_VERIFICATION_DOCS + "/"
                    + ownerUid + "/"
                    + AppConstants.SUBCOL_VERIFICATION_FILES + "/"
                    + fileId;
        }
        return SCHEME_FIRESTORE + AppConstants.COL_SHARED_UPLOADS + "/" + fileId;
    }

    @Nullable
    public static DocumentReference parseFileReference(@NonNull String fileReference) {
        if (!fileReference.startsWith(SCHEME_FIRESTORE)) {
            return null;
        }
        String path = fileReference.substring(SCHEME_FIRESTORE.length());
        String[] segments = path.split("/");
        FirestoreHelper helper = FirestoreHelper.getInstance();
        if (segments.length == 4
                && AppConstants.COL_VERIFICATION_DOCS.equals(segments[0])
                && AppConstants.SUBCOL_VERIFICATION_FILES.equals(segments[2])) {
            return helper.verificationFileDoc(segments[1], segments[3]);
        }
        if (segments.length == 2 && AppConstants.COL_SHARED_UPLOADS.equals(segments[0])) {
            return helper.sharedUploadDoc(segments[1]);
        }
        return null;
    }

    @NonNull
    private static CollectionReference resolveCollection(@NonNull String ownerUid, @NonNull Visibility visibility) {
        FirestoreHelper helper = FirestoreHelper.getInstance();
        if (visibility == Visibility.PRIVATE_VERIFICATION) {
            return helper.verificationFilesCol(ownerUid);
        }
        return helper.sharedUploadsCol();
    }

    @NonNull
    private static byte[] compressImageToJpeg(@NonNull ContentResolver resolver, @NonNull Uri imageUri)
            throws IOException {
        BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
        boundsOptions.inJustDecodeBounds = true;
        try (InputStream boundsStream = resolver.openInputStream(imageUri)) {
            if (boundsStream == null) {
                throw new IOException("Unable to open selected image.");
            }
            BitmapFactory.decodeStream(boundsStream, null, boundsOptions);
        }

        int downsampleFactor = 1;
        while (boundsOptions.outWidth / (downsampleFactor * 2) >= MAX_IMAGE_SIDE_PIXELS
                && boundsOptions.outHeight / (downsampleFactor * 2) >= MAX_IMAGE_SIDE_PIXELS) {
            downsampleFactor *= 2;
        }

        BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
        decodeOptions.inSampleSize = downsampleFactor;
        Bitmap decodedBitmap;
        try (InputStream imageStream = resolver.openInputStream(imageUri)) {
            if (imageStream == null) {
                throw new IOException("Unable to open selected image.");
            }
            decodedBitmap = BitmapFactory.decodeStream(imageStream, null, decodeOptions);
        }
        if (decodedBitmap == null) {
            throw new IOException("Could not decode image.");
        }

        Bitmap rotatedBitmap = applyExifRotation(resolver, imageUri, decodedBitmap);
        float scaleFactor = Math.min(1f,
                (float) MAX_IMAGE_SIDE_PIXELS
                        / Math.max(rotatedBitmap.getWidth(), rotatedBitmap.getHeight()));
        int targetWidth = Math.max(1, Math.round(rotatedBitmap.getWidth() * scaleFactor));
        int targetHeight = Math.max(1, Math.round(rotatedBitmap.getHeight() * scaleFactor));
        Bitmap scaledBitmap = Bitmap.createScaledBitmap(rotatedBitmap, targetWidth, targetHeight, true);

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY_PERCENT, outputStream);

        if (scaledBitmap != rotatedBitmap) scaledBitmap.recycle();
        if (rotatedBitmap != decodedBitmap) rotatedBitmap.recycle();
        decodedBitmap.recycle();

        return outputStream.toByteArray();
    }

    private static Bitmap applyExifRotation(
            @NonNull ContentResolver resolver,
            @NonNull Uri imageUri,
            @NonNull Bitmap source) {
        int rotationDegrees = 0;
        try (InputStream exifStream = resolver.openInputStream(imageUri)) {
            if (exifStream != null) {
                ExifInterface exif = new ExifInterface(exifStream);
                int orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
                    rotationDegrees = 90;
                } else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
                    rotationDegrees = 180;
                } else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
                    rotationDegrees = 270;
                }
            }
        } catch (IOException ignored) {
            return source;
        }
        if (rotationDegrees == 0) return source;
        Matrix matrix = new Matrix();
        matrix.postRotate(rotationDegrees);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }

    @NonNull
    private static String resolveFileName(@NonNull ContentResolver resolver, @NonNull Uri uri) {
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex >= 0) {
                        String name = cursor.getString(nameIndex);
                        if (!TextUtils.isEmpty(name)) {
                            return name;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        String lastSegment = uri.getLastPathSegment();
        return !TextUtils.isEmpty(lastSegment) ? lastSegment : "file_" + System.currentTimeMillis();
    }

    @NonNull
    private static String resolveMimeType(
            @NonNull ContentResolver resolver,
            @NonNull Uri uri,
            @NonNull String fileName) {
        String mimeType = resolver.getType(uri);
        if (!TextUtils.isEmpty(mimeType)) {
            return mimeType.toLowerCase(Locale.US);
        }
        String lowerName = fileName.toLowerCase(Locale.US);
        if (lowerName.endsWith(".pdf")) return "application/pdf";
        if (lowerName.endsWith(".png")) return "image/png";
        if (lowerName.endsWith(".webp")) return "image/webp";
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")) return "image/jpeg";
        if (lowerName.endsWith(".doc")) return "application/msword";
        if (lowerName.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        return "application/octet-stream";
    }

    private static boolean isSupportedType(@NonNull String mimeType, @NonNull String fileName) {
        if (isImageMime(mimeType, fileName)) return true;
        String lowerName = fileName.toLowerCase(Locale.US);
        return "application/pdf".equals(mimeType)
                || "application/msword".equals(mimeType)
                || "application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mimeType)
                || lowerName.endsWith(".pdf")
                || lowerName.endsWith(".doc")
                || lowerName.endsWith(".docx");
    }

    private static boolean isImageMime(@NonNull String mimeType, @NonNull String fileName) {
        if (mimeType.startsWith("image/")) {
            return "image/jpeg".equals(mimeType)
                    || "image/jpg".equals(mimeType)
                    || "image/png".equals(mimeType)
                    || "image/webp".equals(mimeType);
        }
        String lowerName = fileName.toLowerCase(Locale.US);
        return lowerName.endsWith(".jpg")
                || lowerName.endsWith(".jpeg")
                || lowerName.endsWith(".png")
                || lowerName.endsWith(".webp");
    }

    @NonNull
    private static String guessMimeFromUrl(@NonNull String url) {
        String lower = url.toLowerCase(Locale.US);
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp")) {
            return "image/*";
        }
        return "application/pdf";
    }

    private static void postSuccess(
            @NonNull UploadCallback callback,
            @NonNull String fileReference,
            @NonNull VerificationFileDoc metadata) {
        postToMain(() -> callback.onSuccess(fileReference, metadata));
    }

    private static void postError(@NonNull UploadCallback callback, @NonNull Exception exception) {
        postToMain(() -> callback.onError(exception));
    }
}
