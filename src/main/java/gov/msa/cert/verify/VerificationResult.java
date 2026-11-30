package gov.msa.cert.verify;

import java.time.LocalDate;
import java.util.Locale;

/**
 * 核验结果（不可变值对象）。除结论外，保留审计所需的全部上下文：
 * 签名是否通过、命中的旧 Locale、正确/内嵌日期、权威到期日。
 */
public record VerificationResult(
        VerificationStatus status,
        boolean signatureValid,
        String message,
        Locale issueDateBugLocale,
        Locale expiryDateBugLocale,
        LocalDate correctIssueDate,
        LocalDate correctExpiryDate,
        LocalDate embeddedIssueDate,
        LocalDate embeddedExpiryDate) {

    public boolean isUsable() {
        return status == VerificationStatus.VALID;
    }

    public static VerificationResult valid(LocalDate correctExpiry) {
        return new VerificationResult(VerificationStatus.VALID, true,
                VerificationStatus.VALID.description(), null, null,
                null, correctExpiry, null, null);
    }

    public static VerificationResult expired(LocalDate correctExpiry) {
        return new VerificationResult(VerificationStatus.EXPIRED, true,
                VerificationStatus.EXPIRED.description(), null, null,
                null, correctExpiry, null, null);
    }

    public static VerificationResult invalidSignature() {
        return new VerificationResult(VerificationStatus.INVALID_SIGNATURE, false,
                VerificationStatus.INVALID_SIGNATURE.description(), null, null,
                null, null, null, null);
    }

    public static VerificationResult malformed(String message) {
        return new VerificationResult(VerificationStatus.MALFORMED, false,
                message, null, null, null, null, null, null);
    }

    public static VerificationResult recordNotFound(boolean signatureValid) {
        return new VerificationResult(VerificationStatus.RECORD_NOT_FOUND, signatureValid,
                VerificationStatus.RECORD_NOT_FOUND.description(), null, null,
                null, null, null, null);
    }

    public static VerificationResult dateMismatch(String message) {
        return new VerificationResult(VerificationStatus.DATE_MISMATCH, true,
                message, null, null, null, null, null, null);
    }

    public static VerificationResult weekYearBugSuspect(
            Locale issueHit, Locale expiryHit,
            LocalDate correctIssue, LocalDate correctExpiry,
            LocalDate embeddedIssue, LocalDate embeddedExpiry) {
        String message = String.format(
                "周年缺陷可疑：签发日命中 Locale=%s，到期日命中 Locale=%s；"
                        + "权威日期应为 %s / %s，证照内嵌 %s / %s",
                displayLocale(issueHit), displayLocale(expiryHit),
                correctIssue, correctExpiry,
                embeddedIssue, embeddedExpiry);
        return new VerificationResult(VerificationStatus.WEEK_YEAR_BUG_SUSPECT, true,
                message, issueHit, expiryHit,
                correctIssue, correctExpiry, embeddedIssue, embeddedExpiry);
    }

    /** Locale.ROOT 的 toString 是空串，审计输出时显式标注。 */
    private static String displayLocale(Locale locale) {
        if (locale == null) {
            return "未命中";
        }
        return locale.equals(Locale.ROOT) ? "ROOT(ISO)" : locale.toString();
    }
}
