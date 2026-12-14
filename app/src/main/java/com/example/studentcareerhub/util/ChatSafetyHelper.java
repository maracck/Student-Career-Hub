package com.example.studentcareerhub.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Safety checks and constants for in-app messaging to protect students from fee or deposit scams.
 */
public final class ChatSafetyHelper {

    public static final String AUDIT_MESSAGE_WARNING_FLAGGED = "MESSAGE_WARNING_FLAGGED";

    public static final String FEE_SAFETY_BANNER_TEXT =
            "Safety Reminder: Never pay any application fee, registration fee, deposit, or advance payment. Report anyone who asks.";

    public static final List<String> FEE_WARNING_KEYWORDS = Collections.unmodifiableList(Arrays.asList(
            "deposit",
            "registration fee",
            "advance payment",
            "send money",
            "application fee",
            "processing fee",
            "training fee",
            "downpayment",
            "down payment",
            "placement fee",
            "cash bond",
            "pay first",
            "transfer money",
            "wire transfer",
            "bank transfer",
            "gcash",
            "paymaya"
    ));

    private ChatSafetyHelper() {}

    /**
     * Returns true if {@code messageText} contains any fee, deposit, or money-transfer keyword.
     */
    public static boolean containsFeeWarningKeyword(@Nullable String messageText) {
        return !findMatchedKeywords(messageText).isEmpty();
    }

    /**
     * Returns all distinct fee-related keywords matched case-insensitively inside {@code messageText}.
     */
    @NonNull
    public static List<String> findMatchedKeywords(@Nullable String messageText) {
        if (messageText == null || messageText.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String normalizedText = messageText.toLowerCase(Locale.US);
        List<String> matchedKeywords = new ArrayList<>();
        for (String keyword : FEE_WARNING_KEYWORDS) {
            if (normalizedText.contains(keyword)) {
                matchedKeywords.add(keyword);
            }
        }
        return matchedKeywords;
    }

    /**
     * Builds the warning copy shown to students when a message triggers the fee-keyword check.
     */
    @NonNull
    public static String buildStudentWarningMessage(@NonNull List<String> matchedKeywords) {
        String keywordSummary = matchedKeywords.isEmpty()
                ? "payment or fee terms"
                : String.join(", ", matchedKeywords);
        return "A message in this conversation mentioned \"" + keywordSummary
                + "\".\n\nLegitimate employers on Student Career Hub will NEVER ask you to pay a registration fee, deposit, or advance payment. "
                + "Do not send money. Tap \"Report Conversation\" if someone asked you for payment.";
    }
}
