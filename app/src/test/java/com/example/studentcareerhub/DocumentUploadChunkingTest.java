package com.example.studentcareerhub;

import com.example.studentcareerhub.data.model.VerificationFileDoc;
import com.example.studentcareerhub.util.DocumentUploadHelper;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class DocumentUploadChunkingTest {

    @Test
    public void splitAndReassemble_largePayloadStaysUnder1MiBPerDoc() {
        StringBuilder largePayload = new StringBuilder();
        int totalChars = 1_650_000; // > 2 chunks at MAX_BASE64_CHUNK_CHARS = 700_000
        for (int i = 0; i < totalChars; i++) {
            largePayload.append((char) ('A' + (i % 26)));
        }
        String original = largePayload.toString();

        List<String> chunks = DocumentUploadHelper.splitBase64IntoChunks(
                original, DocumentUploadHelper.MAX_BASE64_CHUNK_CHARS);
        assertEquals(3, chunks.size());

        for (int i = 0; i < chunks.size(); i++) {
            VerificationFileDoc doc = new VerificationFileDoc();
            doc.fileId = "file_" + i;
            doc.parentFileId = "file_0";
            doc.isChunk = i > 0;
            doc.chunkIndex = i;
            doc.chunkCount = chunks.size();
            doc.ownerUid = "owner_123";
            doc.visibility = DocumentUploadHelper.Visibility.PRIVATE_VERIFICATION.name();
            doc.fileName = "school_id.jpg";
            doc.mimeType = "image/jpeg";
            doc.storageType = VerificationFileDoc.STORAGE_FIRESTORE_BASE64;
            doc.base64Data = chunks.get(i);

            int estimatedBytes = DocumentUploadHelper.estimateFirestoreDocBytes(doc);
            assertTrue("Document exceeded 1 MiB limit: " + estimatedBytes,
                    estimatedBytes < DocumentUploadHelper.MAX_FIRESTORE_DOC_BYTES);
        }

        String reassembled = DocumentUploadHelper.reassembleBase64Chunks(chunks);
        assertEquals(original, reassembled);
    }
}
