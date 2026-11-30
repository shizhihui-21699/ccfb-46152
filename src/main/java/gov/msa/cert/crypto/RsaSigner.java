package gov.msa.cert.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 证照电子签名：SHA256withRSA，签名载荷为规范化文本的 UTF-8 字节。
 * 输出 Base64（标准字母表，无行折行），便于写进文本证照。
 */
public final class RsaSigner {

    public static final String ALGORITHM = "SHA256withRSA";

    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    public RsaSigner(PrivateKey privateKey, PublicKey publicKey) {
        if (publicKey == null) {
            throw new IllegalArgumentException("publicKey 不能为 null");
        }
        this.privateKey = privateKey; // 核验端可只传公钥
        this.publicKey = publicKey;
    }

    public String algorithm() {
        return ALGORITHM;
    }

    /** 核验端部署时只分发公钥。 */
    public PublicKey publicKey() {
        return publicKey;
    }

    public boolean hasPrivateKey() {
        return privateKey != null;
    }

    /** 签发/重签时调用，需要私钥。 */
    public String sign(String canonicalText) {
        if (privateKey == null) {
            throw new IllegalStateException("未配置私钥，不能执行签名");
        }
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initSign(privateKey);
            signature.update(canonicalText.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("签名失败: " + e.getMessage(), e);
        }
    }

    /** 核验签名，只依赖公钥。 */
    public boolean verify(String canonicalText, String base64Signature) {
        if (base64Signature == null) {
            return false;
        }
        try {
            byte[] sigBytes = Base64.getDecoder().decode(base64Signature);
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initVerify(publicKey);
            signature.update(canonicalText.getBytes(StandardCharsets.UTF_8));
            return signature.verify(sigBytes);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            // Base64 非法或签名结构错误都按验签失败处理，不向外抛异常
            return false;
        }
    }

    public static PublicKey loadPublicKey(byte[] x509Der) {
        try {
            return KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(x509Der));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("公钥载入失败", e);
        }
    }

    public static PrivateKey loadPrivateKey(byte[] pkcs8Der) {
        try {
            return KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(pkcs8Der));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("私钥载入失败", e);
        }
    }
}
