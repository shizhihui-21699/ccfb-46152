package gov.msa.cert.issue;

import gov.msa.cert.canonical.CanonicalText;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.store.LicenseCodec;
import gov.msa.cert.time.LicenseDates;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 修复后的签发/重签服务。
 *
 * <p>所有日期经 {@link LicenseDates} 以日历年（yyyy）、固定 Locale 渲染；
 * 规范化载荷与 {@link LicenseCodec#toCanonicalText(SignedLicense)} 完全一致。
 */
public final class LicenseIssuer {

    private final RsaSigner signer;

    public LicenseIssuer(RsaSigner signer) {
        if (signer == null) {
            throw new IllegalArgumentException("signer 不能为 null");
        }
        this.signer = signer;
    }

    /** 首次签发（schema v2 即修复版结构；新系统不再产生 v1 证照）。 */
    public SignedLicense issue(LicenseRecord record) {
        LocalDate expiry = LicenseDates.expiryDate(record.issueDate(), record.validityYears());
        return buildSigned(
                LicenseCodec.SCHEMA_V2,
                record,
                LicenseDates.render(record.issueDate()),
                LicenseDates.render(expiry),
                record.issuedAt(),
                null);
    }

    /**
     * 重签存量证照：保留原始 issuedAt，记录 reissuedAt，
     * 内嵌日期一律改为权威日期的正确渲染，schema 升级为 v2。
     */
    public SignedLicense reissue(LicenseRecord authoritative, Instant reissuedAt) {
        if (reissuedAt == null) {
            throw new IllegalArgumentException("reissuedAt 不能为 null");
        }
        LocalDate expiry = LicenseDates.expiryDate(
                authoritative.issueDate(), authoritative.validityYears());
        return buildSigned(
                LicenseCodec.SCHEMA_V2,
                authoritative,
                LicenseDates.render(authoritative.issueDate()),
                LicenseDates.render(expiry),
                authoritative.issuedAt(),
                reissuedAt);
    }

    private SignedLicense buildSigned(
            int schemaVersion,
            LicenseRecord record,
            String issueDateText,
            String expiryDateText,
            Instant issuedAt,
            Instant reissuedAt) {

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(CanonicalText.KEY_SCHEMA_VERSION, Integer.toString(schemaVersion));
        fields.put(CanonicalText.KEY_CERT_NO, record.certNo());
        fields.put(CanonicalText.KEY_HOLDER, record.holder());
        fields.put(CanonicalText.KEY_RANK, record.rank());
        fields.put(CanonicalText.KEY_ISSUE_DATE, issueDateText);
        fields.put(CanonicalText.KEY_EXPIRY_DATE, expiryDateText);
        fields.put(CanonicalText.KEY_VALIDITY_YEARS, Integer.toString(record.validityYears()));
        fields.put(CanonicalText.KEY_ISSUED_AT, LicenseDates.renderInstant(issuedAt));
        if (reissuedAt != null) {
            fields.put(CanonicalText.KEY_REISSUED_AT, LicenseDates.renderInstant(reissuedAt));
        }
        fields.put(CanonicalText.KEY_ALGORITHM, signer.algorithm());

        String canonical = CanonicalText.render(fields);
        String signature = signer.sign(canonical);

        return new SignedLicense(
                schemaVersion,
                record.certNo(),
                record.holder(),
                record.rank(),
                issueDateText,
                expiryDateText,
                record.validityYears(),
                issuedAt,
                reissuedAt,
                signer.algorithm(),
                signature);
    }
}
