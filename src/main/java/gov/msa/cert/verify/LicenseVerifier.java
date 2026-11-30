package gov.msa.cert.verify;

import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.store.LicenseCodec;
import gov.msa.cert.time.LicenseDates;
import gov.msa.cert.time.WeekYearBugAnalyzer;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;

/**
 * 证照核验器（修复版）。
 *
 * <p>核验流水线（顺序即优先级，前一步失败不再给出误导性结论）：
 * <ol>
 *   <li>文本结构可解析，否则 {@link VerificationStatus#MALFORMED}；</li>
 *   <li>按证照自身字段逐字节重建规范化载荷并验签，失败则
 *       {@link VerificationStatus#INVALID_SIGNATURE}；</li>
 *   <li>查权威档案：缺失则 {@link VerificationStatus#RECORD_NOT_FOUND}
 *       （签名结论单独保留在结果里）；</li>
 *   <li>比对内嵌日期与权威日期：不一致时用周年分析器反查，
 *       能被任一候选 Locale 的旧规则解释则
 *       {@link VerificationStatus#WEEK_YEAR_BUG_SUSPECT}，否则
 *       {@link VerificationStatus#DATE_MISMATCH}；</li>
 *   <li>按固定业务时区判断到期：过期 {@link VerificationStatus#EXPIRED}，
 *       否则 {@link VerificationStatus#VALID}。</li>
 * </ol>
 *
 * <p>正常证照（日期文本与权威档案一致、签名有效）在本核验器下的结论
 * 与旧系统完全一致——修复只改变"日期怎么渲染"，不改变正确证照的判定路径。
 */
public final class LicenseVerifier {

    private final RsaSigner signer;
    private final WeekYearBugAnalyzer bugAnalyzer;
    private final Clock clock;

    public LicenseVerifier(RsaSigner signer, WeekYearBugAnalyzer bugAnalyzer, Clock clock) {
        if (signer == null || bugAnalyzer == null || clock == null) {
            throw new IllegalArgumentException("signer/bugAnalyzer/clock 均不能为 null");
        }
        this.signer = signer;
        this.bugAnalyzer = bugAnalyzer;
        this.clock = clock;
    }

    /** 直接核验证照文本串（核验端从电子证照文件读到的内容）。 */
    public VerificationResult verifyText(String licenseText, Optional<LicenseRecord> record) {
        SignedLicense license;
        try {
            license = LicenseCodec.deserialize(licenseText);
        } catch (RuntimeException e) {
            return VerificationResult.malformed("证照反序列化失败: " + e.getMessage());
        }
        return verify(license, record);
    }

    public VerificationResult verify(SignedLicense license, Optional<LicenseRecord> record) {
        if (license == null) {
            return VerificationResult.malformed("证照为 null");
        }

        // 1) 验签：用证照自身字段重建载荷，保证与签发端逐字节一致
        boolean signatureValid;
        try {
            String canonical = LicenseCodec.toCanonicalText(license);
            signatureValid = signer.verify(canonical, license.signature());
        } catch (RuntimeException e) {
            return VerificationResult.malformed("规范化载荷重建失败: " + e.getMessage());
        }
        if (!signatureValid) {
            return VerificationResult.invalidSignature();
        }

        // 2) 内嵌日期本身必须是合法日历日期（旧缺陷只错年份，月日仍合法）
        LocalDate embeddedIssue;
        LocalDate embeddedExpiry;
        try {
            embeddedIssue = LicenseDates.parseDate(license.issueDateText());
            embeddedExpiry = LicenseDates.parseDate(license.expiryDateText());
        } catch (DateTimeParseException e) {
            return VerificationResult.malformed("内嵌日期无法解析: " + e.getParsedString());
        }

        // 3) 无权威档案：密码学上可信，但业务核验无法继续
        if (record == null || record.isEmpty()) {
            return VerificationResult.recordNotFound(signatureValid);
        }
        LicenseRecord authoritative = record.get();

        // 档案主键字段被改动本身也是篡改（签名通常已先拦住，这里双保险）
        if (!authoritative.certNo().equals(license.certNo())
                || !authoritative.holder().equals(license.holder())
                || !authoritative.rank().equals(license.rank())
                || authoritative.validityYears() != license.validityYears()) {
            return VerificationResult.dateMismatch("证照身份/年限字段与权威档案不一致");
        }

        LocalDate correctIssue = authoritative.issueDate();
        LocalDate correctExpiry = LicenseDates.expiryDate(
                authoritative.issueDate(), authoritative.validityYears());

        // 4) 日期比对 + 周年缺陷反查
        if (!embeddedIssue.equals(correctIssue) || !embeddedExpiry.equals(correctExpiry)) {
            Locale issueHit = bugAnalyzer.matchBuggyText(correctIssue, license.issueDateText());
            Locale expiryHit = bugAnalyzer.matchBuggyText(correctExpiry, license.expiryDateText());
            if (issueHit != null || expiryHit != null) {
                return VerificationResult.weekYearBugSuspect(issueHit, expiryHit,
                        correctIssue, correctExpiry, embeddedIssue, embeddedExpiry);
            }
            return VerificationResult.dateMismatch(
                    "内嵌日期与权威档案不符且无法用周年缺陷解释");
        }

        // 5) 到期判断，固定 Asia/Shanghai，到期日当天仍有效
        if (LicenseDates.isExpired(correctExpiry, clock)) {
            return VerificationResult.expired(correctExpiry);
        }
        return VerificationResult.valid(correctExpiry);
    }
}
