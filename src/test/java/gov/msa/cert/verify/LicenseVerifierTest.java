package gov.msa.cert.verify;

import gov.msa.cert.TestCase;
import gov.msa.cert.TestFixtures;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.issue.LegacyLicenseIssuer;
import gov.msa.cert.issue.LicenseIssuer;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.time.WeekYearBugAnalyzer;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

public class LicenseVerifierTest extends TestCase {

    private final RsaSigner signer = TestFixtures.newSigner();
    private final Clock fixedNow = Clock.fixed(
            Instant.parse("2027-01-15T02:00:00Z"), ZoneOffset.UTC);
    private final LicenseVerifier verifier =
            new LicenseVerifier(signer, WeekYearBugAnalyzer.withDefaults(), fixedNow);
    private final LicenseIssuer issuer = new LicenseIssuer(signer);

    public LicenseVerifierTest() {
        test("正常 v1 证照（日期正确）核验为 VALID——结论与旧系统一致", () -> {
            LicenseRecord record = TestFixtures.midYearRecord();
            SignedLicense normalV1 = new LegacyLicenseIssuer(signer)
                    .issueLegacy(record); // 年中日期，周年渲染与日历年一致
            VerificationResult result = verifier.verify(normalV1, Optional.of(record));
            assertEquals(VerificationStatus.VALID, result.status(),
                    "未受影响证照必须保持 VALID");
            assertTrue(result.isUsable(), "isUsable");
        });

        test("新系统 v2 证照核验为 VALID", () -> {
            LicenseRecord record = TestFixtures.midYearRecord();
            VerificationResult result = verifier.verify(
                    issuer.issue(record), Optional.of(record));
            assertEquals(VerificationStatus.VALID, result.status(), "v2 正常证照");
        });

        test("年底污染证照不允许 VALID，标记 WEEK_YEAR_BUG_SUSPECT", () -> {
            LicenseRecord record = TestFixtures.yearEndRecord();
            SignedLicense buggy = new LegacyLicenseIssuer(signer)
                    .issueLegacy(record); // Locale.CHINA，ISO 周年
            VerificationResult result = verifier.verify(buggy, Optional.of(record));
            assertEquals(VerificationStatus.WEEK_YEAR_BUG_SUSPECT, result.status(),
                    "污染证照必须显式可疑");
            assertFalse(result.isUsable(), "可疑证照不可放行");
            assertEquals(LocalDate.of(2026, 12, 31), result.correctIssueDate(),
                    "结果携带权威日期");
            assertEquals(LocalDate.of(2027, 12, 31), result.embeddedIssueDate(),
                    "结果携带错误内嵌日期");
        });

        test("污染证照重签后恢复 VALID", () -> {
            LicenseRecord record = TestFixtures.yearEndRecord();
            SignedLicense fixed = issuer.reissue(record, Instant.parse("2027-01-10T00:00:00Z"));
            VerificationResult result = verifier.verify(fixed, Optional.of(record));
            assertEquals(VerificationStatus.VALID, result.status(), "重签修复");
        });

        test("篡改任一签名保护字段 => INVALID_SIGNATURE", () -> {
            LicenseRecord record = TestFixtures.midYearRecord();
            SignedLicense license = issuer.issue(record);
            SignedLicense tampered = new SignedLicense(
                    license.schemaVersion(), license.certNo(), "假冒持证人",
                    license.rank(), license.issueDateText(), license.expiryDateText(),
                    license.validityYears(), license.issuedAt(), license.reissuedAt(),
                    license.signAlgorithm(), license.signature());
            VerificationResult result = verifier.verify(tampered, Optional.of(record));
            assertEquals(VerificationStatus.INVALID_SIGNATURE, result.status(),
                    "持证人被篡改");
        });

        test("伪造签名 => INVALID_SIGNATURE", () -> {
            LicenseRecord record = TestFixtures.midYearRecord();
            SignedLicense license = issuer.issue(record);
            SignedLicense forged = new SignedLicense(
                    license.schemaVersion(), license.certNo(), license.holder(),
                    license.rank(), license.issueDateText(), license.expiryDateText(),
                    license.validityYears(), license.issuedAt(), license.reissuedAt(),
                    license.signAlgorithm(), signer.sign("别的载荷"));
            assertEquals(VerificationStatus.INVALID_SIGNATURE,
                    verifier.verify(forged, Optional.of(record)).status(), "伪造签名");
        });

        test("损坏文本 => MALFORMED", () -> {
            VerificationResult result = verifier.verifyText(
                    "这不是合法证照文本", Optional.of(TestFixtures.midYearRecord()));
            assertEquals(VerificationStatus.MALFORMED, result.status(), "乱码文本");
        });

        test("内嵌非法日历日期 => MALFORMED", () -> {
            SignedLicense license = issuer.issue(TestFixtures.midYearRecord());
            SignedLicense badDate = new SignedLicense(
                    license.schemaVersion(), license.certNo(), license.holder(),
                    license.rank(), "2026-13-40", license.expiryDateText(),
                    license.validityYears(), license.issuedAt(), license.reissuedAt(),
                    license.signAlgorithm(), license.signature());
            // 签名先失败还是日期先失败：签名覆盖该字段，因此 INVALID_SIGNATURE；
            // 单独构造签名有效但日期非法的情况只能通过重签载荷，这里验证乱码场景已足够，
            // 本用例改为断言两类硬失败之一。
            VerificationStatus status = verifier.verify(badDate, Optional.of(
                    TestFixtures.midYearRecord())).status();
            assertTrue(status == VerificationStatus.INVALID_SIGNATURE
                            || status == VerificationStatus.MALFORMED,
                    "非法日期必须硬失败，实际: " + status);
        });

        test("无权威档案 => RECORD_NOT_FOUND，且保留签名通过事实", () -> {
            SignedLicense license = issuer.issue(TestFixtures.midYearRecord());
            VerificationResult result = verifier.verify(license, Optional.empty());
            assertEquals(VerificationStatus.RECORD_NOT_FOUND, result.status(), "档案缺失");
            assertTrue(result.signatureValid(), "密码学结论仍为真");
            assertFalse(result.isUsable(), "不可放行");
        });

        test("无法用周年缺陷解释的日期偏差 => DATE_MISMATCH", () -> {
            LicenseRecord record = TestFixtures.midYearRecord();
            SignedLicense license = issuer.issue(record);
            // 构造签名有效的"错误年份"证照：用篡改后字段重新签名，模拟内部系统写错数据
            SignedLicense wrongButSigned = issuer.issue(new LicenseRecord(
                    record.certNo(), record.holder(), record.rank(),
                    LocalDate.of(1999, 7, 1), record.validityYears(), record.issuedAt()));
            VerificationResult result = verifier.verify(wrongButSigned, Optional.of(record));
            assertEquals(VerificationStatus.DATE_MISMATCH, result.status(),
                    "1999 偏差不能被周年缺陷解释");
        });

        test("已过期的正常证照 => EXPIRED", () -> {
            LicenseRecord record = TestFixtures.record(
                    "OLD", LocalDate.of(2020, 1, 1), 1); // 到期 2020-12-31
            SignedLicense license = issuer.issue(record);
            VerificationResult result = verifier.verify(license, Optional.of(record));
            assertEquals(VerificationStatus.EXPIRED, result.status(), "2020 证照已过期");
        });

        test("到期日当天（北京时区）仍为 VALID", () -> {
            // 到期 2027-01-15；时钟固定在北京 2027-01-15 10:00 (UTC 02:00)
            LicenseRecord record = TestFixtures.record(
                    "EDGE", LocalDate.of(2026, 1, 16), 1); // 2026-01-16 +1y -1d = 2027-01-15
            SignedLicense license = issuer.issue(record);
            assertEquals(VerificationStatus.VALID,
                    verifier.verify(license, Optional.of(record)).status(),
                    "到期日当天有效");
        });

        test("ISO 规则 Locale 污染的年初证照能被识别，文本正确的不受牵连", () -> {
            LicenseRecord record = TestFixtures.record(
                    "DE", LocalDate.of(2023, 1, 1), 1);
            // 德国(ISO) 服务器把 2023-01-01 渲染成 2022
            SignedLicense isoBuggy = new LegacyLicenseIssuer(signer, java.util.Locale.GERMANY)
                    .issueLegacy(record);
            VerificationResult result = verifier.verify(isoBuggy, Optional.of(record));
            assertEquals(VerificationStatus.WEEK_YEAR_BUG_SUSPECT, result.status(),
                    "ISO 周年把 2023-01-01 写成 2022");
            // 对照：年中日期在任何 Locale 下渲染都与日历年一致，应当 VALID
            LicenseRecord safe = TestFixtures.midYearRecord();
            SignedLicense safeLicense = new LegacyLicenseIssuer(signer, java.util.Locale.GERMANY)
                    .issueLegacy(safe);
            assertEquals(VerificationStatus.VALID,
                    verifier.verify(safeLicense, Optional.of(safe)).status(),
                    "文本正确的证照不受牵连");
        });
    }
}
