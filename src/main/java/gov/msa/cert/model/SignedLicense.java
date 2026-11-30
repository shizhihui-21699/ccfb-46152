package gov.msa.cert.model;

import java.time.Instant;

/**
 * 已签发的电子证照（含签名文本）。
 *
 * <p>这是写进证照文件、核验端实际拿到的东西。内嵌日期字段保留字符串形态，
 * 因为缺陷恰恰出在"文本渲染"环节——扫描时必须能看到证照里到底写了什么，
 * 不能在读入时就用正确解析器把错误文本"洗白"。
 *
 * @param schemaVersion 证照结构版本：1=旧版（含周年缺陷风险），2=重签后的修复版
 * @param certNo        证书编号
 * @param holder        持证人
 * @param rank          适任等级/职务
 * @param issueDateText 证照内嵌签发日文本
 * @param expiryDateText 证照内嵌到期日文本
 * @param validityYears 有效期年数
 * @param issuedAt      首次签发 UTC 时间戳
 * @param reissuedAt    重签 UTC 时间戳；未重签为 null（v1 不输出该字段）
 * @param signAlgorithm 签名算法标识
 * @param signature     Base64 签名
 */
public record SignedLicense(
        int schemaVersion,
        String certNo,
        String holder,
        String rank,
        String issueDateText,
        String expiryDateText,
        int validityYears,
        Instant issuedAt,
        Instant reissuedAt,
        String signAlgorithm,
        String signature) {

    public SignedLicense {
        if (certNo == null || certNo.isBlank()) {
            throw new IllegalArgumentException("certNo 不能为空");
        }
        if (issueDateText == null || issueDateText.isBlank()) {
            throw new IllegalArgumentException("issueDateText 不能为空");
        }
        if (expiryDateText == null || expiryDateText.isBlank()) {
            throw new IllegalArgumentException("expiryDateText 不能为空");
        }
        if (issuedAt == null) {
            throw new IllegalArgumentException("issuedAt 不能为 null");
        }
        if (signAlgorithm == null || signAlgorithm.isBlank()) {
            throw new IllegalArgumentException("signAlgorithm 不能为空");
        }
        if (signature == null || signature.isBlank()) {
            throw new IllegalArgumentException("signature 不能为空");
        }
        if (schemaVersion != 1 && schemaVersion != 2) {
            throw new IllegalArgumentException("未知 schemaVersion: " + schemaVersion);
        }
    }

    public boolean isReissued() {
        return schemaVersion == 2;
    }
}
