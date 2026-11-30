package gov.msa.cert.issue;

import gov.msa.cert.canonical.CanonicalText;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.time.LegacyWeekYearRenderer;
import gov.msa.cert.time.LicenseDates;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 旧系统签发逻辑的忠实复现，仅用于：
 * <ol>
 *   <li>在测试与演示中构造带周年缺陷的存量证照；</li>
 *   <li>让重签演练在没有真实历史数据时也能端到端跑通。</li>
 * </ol>
 *
 * <p>缺陷点：日期模板使用 {@code YYYY-MM-dd}（周年），且未固定 Locale，
 * 实际行为跟随 JVM 默认地区设置。生产代码禁止调用本类。
 */
public final class LegacyLicenseIssuer {

    private final RsaSigner signer;
    private final LegacyWeekYearRenderer renderer;

    public LegacyLicenseIssuer(RsaSigner signer) {
        this(signer, Locale.getDefault());
    }

    public LegacyLicenseIssuer(RsaSigner signer, Locale effectiveLocale) {
        if (signer == null) {
            throw new IllegalArgumentException("signer 不能为 null");
        }
        this.signer = signer;
        this.renderer = LegacyWeekYearRenderer.of(effectiveLocale);
    }

    public Locale effectiveLocale() {
        return renderer.locale();
    }

    /** 按旧规则签发 v1 证照：日期走周年模板，其余字段正常。 */
    public SignedLicense issueLegacy(LicenseRecord record) {
        LocalDate expiry = LicenseDates.expiryDate(record.issueDate(), record.validityYears());
        // 缺陷行：两个日期都经过周年渲染器
        String issueDateText = renderer.render(record.issueDate());
        String expiryDateText = renderer.render(expiry);

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(CanonicalText.KEY_SCHEMA_VERSION, "1");
        fields.put(CanonicalText.KEY_CERT_NO, record.certNo());
        fields.put(CanonicalText.KEY_HOLDER, record.holder());
        fields.put(CanonicalText.KEY_RANK, record.rank());
        fields.put(CanonicalText.KEY_ISSUE_DATE, issueDateText);
        fields.put(CanonicalText.KEY_EXPIRY_DATE, expiryDateText);
        fields.put(CanonicalText.KEY_VALIDITY_YEARS, Integer.toString(record.validityYears()));
        fields.put(CanonicalText.KEY_ISSUED_AT, LicenseDates.renderInstant(record.issuedAt()));
        fields.put(CanonicalText.KEY_ALGORITHM, signer.algorithm());

        String signature = signer.sign(CanonicalText.render(fields));
        return new SignedLicense(
                1,
                record.certNo(),
                record.holder(),
                record.rank(),
                issueDateText,
                expiryDateText,
                record.validityYears(),
                record.issuedAt(),
                null,
                signer.algorithm(),
                signature);
    }
}
