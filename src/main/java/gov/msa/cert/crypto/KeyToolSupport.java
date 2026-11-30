package gov.msa.cert.crypto;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.Certificate;

/**
 * RSA 密钥对载入与生成工具。支持 PKCS#12 KeyStore，
 * 也支持演示场景下内存生成 2048 位临时密钥。
 */
public final class KeyToolSupport {

    public static final String DEFAULT_KEYSTORE_TYPE = "PKCS12";
    public static final int DEMO_KEY_SIZE = 2048;

    private KeyToolSupport() {
    }

    /** 从 PKCS#12 文件载入签名密钥对。 */
    public static RsaSigner loadFromKeystore(Path keystorePath, char[] password, String alias) {
        try (InputStream in = Files.newInputStream(keystorePath)) {
            KeyStore keyStore = KeyStore.getInstance(DEFAULT_KEYSTORE_TYPE);
            keyStore.load(in, password);
            PrivateKey privateKey = (PrivateKey) keyStore.getKey(alias, password);
            Certificate certificate = keyStore.getCertificate(alias);
            if (privateKey == null || certificate == null) {
                throw new IllegalArgumentException("KeyStore 中找不到别名: " + alias);
            }
            PublicKey publicKey = certificate.getPublicKey();
            return new RsaSigner(privateKey, publicKey);
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("KeyStore 载入失败: " + keystorePath, e);
        }
    }

    /** 仅载入公钥（核验端部署形态）。 */
    public static RsaSigner verifyOnly(PublicKey publicKey) {
        return new RsaSigner(null, publicKey);
    }

    /** 演示/测试用：内存生成 RSA-2048 密钥对。 */
    public static RsaSigner generateDemoKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(DEMO_KEY_SIZE);
            KeyPair keyPair = generator.generateKeyPair();
            return new RsaSigner(keyPair.getPrivate(), keyPair.getPublic());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("演示密钥生成失败", e);
        }
    }
}
