package gov.msa.cert.store;

import gov.msa.cert.canonical.CanonicalText;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.time.LicenseDates;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link SignedLicense} 与签名载荷/持久化文本之间的双向转换。
 *
 * <p>核心约束：重建签名载荷时只使用证照自身字段，且字段顺序、转义规则与
 * {@link CanonicalText} 完全一致，确保核验端逐字节复现签发端的签名输入。
 */
public final class LicenseCodec {

    public static final int SCHEMA_V1 = 1;
    public static final int SCHEMA_V2 = 2;

    private LicenseCodec() {
    }

    /** 由证照字段重建规范化签名载荷（验签时用）。 */
    public static String toCanonicalText(SignedLicense license) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(CanonicalText.KEY_SCHEMA_VERSION, Integer.toString(license.schemaVersion()));
        fields.put(CanonicalText.KEY_CERT_NO, license.certNo());
        fields.put(CanonicalText.KEY_HOLDER, license.holder());
        fields.put(CanonicalText.KEY_RANK, license.rank());
        fields.put(CanonicalText.KEY_ISSUE_DATE, license.issueDateText());
        fields.put(CanonicalText.KEY_EXPIRY_DATE, license.expiryDateText());
        fields.put(CanonicalText.KEY_VALIDITY_YEARS, Integer.toString(license.validityYears()));
        fields.put(CanonicalText.KEY_ISSUED_AT, LicenseDates.renderInstant(license.issuedAt()));
        if (license.reissuedAt() != null) {
            fields.put(CanonicalText.KEY_REISSUED_AT, LicenseDates.renderInstant(license.reissuedAt()));
        }
        fields.put(CanonicalText.KEY_ALGORITHM, license.signAlgorithm());
        return CanonicalText.render(fields);
    }

    /** 序列化为逐行 key=value 的证照文件文本（末行是签名）。 */
    public static String serialize(SignedLicense license) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(CanonicalText.KEY_SCHEMA_VERSION, Integer.toString(license.schemaVersion()));
        fields.put(CanonicalText.KEY_CERT_NO, license.certNo());
        fields.put(CanonicalText.KEY_HOLDER, license.holder());
        fields.put(CanonicalText.KEY_RANK, license.rank());
        fields.put(CanonicalText.KEY_ISSUE_DATE, license.issueDateText());
        fields.put(CanonicalText.KEY_EXPIRY_DATE, license.expiryDateText());
        fields.put(CanonicalText.KEY_VALIDITY_YEARS, Integer.toString(license.validityYears()));
        fields.put(CanonicalText.KEY_ISSUED_AT, LicenseDates.renderInstant(license.issuedAt()));
        if (license.reissuedAt() != null) {
            fields.put(CanonicalText.KEY_REISSUED_AT, LicenseDates.renderInstant(license.reissuedAt()));
        }
        fields.put(CanonicalText.KEY_ALGORITHM, license.signAlgorithm());
        fields.put("signature", license.signature());
        return CanonicalText.render(fields) + "\n";
    }

    /** 解析证照文件文本。 */
    public static SignedLicense deserialize(String text) {
        Map<String, String> fields = CanonicalText.parse(text);
        try {
            int schemaVersion = Integer.parseInt(
                    require(fields, CanonicalText.KEY_SCHEMA_VERSION));
            Instant reissuedAt = fields.containsKey(CanonicalText.KEY_REISSUED_AT)
                    ? LicenseDates.parseInstant(fields.get(CanonicalText.KEY_REISSUED_AT))
                    : null;
            return new SignedLicense(
                    schemaVersion,
                    require(fields, CanonicalText.KEY_CERT_NO),
                    require(fields, CanonicalText.KEY_HOLDER),
                    require(fields, CanonicalText.KEY_RANK),
                    require(fields, CanonicalText.KEY_ISSUE_DATE),
                    require(fields, CanonicalText.KEY_EXPIRY_DATE),
                    Integer.parseInt(require(fields, CanonicalText.KEY_VALIDITY_YEARS)),
                    LicenseDates.parseInstant(require(fields, CanonicalText.KEY_ISSUED_AT)),
                    reissuedAt,
                    require(fields, CanonicalText.KEY_ALGORITHM),
                    require(fields, "signature"));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("证照文件解析失败: " + e.getMessage(), e);
        }
    }

    private static String require(Map<String, String> fields, String key) {
        String value = fields.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("缺少必填字段: " + key);
        }
        return value;
    }
}
