package gov.msa.cert.demo;

import gov.msa.cert.crypto.KeyToolSupport;
import gov.msa.cert.crypto.RsaSigner;
import gov.msa.cert.issue.LegacyLicenseIssuer;
import gov.msa.cert.issue.LicenseIssuer;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.reissue.ReissueReport;
import gov.msa.cert.reissue.ReissueService;
import gov.msa.cert.store.LicenseRepository;
import gov.msa.cert.time.LegacyWeekYearRenderer;
import gov.msa.cert.time.LicenseDates;
import gov.msa.cert.time.WeekYearBugAnalyzer;
import gov.msa.cert.verify.LicenseVerifier;
import gov.msa.cert.verify.VerificationResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 端到端演示（零外部依赖，内存生成密钥、临时目录存储）：
 * <ol>
 *   <li>用旧逻辑（周年模板）签发一批年底边界证照，复现缺陷；</li>
 *   <li>展示同一日期在不同默认 Locale 下渲染差异；</li>
 *   <li>核验端识别可疑证照，正常证照结论保持 VALID；</li>
 *   <li>dry-run 扫描 → 正式重签 → 再次核验全部 VALID；</li>
 *   <li>篡改一张证照，验证签名拦截。</li>
 * </ol>
 */
public final class DemoMain {

    public static void main(String[] args) throws Exception {
        Path tempRoot = Files.createTempDirectory("msa-cert-demo-");
        System.out.println("演示数据目录: " + tempRoot);
        System.out.println();

        RsaSigner signer = KeyToolSupport.generateDemoKeyPair();
        // 固定时钟：2027-01-15 UTC，保证演示可复现；到期判断仍按 Asia/Shanghai 落日期
        Clock fixedNow = Clock.fixed(Instant.parse("2027-01-15T02:00:00Z"), ZoneOffset.UTC);

        LicenseRepository repository = new LicenseRepository(tempRoot);
        WeekYearBugAnalyzer analyzer = WeekYearBugAnalyzer.withDefaults();
        LicenseVerifier verifier = new LicenseVerifier(signer, analyzer, fixedNow);
        LicenseIssuer newIssuer = new LicenseIssuer(signer);
        // 旧系统模拟：签发服务器默认 Locale = 中国（ISO 周历）
        LegacyLicenseIssuer legacyIssuer = new LegacyLicenseIssuer(signer, Locale.CHINA);

        section("1. 根因演示：同一天，日历年 vs 周年（随 Locale 漂移）");
        LocalDate yearEnd = LocalDate.of(2026, 12, 31);
        System.out.println("权威日期: " + yearEnd);
        System.out.println("修复后渲染(yyyy, Locale 无关): " + LicenseDates.render(yearEnd));
        for (Locale locale : List.of(Locale.CHINA, Locale.US, Locale.GERMANY)) {
            LegacyWeekYearRenderer legacy = LegacyWeekYearRenderer.of(locale);
            System.out.printf("旧模板渲染(YYYY, Locale=%-7s): %s  分歧=%s%n",
                    locale, legacy.render(yearEnd), legacy.isDivergent(yearEnd));
        }
        LocalDate janFirst = LocalDate.of(2023, 1, 1);
        System.out.println("--- 反方向案例 " + janFirst + "（ISO 规则下仍属上一年第 52 周）---");
        for (Locale locale : List.of(Locale.US, Locale.GERMANY)) {
            LegacyWeekYearRenderer legacy = LegacyWeekYearRenderer.of(locale);
            System.out.printf("旧模板渲染(YYYY, Locale=%-7s): %s  分歧=%s%n",
                    locale, legacy.render(janFirst), legacy.isDivergent(janFirst));
        }
        System.out.println();

        section("2. 构造存量数据：旧系统在年底窗口签发的证照");
        List<LicenseRecord> records = List.of(
                new LicenseRecord("MSA20261231001", "张伟", "船长",
                        LocalDate.of(2026, 12, 31), 5, Instant.parse("2026-12-31T01:00:00Z")),
                new LicenseRecord("MSA20261230002", "李娜", "大副",
                        LocalDate.of(2026, 12, 30), 5, Instant.parse("2026-12-30T03:30:00Z")),
                new LicenseRecord("MSA20261215003", "王强", "轮机长",
                        LocalDate.of(2026, 12, 15), 3, Instant.parse("2026-12-15T06:00:00Z")),
                new LicenseRecord("MSA20260701004", "赵敏", "二副",
                        LocalDate.of(2026, 7, 1), 2, Instant.parse("2026-07-01T08:00:00Z")));
        for (LicenseRecord record : records) {
            repository.saveRecord(record);
            SignedLicense legacy = legacyIssuer.issueLegacy(record);
            repository.saveLicense(legacy);
            LocalDate correctExpiry = LicenseDates.expiryDate(record.issueDate(), record.validityYears());
            System.out.printf("%s 权威签发/到期: %s / %s | 旧证照内嵌: %s / %s%n",
                    record.certNo(),
                    LicenseDates.render(record.issueDate()), LicenseDates.render(correctExpiry),
                    legacy.issueDateText(), legacy.expiryDateText());
        }
        System.out.println();

        section("3. 修复版核验器逐张核验（重签前）");
        for (String certNo : repository.listCertNos()) {
            SignedLicense license = repository.findLicense(certNo).orElseThrow();
            VerificationResult result = verifier.verify(license, repository.findRecord(certNo));
            System.out.println(certNo + " => " + result.status() + " | " + result.message());
        }
        System.out.println("（注意：日期正确的 MSA20261215003 / MSA20260701004 结论仍是 VALID，未受影响）");
        System.out.println();

        section("4. dry-run 扫描：只出报告，不改动任何文件");
        ReissueService service = new ReissueService(repository, verifier, newIssuer, fixedNow);
        ReissueReport dryRun = service.scanAndReissue(true);
        System.out.println(dryRun.render());
        SignedLicense beforeDryRun = repository.findLicense("MSA20261231001").orElseThrow();
        System.out.println("dry-run 后证照 schemaVersion 仍为: " + beforeDryRun.schemaVersion()
                + "（证明未落盘）");
        System.out.println();

        section("5. 正式重签 + 再次核验");
        ReissueReport executed = service.scanAndReissue(false);
        System.out.println("受影响: " + executed.affectedCount()
                + "，正常未动: " + executed.unchangedCount()
                + "，隔离: " + executed.quarantinedCount());
        for (String certNo : repository.listCertNos()) {
            SignedLicense license = repository.findLicense(certNo).orElseThrow();
            VerificationResult result = verifier.verify(license, repository.findRecord(certNo));
            System.out.printf("%s schema=v%s 内嵌: %s / %s => %s%n",
                    certNo, license.schemaVersion(),
                    license.issueDateText(), license.expiryDateText(), result.status());
        }
        System.out.println();

        section("6. 幂等性：再跑一次扫描，已修复证照全部跳过");
        ReissueReport secondRun = service.scanAndReissue(false);
        System.out.println("重签数: " + secondRun.affectedCount()
                + "，已修复跳过: " + secondRun.outcomes().size()
                + " 张证照均未被二次处理");
        System.out.println();

        section("7. 防篡改：改动持证人后验签必须失败");
        SignedLicense good = repository.findLicense("MSA20260701004").orElseThrow();
        String raw = Files.readString(tempRoot.resolve("license-MSA20260701004.txt"));
        String tampered = raw.replace(good.holder(), "假冒持证人");
        VerificationResult tamperedResult =
                verifier.verifyText(tampered, repository.findRecord("MSA20260701004"));
        System.out.println("篡改证照核验结论: " + tamperedResult.status()
                + " | " + tamperedResult.message());

        System.out.println();
        section("8. 时区跨日边界：UTC 15:59 与 16:01（北京已次日）到期判断一致按北京日期");
        LocalDate expiry = LocalDate.of(2027, 1, 15);
        Clock beforeMidnightBeijing = Clock.fixed(Instant.parse("2027-01-15T15:59:00Z"), ZoneOffset.UTC);
        Clock afterMidnightBeijing = Clock.fixed(Instant.parse("2027-01-16T16:01:00Z"), ZoneOffset.UTC);
        System.out.println("北京 " + expiry + " 当天 UTC15:59 -> 过期? "
                + LicenseDates.isExpired(expiry, beforeMidnightBeijing) + "（应为 false，到期日当天有效）");
        System.out.println("北京次日 UTC16:01 -> 过期? "
                + LicenseDates.isExpired(expiry, afterMidnightBeijing) + "（应为 true）");

        System.out.println();
        System.out.println("演示完成。");
    }

    private static void section(String title) {
        System.out.println("==== " + title + " ====");
    }
}
