package gov.msa.cert.reissue;

/**
 * 单张证照在重签扫描中的处置动作。
 */
public enum ReissueAction {

    /** 受周年缺陷影响，已（或将）重签。 */
    REISSUED("重签修复"),

    /** 核验正常，未做任何改动。 */
    UNCHANGED("保持不变"),

    /** 已重签过（schema v2），幂等跳过。 */
    ALREADY_FIXED("已修复，跳过"),

    /** 签名损坏/被篡改，批处理不自动处理，转人工。 */
    QUARANTINED("隔离待人工"),

    /** 有证照但无权威档案，无法判定，转人工。 */
    MISSING_RECORD("缺权威档案");

    private final String description;

    ReissueAction(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
