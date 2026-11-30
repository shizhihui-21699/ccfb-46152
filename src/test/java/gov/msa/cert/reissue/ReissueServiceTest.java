package gov.msa.cert.reissue;

import gov.msa.cert.TestCase;
import gov.msa.cert.TestFixtures;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.issue.LegacyLicenseIssuer;
import gov.msa.cert.issue.LicenseIssuer;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.store.LicenseRepository;
import gov.msa.cert.time.WeekYearBugAnalyzer;
import gov.msa.cert.verify.LicenseVerifier;
import gov.msa.cert.verify.VerificationResult;
import gov.msa.cert.verify.VerificationStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

public class ReissueServiceTest extends TestCase {

    private final RsaSigner signer = TestFixtures.newSigner();
    private final Clock clock = Clock.fixed(
            Instant.parse("2027-01-15T02:00:00Z"), ZoneOffset.UTC);

    private Path tempDir;
    private LicenseRepository repository;
    private LicenseVerifier verifier;
    private LicenseIssuer issuer;
    private ReissueService service;

    public ReissueServiceTest() {
        // 用带前置步骤的用例模拟 @BeforeEach
        testWithCase("完整重签流程：dry-run 不改盘、正式只动受影响证照、正常证照字节不变", () -> {
            prepare();
            LicenseRecord affected = TestFixtures.yearEndRecord();
            LicenseRecord normal = TestFixtures.midYearRecord();
            LegacyLicenseIssuer legacy = new LegacyLicenseIssuer(signer, Locale.CHINA);
            repository.saveRecord(affected);
            repository.saveRecord(normal);
            repository.saveLicense(legacy.issueLegacy(affected));
            repository.saveLicense(legacy.issueLegacy(normal));

            String normalBefore = Files.readString(
                    tempDir.resolve("license-MSA20260701004.txt"));

            ReissueReport dryRun = service.scanAndReissue(true);
            assertEquals(1, dryRun.affectedCount(), "dry-run 识别 1 张受影响");
            assertEquals(1, dryRun.unchangedCount(), "1 张正常");
            assertEquals(1, repository.findLicense(affected.certNo()).orElseThrow().schemaVersion(),
                    "dry-run 不得落盘");

            ReissueReport executed = service.scanAndReissue(false);
            assertEquals(1, executed.affectedCount(), "正式重签 1 张");
            SignedLicense fixed = repository.findLicense(affected.certNo()).orElseThrow();
            assertEquals(2, fixed.schemaVersion(), "已升级 v2");
            assertEquals("2026-12-31", fixed.issueDateText(), "日期修正");
            assertEquals(LocalDate.of(2031, 12, 30).toString(),
                    fixed.expiryDateText(), "到期日修正（2026-12-31 +5y -1d）");

            String normalAfter = Files.readString(
                    tempDir.resolve("license-MSA20260701004.txt"));
            assertEquals(normalBefore, normalAfter, "正常证照文件字节必须完全不变");

            VerificationResult recheck = verifier.verify(
                    fixed, repository.findRecord(affected.certNo()));
            assertEquals(VerificationStatus.VALID, recheck.status(), "重签后核验通过");
        });

        testWithCase("幂等：重复执行不会二次重签", () -> {
            prepare();
            LicenseRecord affected = TestFixtures.yearEndRecord();
            repository.saveRecord(affected);
            repository.saveLicense(new LegacyLicenseIssuer(signer, Locale.CHINA)
                    .issueLegacy(affected));

            service.scanAndReissue(false);
            ReissueReport second = service.scanAndReissue(false);
            assertEquals(0, second.affectedCount(), "第二次无重签");
            assertEquals(ReissueAction.ALREADY_FIXED,
                    second.outcomes().get(0).action(), "标记为已修复跳过");
        });

        testWithCase("签名损坏证照进入隔离，不被自动重签", () -> {
            prepare();
            LicenseRecord normal = TestFixtures.midYearRecord();
            repository.saveRecord(normal);
            SignedLicense good = new LegacyLicenseIssuer(signer).issueLegacy(normal);
            repository.saveLicense(good);
            // 直接破坏文件里的签名
            Path file = tempDir.resolve("license-" + normal.certNo() + ".txt");
            String content = Files.readString(file);
            Files.writeString(file, content.replace(good.signature(), good.signature() + "AA"));

            ReissueReport report = service.scanAndReissue(false);
            assertEquals(1, report.quarantinedCount(), "损坏证照隔离");
            assertEquals(ReissueAction.QUARANTINED,
                    report.outcomes().get(0).action(), "隔离动作");
        });

        testWithCase("缺权威档案的证照隔离待人工", () -> {
            prepare();
            LicenseRecord normal = TestFixtures.midYearRecord();
            repository.saveLicense(new LegacyLicenseIssuer(signer).issueLegacy(normal));
            // 故意不存 record
            ReissueReport report = service.scanAndReissue(false);
            assertEquals(ReissueAction.MISSING_RECORD,
                    report.outcomes().get(0).action(), "缺档案隔离");
        });

        testWithCase("批量混合场景的统计数字正确", () -> {
            prepare();
            LegacyLicenseIssuer legacy = new LegacyLicenseIssuer(signer, Locale.CHINA);
            List<LicenseRecord> records = List.of(
                    TestFixtures.yearEndRecord(),
                    TestFixtures.record("MSA20261230002", LocalDate.of(2026, 12, 30), 5),
                    TestFixtures.midYearRecord(),
                    TestFixtures.record("MSA20260301005", LocalDate.of(2026, 3, 1), 3));
            for (LicenseRecord r : records) {
                repository.saveRecord(r);
                repository.saveLicense(legacy.issueLegacy(r));
            }
            ReissueReport report = service.scanAndReissue(false);
            assertEquals(4, report.totalScanned(), "总数");
            assertEquals(2, report.affectedCount(), "年底两张受影响");
            assertEquals(2, report.unchangedCount(), "其余两张不动");
            assertEquals(0, report.quarantinedCount(), "无隔离");
            // 全部重签完成后再核验，全部 VALID
            for (LicenseRecord r : records) {
                VerificationResult vr = verifier.verify(
                        repository.findLicense(r.certNo()).orElseThrow(),
                        repository.findRecord(r.certNo()));
                assertEquals(VerificationStatus.VALID, vr.status(),
                        r.certNo() + " 重签后 VALID");
            }
        });

        testWithCase("审计报告包含每张证照的处置明细", () -> {
            prepare();
            LicenseRecord affected = TestFixtures.yearEndRecord();
            repository.saveRecord(affected);
            repository.saveLicense(new LegacyLicenseIssuer(signer, Locale.CHINA)
                    .issueLegacy(affected));
            ReissueReport report = service.scanAndReissue(true);
            String rendered = report.render();
            assertTrue(rendered.contains("WEEK_YEAR_BUG_SUSPECT"), "报告含核验状态");
            assertTrue(rendered.contains(affected.certNo()), "报告含证书编号");
            assertTrue(rendered.contains("DRY-RUN"), "报告含运行模式");
        });
    }

    private void prepare() throws Exception {
        tempDir = Files.createTempDirectory("msa-reissue-test-");
        repository = new LicenseRepository(tempDir);
        verifier = new LicenseVerifier(signer, WeekYearBugAnalyzer.withDefaults(), clock);
        issuer = new LicenseIssuer(signer);
        service = new ReissueService(repository, verifier, issuer, clock);
    }
}
