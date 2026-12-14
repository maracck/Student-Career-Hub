package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.util.AccountGateHelper;
import com.example.studentcareerhub.util.AccountGateHelper.GateDestination;
import com.example.studentcareerhub.util.TotpHelper;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Unit tests for Track E1 (TOTP RFC 6238, backup codes, account gating, and student birthDate validation).
 */
public class TrackE1AccountTest {

    // RFC 6238 Appendix B SHA-1 test secret: ASCII "12345678901234567890"
    private static final String RFC6238_BASE32_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    public void totp_base32RoundTrip_matchesOriginalBytes() {
        byte[] original = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        String encoded = TotpHelper.base32Encode(original);
        assertEquals(RFC6238_BASE32_SECRET, encoded);
        byte[] decoded = TotpHelper.base32Decode(encoded);
        assertEquals(new String(original, StandardCharsets.US_ASCII),
                new String(decoded, StandardCharsets.US_ASCII));
    }

    @Test
    public void totp_rfc6238Sha1Vectors_matchExpectedSixDigits() {
        // RFC 6238 SHA-1 (8-digit mod 1_000_000 -> last 6 digits):
        // T=59s -> 94287082 -> 287082
        assertEquals("287082", TotpHelper.generateCode(RFC6238_BASE32_SECRET, 59_000L));
        // T=1111111109s -> 07081804 -> 081804
        assertEquals("081804", TotpHelper.generateCode(RFC6238_BASE32_SECRET, 1_111_111_109_000L));
        // T=1234567890s -> 89005924 -> 005924
        assertEquals("005924", TotpHelper.generateCode(RFC6238_BASE32_SECRET, 1_234_567_890_000L));
    }

    @Test
    public void totp_verifyCode_acceptsPlusMinusOneStepAndRejectsTwoSteps() {
        long baseTimeMillis = 1_700_000_010_000L; // inside step
        String currentCode = TotpHelper.generateCode(RFC6238_BASE32_SECRET, baseTimeMillis);
        String previousStepCode = TotpHelper.generateCode(RFC6238_BASE32_SECRET, baseTimeMillis - 30_000L);
        String nextStepCode = TotpHelper.generateCode(RFC6238_BASE32_SECRET, baseTimeMillis + 30_000L);
        String twoStepsAwayCode = TotpHelper.generateCode(RFC6238_BASE32_SECRET, baseTimeMillis + 60_000L);

        assertTrue(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, currentCode, baseTimeMillis));
        assertTrue(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, previousStepCode, baseTimeMillis));
        assertTrue(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, nextStepCode, baseTimeMillis));
        assertFalse(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, twoStepsAwayCode, baseTimeMillis));
        assertFalse(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, "12ab56", baseTimeMillis));
        assertFalse(TotpHelper.verifyCode(RFC6238_BASE32_SECRET, "12345", baseTimeMillis));
    }

    @Test
    public void totp_otpAuthUriAndBackupCodes_workCorrectly() {
        String secret = TotpHelper.generateSecret();
        assertEquals(32, secret.length());
        String uri = TotpHelper.buildOtpAuthUri("StudentCareerHub", "student@test.local", secret);
        assertTrue(uri.startsWith("otpauth://totp/StudentCareerHub:"));
        assertTrue(uri.contains("secret=" + secret));
        assertTrue(uri.contains("digits=6"));
        assertTrue(uri.contains("period=30"));

        List<String> backupCodes = TotpHelper.generateBackupCodes(6);
        assertEquals(6, backupCodes.size());
        List<String> hashes = new ArrayList<>();
        for (String backupCode : backupCodes) {
            assertTrue(backupCode.matches("[A-Z2-9]{4}-[A-Z2-9]{4}"));
            hashes.add(TotpHelper.hashBackupCode(backupCode));
        }
        String firstNormalized = backupCodes.get(0).replace("-", "").toLowerCase();
        assertEquals(0, TotpHelper.verifyAndConsumeBackupCode(firstNormalized, hashes));
        assertEquals(-1, TotpHelper.verifyAndConsumeBackupCode("WRONG-CODE", hashes));
        assertNotEquals(backupCodes.get(0), backupCodes.get(1));
    }

    @Test
    public void accountGate_resolveDestination_enforcesSuspensionEmailAndMfa() {
        // Suspended overrides everything
        assertEquals(GateDestination.SUSPENDED,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_STUDENT,
                        AppConstants.ACCOUNT_STATE_SUSPENDED,
                        true, true, false, false));

        assertEquals(GateDestination.SUSPENDED,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_EMPLOYER,
                        AppConstants.ACCOUNT_STATE_SUSPENDED,
                        true, true, true, true));

        // Unverified email blocks login unless browse fallback is allowed
        assertEquals(GateDestination.EMAIL_VERIFICATION,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_STUDENT,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        false, false, false, false));

        assertEquals(GateDestination.STUDENT_DASHBOARD,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_STUDENT,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        false, true, false, false));

        // Employer and Admin require 2FA enrollment when mfaEnabled == false
        assertEquals(GateDestination.MFA_ENROLLMENT_REQUIRED,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_EMPLOYER,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        true, false, false, false));

        assertEquals(GateDestination.MFA_ENROLLMENT_REQUIRED,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_ADMIN,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        true, false, false, false));

        // Student does NOT require 2FA when mfaEnabled == false
        assertEquals(GateDestination.STUDENT_DASHBOARD,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_STUDENT,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        true, false, false, false));

        // When mfaEnabled == true and session not yet verified -> MFA_CHALLENGE
        assertEquals(GateDestination.MFA_CHALLENGE,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_ADMIN,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        true, true, true, false));

        assertEquals(GateDestination.ADMIN_DASHBOARD,
                AccountGateHelper.resolveDestination(
                        AppConstants.ROLE_ADMIN,
                        AppConstants.ACCOUNT_STATE_ACTIVE,
                        true, true, true, true));
    }

    @Test
    public void birthDateValidation_rejectsNullAndFutureDates() {
        Date now = new Date();
        assertFalse(AccountGateHelper.isValidStudentBirthDate(null, now));

        Calendar futureCal = Calendar.getInstance();
        futureCal.setTime(now);
        futureCal.add(Calendar.DAY_OF_YEAR, 1);
        assertFalse(AccountGateHelper.isValidStudentBirthDate(futureCal.getTime(), now));

        Calendar validCal = Calendar.getInstance();
        validCal.setTime(now);
        validCal.add(Calendar.YEAR, -19);
        assertTrue(AccountGateHelper.isValidStudentBirthDate(validCal.getTime(), now));
    }
}
