package gov.msa.cert.reissue;

import gov.msa.cert.verify.VerificationResult;
import gov.msa.cert.verify.VerificationStatus;

import java.time.Instant;

/**
 * 单张证照的重签处理记录（审计流水的一行）。
 */
public record ReissueOutcome(
        String certNo,
        ReissueAction action,
        VerificationStatus verificationStatus,
        String detail,
        Instant processedAt) {

    public static ReissueOutcome of(String certNo, ReissueAction action,
                                    VerificationResult result, Instant now) {
        return new ReissueOutcome(certNo, action, result.status(), result.message(), now);
    }

    public static ReissueOutcome of(String certNo, ReissueAction action,
                                    String detail, Instant now) {
        return new ReissueOutcome(certNo, action, null, detail, now);
    }

    /** 输出为逐行 key=value 的审计文本。 */
    public String toAuditLine() {
        return "certNo=" + certNo + '\n'
                + "action=" + action.name() + " (" + action.description() + ")\n"
                + "verificationStatus=" + (verificationStatus == null ? "N/A" : verificationStatus.name()) + '\n'
                + "detail=" + detail.replace("\n", " ") + '\n'
                + "processedAt=" + (processedAt == null ? "N/A" : processedAt.toString()) + '\n';
    }
}
