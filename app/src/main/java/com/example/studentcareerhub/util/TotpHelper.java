package com.example.studentcareerhub.util;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;

import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Local RFC 6238 TOTP (6 digits, 30-second step, +-1 step window), ZXing QR code renderer,
 * and one-time backup code helper.
 *
 * <p>Secrets are generated and validated locally in the app and stored only under
 * {@code /users/{uid}/private/mfa}. Any external service fallback (such as authenticatorapi.com)
 * would transmit the shared secret to a third party and would be demo-only; it is intentionally
 * omitted here in favor of standard local RFC 6238 TOTP.</p>
 */
public final class TotpHelper {

    public static final int TOTP_DIGITS = 6;
    public static final long TIME_STEP_SECONDS = 30L;
    public static final int ALLOWED_STEP_WINDOW = 1;
    public static final int DEFAULT_BACKUP_CODE_COUNT = 6;
    public static final String ISSUER_NAME = "StudentCareerHub";

    private static final int SECRET_BYTE_LENGTH = 20;
    private static final char[] BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    private static final int[] BASE32_LOOKUP = new int[128];
    private static final char[] BACKUP_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    static {
        Arrays.fill(BASE32_LOOKUP, -1);
        for (int index = 0; index < BASE32_ALPHABET.length; index++) {
            BASE32_LOOKUP[BASE32_ALPHABET[index]] = index;
        }
    }

    private TotpHelper() {}

    /**
     * Generates a 160-bit cryptographically random secret encoded in Base32 (no padding).
     */
    @NonNull
    public static String generateSecret() {
        byte[] secretBytes = new byte[SECRET_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(secretBytes);
        return base32Encode(secretBytes);
    }

    /**
     * Encodes raw bytes as uppercase unpadded RFC 4648 Base32.
     */
    @NonNull
    public static String base32Encode(@NonNull byte[] rawBytes) {
        if (rawBytes.length == 0) {
            return "";
        }
        StringBuilder encoded = new StringBuilder((rawBytes.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte currentByte : rawBytes) {
            buffer = (buffer << 8) | (currentByte & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int charIndex = (buffer >> (bitsLeft - 5)) & 0x1F;
                encoded.append(BASE32_ALPHABET[charIndex]);
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            int charIndex = (buffer << (5 - bitsLeft)) & 0x1F;
            encoded.append(BASE32_ALPHABET[charIndex]);
        }
        return encoded.toString();
    }

    /**
     * Decodes a Base32 string (ignoring spaces, hyphens, padding, and casing).
     */
    @NonNull
    public static byte[] base32Decode(@Nullable String base32Secret) {
        if (base32Secret == null) {
            throw new IllegalArgumentException("Base32 secret is null");
        }
        String normalized = base32Secret
                .trim()
                .replace(" ", "")
                .replace("-", "")
                .replace("=", "")
                .toUpperCase(Locale.US);
        if (normalized.isEmpty()) {
            return new byte[0];
        }

        byte[] output = new byte[(normalized.length() * 5) / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int outIndex = 0;
        for (int index = 0; index < normalized.length(); index++) {
            char ch = normalized.charAt(index);
            if (ch >= BASE32_LOOKUP.length || BASE32_LOOKUP[ch] < 0) {
                throw new IllegalArgumentException("Invalid Base32 character: " + ch);
            }
            buffer = (buffer << 5) | BASE32_LOOKUP[ch];
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[outIndex++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return outIndex == output.length ? output : Arrays.copyOf(output, outIndex);
    }

    /**
     * Computes the 6-digit RFC 6238 TOTP code for the given Base32 secret and Unix timestamp (ms).
     */
    @NonNull
    public static String generateCode(@NonNull String base32Secret, long timeMillis) {
        byte[] secretKey = base32Decode(base32Secret);
        if (secretKey.length == 0) {
            throw new IllegalArgumentException("Secret must not be empty");
        }
        long counter = Math.floorDiv(timeMillis / 1000L, TIME_STEP_SECONDS);
        return generateCodeForCounter(secretKey, counter);
    }

    /**
     * Verifies a 6-digit candidate TOTP code allowing {@link #ALLOWED_STEP_WINDOW} steps on either side.
     */
    public static boolean verifyCode(
            @Nullable String base32Secret,
            @Nullable String candidateCode,
            long timeMillis) {
        if (base32Secret == null || candidateCode == null) {
            return false;
        }
        String trimmedCode = candidateCode.trim();
        if (trimmedCode.length() != TOTP_DIGITS) {
            return false;
        }
        for (int index = 0; index < trimmedCode.length(); index++) {
            if (!Character.isDigit(trimmedCode.charAt(index))) {
                return false;
            }
        }

        byte[] secretKey;
        try {
            secretKey = base32Decode(base32Secret);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        if (secretKey.length == 0) {
            return false;
        }

        long currentCounter = Math.floorDiv(timeMillis / 1000L, TIME_STEP_SECONDS);
        byte[] candidateBytes = trimmedCode.getBytes(StandardCharsets.US_ASCII);
        for (int offset = -ALLOWED_STEP_WINDOW; offset <= ALLOWED_STEP_WINDOW; offset++) {
            String expectedCode = generateCodeForCounter(secretKey, currentCounter + offset);
            if (MessageDigest.isEqual(
                    expectedCode.getBytes(StandardCharsets.US_ASCII), candidateBytes)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String generateCodeForCounter(@NonNull byte[] secretKey, long counter) {
        byte[] counterBytes = ByteBuffer.allocate(8).putLong(counter).array();
        try {
            Mac hmac = Mac.getInstance("HmacSHA1");
            hmac.init(new SecretKeySpec(secretKey, "HmacSHA1"));
            byte[] hash = hmac.doFinal(counterBytes);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return String.format(Locale.US, "%06d", otp);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA1 unavailable", exception);
        }
    }

    /**
     * Groups a Base32 secret into 4-character blocks for manual authenticator entry.
     */
    @NonNull
    public static String formatSecretForDisplay(@Nullable String base32Secret) {
        if (base32Secret == null) {
            return "";
        }
        String clean = base32Secret.replace(" ", "").toUpperCase(Locale.US);
        StringBuilder grouped = new StringBuilder();
        for (int index = 0; index < clean.length(); index++) {
            if (index > 0 && index % 4 == 0) {
                grouped.append(' ');
            }
            grouped.append(clean.charAt(index));
        }
        return grouped.toString();
    }

    /**
     * Builds a standard {@code otpauth://totp/...} URI compatible with Google Authenticator,
     * Authy, Microsoft Authenticator, and 1Password.
     */
    @NonNull
    public static String buildOtpAuthUri(
            @NonNull String issuer,
            @NonNull String accountEmail,
            @NonNull String base32Secret) {
        String encodedIssuer = urlEncode(issuer);
        String encodedAccount = urlEncode(accountEmail);
        return "otpauth://totp/" + encodedIssuer + ":" + encodedAccount
                + "?secret=" + urlEncode(base32Secret)
                + "&issuer=" + encodedIssuer
                + "&algorithm=SHA1&digits=" + TOTP_DIGITS
                + "&period=" + TIME_STEP_SECONDS;
    }

    @NonNull
    private static String urlEncode(@NonNull String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (Exception exception) {
            return value;
        }
    }

    /**
     * Renders an {@code otpauth://} URI into a crisp black-on-white QR code bitmap using ZXing.
     */
    @NonNull
    public static Bitmap renderQrCodeBitmap(@NonNull String otpAuthUri, int sizePx)
            throws WriterException {
        BitMatrix matrix = new MultiFormatWriter().encode(
                otpAuthUri, BarcodeFormat.QR_CODE, sizePx, sizePx);
        int width = matrix.getWidth();
        int height = matrix.getHeight();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowOffset = y * width;
            for (int x = 0; x < width; x++) {
                pixels[rowOffset + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    /**
     * Generates one-time recovery backup codes formatted as {@code XXXX-XXXX}.
     */
    @NonNull
    public static List<String> generateBackupCodes(int count) {
        int safeCount = Math.max(1, count);
        List<String> backupCodes = new ArrayList<>(safeCount);
        for (int item = 0; item < safeCount; item++) {
            StringBuilder code = new StringBuilder(9);
            for (int charPos = 0; charPos < 8; charPos++) {
                if (charPos == 4) {
                    code.append('-');
                }
                int randomIndex = SECURE_RANDOM.nextInt(BACKUP_CODE_ALPHABET.length);
                code.append(BACKUP_CODE_ALPHABET[randomIndex]);
            }
            backupCodes.add(code.toString());
        }
        return backupCodes;
    }

    /**
     * Normalizes and SHA-256 hashes a backup code so plain codes do not have to be stored.
     */
    @NonNull
    public static String hashBackupCode(@NonNull String rawCode) {
        String normalized = rawCode.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.US);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hashBytes.length * 2);
            for (byte value : hashBytes) {
                hex.append(String.format(Locale.US, "%02x", value & 0xFF));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    /**
     * Returns the index of the matching hashed backup code in {@code storedHashes}, or {@code -1}.
     */
    public static int verifyAndConsumeBackupCode(
            @Nullable String rawCode,
            @Nullable List<String> storedHashes) {
        if (rawCode == null || rawCode.trim().isEmpty()
                || storedHashes == null || storedHashes.isEmpty()) {
            return -1;
        }
        String candidateHash = hashBackupCode(rawCode);
        byte[] candidateBytes = candidateHash.getBytes(StandardCharsets.US_ASCII);
        for (int index = 0; index < storedHashes.size(); index++) {
            String storedHash = storedHashes.get(index);
            if (storedHash != null && MessageDigest.isEqual(
                    storedHash.getBytes(StandardCharsets.US_ASCII), candidateBytes)) {
                return index;
            }
        }
        return -1;
    }
}
