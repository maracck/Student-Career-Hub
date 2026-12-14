package com.example.studentcareerhub;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.studentcareerhub.data.AppConstants;
import com.example.studentcareerhub.ui.auth.MyDataActivity;
import com.example.studentcareerhub.ui.employer.EditJobActivity;
import com.example.studentcareerhub.util.DocumentUploadHelper;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unit tests for Stabilization Pass 2: Firestore rules alignment, write payloads, and indexes.
 */
public class StabilizationPass2Test {

    @Test
    public void buildLiveEditUpdates_containsOnlyPendingEditAndTimestamp() {
        Map<String, Object> pendingEditMap = new HashMap<>();
        pendingEditMap.put("title", "Afternoon Barista");
        Date submittedAt = new Date(1700000000000L);

        Map<String, Object> liveEditUpdates = EditJobActivity.buildLiveEditUpdates(pendingEditMap, submittedAt);

        Set<String> expectedKeys = new HashSet<>(Arrays.asList("pendingEdit", "pendingEditSubmittedAt"));
        assertEquals(expectedKeys, liveEditUpdates.keySet());
        assertEquals(pendingEditMap, liveEditUpdates.get("pendingEdit"));
        assertEquals(submittedAt, liveEditUpdates.get("pendingEditSubmittedAt"));
        assertFalse(liveEditUpdates.containsKey("editRejectedReason"));
        assertFalse(liveEditUpdates.containsKey("title"));
    }

    @Test
    public void buildStudentProfileUpdates_omitsProtectedFieldsAndLockedBirthDate() {
        Date birthDate = new Date(1000000000000L);
        List<String> protectedKeys = Arrays.asList(
                "isVerified",
                "verificationStatus",
                "verificationRejectedReason",
                "role",
                "accountState",
                "suspendedReason",
                "suspendedReportId");

        Map<String, Object> lockedUpdates = MyDataActivity.buildStudentProfileUpdates(
                "09171234567", "CNSC", "BSCS", "3rd Year", birthDate, true, true);
        assertFalse(lockedUpdates.containsKey("birthDate"));
        for (String protectedKey : protectedKeys) {
            assertFalse("Protected key should be absent: " + protectedKey,
                    lockedUpdates.containsKey(protectedKey));
        }

        Map<String, Object> unlockedUnmodifiedUpdates = MyDataActivity.buildStudentProfileUpdates(
                "09171234567", "CNSC", "BSCS", "3rd Year", birthDate, false, false);
        assertFalse(unlockedUnmodifiedUpdates.containsKey("birthDate"));

        Map<String, Object> unlockedModifiedUpdates = MyDataActivity.buildStudentProfileUpdates(
                "09171234567", "CNSC", "BSCS", "3rd Year", birthDate, false, true);
        assertTrue(unlockedModifiedUpdates.containsKey("birthDate"));
        assertEquals(birthDate, unlockedModifiedUpdates.get("birthDate"));
    }

    @Test
    public void privateVerificationAndMfaPaths_matchFirestoreRules() {
        String fileReference = DocumentUploadHelper.buildFileReference(
                "uid_123",
                "file_abc",
                DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION);
        assertEquals("firestore://verificationDocs/uid_123/files/file_abc", fileReference);
        assertEquals("private", AppConstants.SUBCOL_USER_PRIVATE);
        assertEquals("mfa", AppConstants.DOC_USER_MFA);
    }

    @Test
    public void firestoreRulesAndIndexes_matchAppContracts() throws IOException {
        String rulesContent = readProjectFile("firestore.rules");
        assertTrue(rulesContent.contains("existsAfter(/databases/$(database)/documents/applications/$(appId))"));
        assertTrue(rulesContent.contains("getAfter(/databases/$(database)/documents/applications/$(appId))"));
        assertTrue(rulesContent.contains("existsAfter(/databases/$(database)/documents/problems/$(problemId))"));
        assertTrue(rulesContent.contains("getAfter(/databases/$(database)/documents/problems/$(problemId))"));
        assertTrue(rulesContent.contains("match /verificationDocs/{ownerUid}/files/{fileId}"));
        assertTrue(rulesContent.contains("match /private/{docId}"));
        assertTrue(rulesContent.contains("allow update, delete: if false;"));

        String indexesContent = readProjectFile("firestore.indexes.json");
        assertTrue(indexesContent.contains("\"collectionGroup\": \"statusHistory\""));
        assertTrue(indexesContent.contains("\"fieldPath\": \"timestamp\""));
        assertTrue(indexesContent.contains("\"queryScope\": \"COLLECTION_GROUP\""));
        assertTrue(indexesContent.contains("\"order\": \"DESCENDING\""));
    }

    private static String readProjectFile(String relativePath) throws IOException {
        File directFile = new File(relativePath);
        File targetFile = directFile.exists() ? directFile : new File("..", relativePath);
        assertTrue("Missing project file: " + relativePath, targetFile.exists());
        byte[] bytes = Files.readAllBytes(targetFile.toPath());
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
