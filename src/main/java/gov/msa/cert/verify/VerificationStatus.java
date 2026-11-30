package gov.msa.cert.verify;

/**
 * 核验结论。
 *
 * <p>设计原则：正常证照的结论与旧系统完全一致（{@link #VALID}），
 * 但凡是发现周年缺陷痕迹的证照，一律不给 VALID，而是显式标记可疑，
 * 由重签流程修复后才能重新生效。
 */
public enum VerificationStatus {

    /** 签名正确、日期与权威档案一致、未过期：正常有效。 */
    VALID("有效"),

    /** 签名正确且未过期，但证照内嵌日期可被周年缺陷解释，等待重签。 */
    WEEK_YEAR_BUG_SUSPECT("周年缺陷可疑，需重签"),

    /** 签名正确，但内嵌日期与权威档案不一致且无法用周年缺陷解释（疑似数据错误）。 */
    DATE_MISMATCH("日期与权威档案不一致"),

    /** 签名正确，但已过期。 */
    EXPIRED("已过期"),

    /** 签名不正确或证照被篡改。 */
    INVALID_SIGNATURE("签名校验失败"),

    /** 证照文本结构损坏、字段缺失或日期无法解析。 */
    MALFORMED("证照格式损坏"),

    /** 查无权威档案，无法完成业务核验（密码学签名仍会单独报告）。 */
    RECORD_NOT_FOUND("权威档案缺失");

    private final String description;

    VerificationStatus(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
