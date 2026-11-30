package gov.msa.cert.reissue;

import gov.msa.cert.issue.LicenseIssuer;
import gov.msa.cert.model.LicenseRecord;
import gov.msa.cert.model.SignedLicense;
import gov.msa.cert.store.LicenseRepository;
import gov.msa.cert.verify.LicenseVerifier;
import gov.msa.cert.verify.VerificationResult;
import gov.msa.cert.verify.VerificationStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 存量证照批量扫描与重签。
 *
 * <p>关键约束：
 * <ul>
 *   <li>只动核验结论为 {@link VerificationStatus#WEEK_YEAR_BUG_SUSPECT} 的证照，
 *       正常证照逐张保持字节不变（正常核验结果因此不可能变化）；</li>
 *   <li>支持 dry-run：只出报告不落盘；</li>
 *   <li>幂等：已修复的 v2 证照再次扫描直接跳过；</li>
 *   <li>签名损坏、档案缺失等异常不自动处理，隔离并在报告中列出转人工；</li>
 *   <li>时间戳全部来自注入的 {@link Clock}，重签时刻可测试、可复现。</li>
 * </ul>
 */
public final class ReissueService {

    private final LicenseRepository repository;
    private final LicenseVerifier verifier;
    private final LicenseIssuer issuer;
    private final Clock clock;

    public ReissueService(LicenseRepository repository,
                          LicenseVerifier verifier,
                          LicenseIssuer issuer,
                          Clock clock) {
        this.repository = repository;
        this.verifier = verifier;
        this.issuer = issuer;
        this.clock = clock;
    }

    /** 扫描全部证照。dryRun=true 时只报告不写盘。 */
    public ReissueReport scanAndReissue(boolean dryRun) {
        List<ReissueOutcome> outcomes = new ArrayList<>();
        int affected = 0;
        int unchanged = 0;
        int quarantined = 0;

        for (String certNo : repository.listCertNos()) {
            Instant now = clock.instant();
            Optional<SignedLicense> licenseOpt = repository.findLicense(certNo);
            Optional<LicenseRecord> recordOpt = repository.findRecord(certNo);

            if (licenseOpt.isEmpty()) {
                outcomes.add(ReissueOutcome.of(certNo, ReissueAction.QUARANTINED,
                        "证照文件枚举到但读取失败", now));
                quarantined++;
                continue;
            }
            SignedLicense license = licenseOpt.get();

            // 幂等：已是修复版且核验正常，不再触碰
            if (license.isReissued()) {
                outcomes.add(ReissueOutcome.of(certNo, ReissueAction.ALREADY_FIXED,
                        "schemaVersion=2，已为重签版本", now));
                continue;
            }

            if (recordOpt.isEmpty()) {
                outcomes.add(ReissueOutcome.of(certNo, ReissueAction.MISSING_RECORD,
                        "无权威档案，无法判定日期是否被周年缺陷污染", now));
                quarantined++;
                continue;
            }

            VerificationResult result = verifier.verify(license, recordOpt);

            switch (result.status()) {
                case WEEK_YEAR_BUG_SUSPECT -> {
                    affected++;
                    if (!dryRun) {
                        SignedLicense fixed = issuer.reissue(recordOpt.get(), now);
                        repository.saveLicense(fixed);
                    }
                    outcomes.add(ReissueOutcome.of(certNo, ReissueAction.REISSUED, result, now));
                }
                case VALID, EXPIRED -> {
                    // 日期正确的证照（含已过期的正常证照）一律不动
                    unchanged++;
                    outcomes.add(ReissueOutcome.of(certNo, ReissueAction.UNCHANGED, result, now));
                }
                default -> {
                    // INVALID_SIGNATURE / MALFORMED / DATE_MISMATCH / RECORD_NOT_FOUND
                    quarantined++;
                    outcomes.add(ReissueOutcome.of(certNo, ReissueAction.QUARANTINED, result, now));
                }
            }
        }

        return new ReissueReport(dryRun, affected, unchanged, quarantined,
                List.copyOf(outcomes), clock.instant());
    }
}
