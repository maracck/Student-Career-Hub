package com.example.studentcareerhub.data.model;

import com.example.studentcareerhub.data.AppConstants;
import com.google.firebase.firestore.DocumentId;

import java.util.Date;
import java.util.List;

public class Employer {
    @DocumentId
    public String uid;
    public String businessName;
    public String companyName;
    public String logoUrl;
    public String photoBase64;
    public String contactPersonName;
    public String contactPersonRole;
    public String address;
    public String addressStreet;
    public String addressBarangay;
    public String addressCity;
    public String addressProvince;
    public String fullAddress;
    public String description;
    public double latitude;
    public double longitude;
    public boolean isVerified;
    public boolean pendingVerification;
    public String verificationStatus;
    public String verificationNote;
    public String rejectionReason;
    public String reviewedBy;
    public Date verificationSubmittedAt;
    public Date verifiedAt;
    public Date reviewedAt;
    public String contactNumber;
    public String evidenceUrl;
    public List<String> verificationDocRefs;

    public Employer() {}

    /**
     * Returns {@code companyName} if set, otherwise falls back to {@code businessName}.
     */
    public String getEffectiveCompanyName() {
        if (companyName != null && !companyName.trim().isEmpty()) {
            return companyName.trim();
        }
        return businessName != null ? businessName.trim() : "";
    }

    /**
     * Resolves the normalized verification status while staying compatible with legacy documents
     * that only have {@code isVerified} / {@code pendingVerification}.
     */
    public String getEffectiveVerificationStatus() {
        if (verificationStatus != null && !verificationStatus.trim().isEmpty()) {
            return verificationStatus.trim();
        }
        if (isVerified) {
            return AppConstants.VERIFICATION_VERIFIED;
        }
        if (pendingVerification) {
            return AppConstants.VERIFICATION_PENDING;
        }
        return AppConstants.VERIFICATION_UNVERIFIED;
    }

    /**
     * Returns the best available address string, preferring structured fields over legacy {@code address}.
     */
    public String getDisplayAddress() {
        if (fullAddress != null && !fullAddress.trim().isEmpty()) {
            return fullAddress.trim();
        }
        StringBuilder sb = new StringBuilder();
        appendPart(sb, addressStreet);
        appendPart(sb, addressBarangay);
        appendPart(sb, addressCity);
        appendPart(sb, addressProvince);
        if (sb.length() > 0) {
            return sb.toString();
        }
        return address != null ? address.trim() : "";
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part != null && !part.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(part.trim());
        }
    }
}
