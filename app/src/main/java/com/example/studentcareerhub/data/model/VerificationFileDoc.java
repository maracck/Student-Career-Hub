package com.example.studentcareerhub.data.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;

/**
 * Firestore document representing an uploaded file (or a Base64 image chunk) stored in
 * {@code /verificationDocs/{ownerUid}/files/{fileId}} or {@code /sharedUploads/{fileId}}.
 * Each document stays strictly below Firestore's 1 MiB (1,048,576 bytes) limit.
 */
public class VerificationFileDoc {

    public static final String STORAGE_FIRESTORE_BASE64 = "FIRESTORE_BASE64";
    public static final String STORAGE_EXTERNAL_URL = "EXTERNAL_URL";

    @DocumentId
    public String docId;
    public String fileId;
    public String parentFileId;
    public boolean isChunk;
    public int chunkIndex;
    public int chunkCount;
    public String ownerUid;
    public String visibility;
    public String fileName;
    public String mimeType;
    public String storageType;
    public String base64Data;
    public String externalUrl;
    public long byteSize;
    @ServerTimestamp
    public Date uploadedAt;

    public VerificationFileDoc() {}
}
