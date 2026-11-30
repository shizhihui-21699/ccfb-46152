package gov.msa.cert.model;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 权威档案记录（系统-of-record）：证照"应该是什么"的唯一事实来源。
 *
 * <p>存量扫描时，证照内嵌文本要与这里的日期比对；到期日由
 * {@link gov.msa.cert.time.LicenseDates#expiryDate(LocalDate, int)} 按规则重算，
 * 不信任证照自身携带的到期日。
 *
 * @param certNo         证书编号（业务主键）
 * @param holder         持证人
 * @param rank           适任等级/职务
 * @param issueDate      权威签发日（日历年）
 * @param validityYears  有效期年数
 * @param issuedAt       签发操作的 UTC 时间戳
 */
public record LicenseRecord(
        String certNo,
        String holder,
        String rank,
        LocalDate issueDate,
        int validityYears,
        Instant issuedAt) {

    public LicenseRecord {
        if (certNo == null || certNo.isBlank()) {
            throw new IllegalArgumentException("certNo 不能为空");
        }
        if (holder == null || holder.isBlank()) {
            throw new IllegalArgumentException("holder 不能为空");
        }
        if (rank == null || rank.isBlank()) {
            throw new IllegalArgumentException("rank 不能为空");
        }
        if (issueDate == null) {
            throw new IllegalArgumentException("issueDate 不能为 null");
        }
        if (validityYears <= 0) {
            throw new IllegalArgumentException("validityYears 必须为正整数");
        }
        if (issuedAt == null) {
            throw new IllegalArgumentException("issuedAt 不能为 null");
        }
    }
}
