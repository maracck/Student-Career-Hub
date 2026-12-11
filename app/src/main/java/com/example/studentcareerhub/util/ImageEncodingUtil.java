package com.example.studentcareerhub.util;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Compresses and encodes picked images to compact Base64 strings for Firestore storage.
 */
public final class ImageEncodingUtil {

    private static final int MAX_IMAGE_SIDE_PIXELS = 256;
    private static final int JPEG_QUALITY_PERCENT = 70;

    private ImageEncodingUtil() {}

    @NonNull
    public static String encodeImageToBase64(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri imageUri) throws IOException {
        BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
        boundsOptions.inJustDecodeBounds = true;
        try (InputStream boundsStream = contentResolver.openInputStream(imageUri)) {
            if (boundsStream == null) {
                throw new IOException("Unable to open image stream");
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
        try (InputStream imageStream = contentResolver.openInputStream(imageUri)) {
            if (imageStream == null) {
                throw new IOException("Unable to open image stream");
            }
            decodedBitmap = BitmapFactory.decodeStream(imageStream, null, decodeOptions);
        }

        if (decodedBitmap == null) {
            throw new IOException("Unable to decode image");
        }

        Bitmap rotatedBitmap = applyExifRotation(contentResolver, imageUri, decodedBitmap);
        float scaleFactor = Math.min(1f,
                (float) MAX_IMAGE_SIDE_PIXELS
                        / Math.max(rotatedBitmap.getWidth(), rotatedBitmap.getHeight()));

        int targetWidth = Math.max(1, Math.round(rotatedBitmap.getWidth() * scaleFactor));
        int targetHeight = Math.max(1, Math.round(rotatedBitmap.getHeight() * scaleFactor));
        Bitmap scaledBitmap = Bitmap.createScaledBitmap(rotatedBitmap, targetWidth, targetHeight, true);

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY_PERCENT, outputStream);

        if (scaledBitmap != rotatedBitmap) {
            scaledBitmap.recycle();
        }
        if (rotatedBitmap != decodedBitmap) {
            rotatedBitmap.recycle();
        }
        decodedBitmap.recycle();

        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP);
    }

    private static Bitmap applyExifRotation(
            @NonNull ContentResolver contentResolver,
            @NonNull Uri imageUri,
            @NonNull Bitmap source) {
        int rotationDegrees = 0;
        try (InputStream exifStream = contentResolver.openInputStream(imageUri)) {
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

        if (rotationDegrees == 0) {
            return source;
        }

        Matrix matrix = new Matrix();
        matrix.postRotate(rotationDegrees);
        return Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
    }
}
