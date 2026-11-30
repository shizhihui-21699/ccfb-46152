package gov.msa.cert.reissue;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 一次批量扫描的汇总报告。
 */
public record ReissueReport(
        boolean dryRun,
        int affectedCount,
        int unchangedCount,
        int quarantinedCount,
        List<ReissueOutcome> outcomes,
        Instant generatedAt) {

    public int totalScanned() {
        return outcomes.size();
    }

    /** 渲染人工可读的审计报告。 */
    public String render() {
        StringBuilder sb = new StringBuilder();
        sb.append("==== 海事证照周年缺陷存量扫描报告 ====\n");
        sb.append("生成时间(UTC): ").append(generatedAt).append('\n');
        sb.append("运行模式: ").append(dryRun ? "DRY-RUN（只扫描不写盘）" : "正式执行（已落盘重签）").append('\n');
        sb.append("扫描总数: ").append(totalScanned()).append('\n');
        sb.append("受影响并重签: ").append(affectedCount).append('\n');
        sb.append("正常未改动: ").append(unchangedCount).append('\n');
        sb.append("隔离待人工: ").append(quarantinedCount).append('\n');
        sb.append("---- 明细 ----\n");
        for (ReissueOutcome outcome : outcomes) {
            sb.append(outcome.toAuditLine()).append('\n');
        }
        return sb.toString();
    }

    public List<ReissueOutcome> outcomesByAction(ReissueAction action) {
        return outcomes.stream()
                .filter(o -> o.action() == action)
                .collect(Collectors.toList());
    }
}
