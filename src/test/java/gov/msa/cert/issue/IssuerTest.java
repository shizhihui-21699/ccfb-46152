package gov.msa.cert.issue;

import gov.msa.cert.TestCase;
import gov.msa.cert.TestFixtures;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.store.LicenseCodec;
import gov.msa.cert.time.LicenseDates;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

public class IssuerTest extends TestCase {

    private final RsaSigner signer = TestFixtures.newSigner();
    private final LicenseIssuer issuer = new LicenseIssuer(signer);

    public IssuerTest() {
        test("新签发证照日期使用日历年，年底窗口不再漂移", () -> {
            SignedLicense license = issuer.issue(TestFixtures.yearEndRecord());
            assertEquals("2026-12-31", license.issueDateText(), "签发日");
            assertEquals(LicenseDates.render(
                            LicenseDates.expiryDate(LocalDate.of(2026, 12, 31), 5)),
                    license.expiryDateText(), "到期日按规则重算");
            assertEquals(2, license.schemaVersion(), "新证照直接是 v2");
        });

        test("新签发载荷可被同一公钥验签", () -> {
            SignedLicense license = issuer.issue(TestFixtures.midYearRecord());
            String canonical = LicenseCodec.toCanonicalText(license);
            assertTrue(signer.verify(canonical, license.signature()), "自签自验");
        });

        test("序列化/反序列化往返后签名仍有效", () -> {
            SignedLicense license = issuer.issue(TestFixtures.midYearRecord());
            String text = LicenseCodec.serialize(license);
            SignedLicense parsed = LicenseCodec.deserialize(text);
            assertEquals(license, parsed, "反序列化必须逐字段还原");
            assertTrue(signer.verify(LicenseCodec.toCanonicalText(parsed), parsed.signature()),
                    "往返后验签");
        });

        test("重签保留原 issuedAt、写入 reissuedAt、升级 schema v2", () -> {
            LegacyLicenseIssuer legacy = new LegacyLicenseIssuer(signer, Locale.CHINA);
            SignedLicense buggy = legacy.issueLegacy(TestFixtures.yearEndRecord());
            assertEquals(1, buggy.schemaVersion(), "旧证照为 v1");
            assertEquals("2027-12-31", buggy.issueDateText(), "旧证照签发日被周年污染");

            Instant reissuedAt = Instant.parse("2027-01-10T00:00:00Z");
            SignedLicense fixed = issuer.reissue(TestFixtures.yearEndRecord(), reissuedAt);
            assertEquals(2, fixed.schemaVersion(), "重签后 v2");
            assertEquals(buggy.issuedAt(), fixed.issuedAt(), "原始签发时间保留");
            assertEquals(reissuedAt, fixed.reissuedAt(), "重签时间写入");
            assertEquals("2026-12-31", fixed.issueDateText(), "日期修正为日历年");
            assertTrue(signer.verify(LicenseCodec.toCanonicalText(fixed), fixed.signature()),
                    "重签签名有效");
        });

        test("旧系统在不同 Locale 下产生不同的污染文本（缺陷复现）", () -> {
            LicenseRecord record = TestFixtures.record(
                    "X", LocalDate.of(2023, 1, 1), 1);
            String usText = new LegacyLicenseIssuer(signer, Locale.US)
                    .issueLegacy(record).issueDateText();
            String germanText = new LegacyLicenseIssuer(signer, Locale.GERMANY)
                    .issueLegacy(record).issueDateText();
            assertFalse(usText.equals(germanText),
                    "同一记录在不同服务器 Locale 下签发文本不同，正是缺陷");
        });

        test("旧污染证照的签名对其污染文本本身仍然有效（问题在文本不在签名）", () -> {
            LegacyLicenseIssuer legacy = new LegacyLicenseIssuer(signer, Locale.CHINA);
            SignedLicense buggy = legacy.issueLegacy(TestFixtures.yearEndRecord());
            assertTrue(signer.verify(LicenseCodec.toCanonicalText(buggy), buggy.signature()),
                    "旧证照密码学上有效，必须靠业务比对识别");
        });
    }
}
