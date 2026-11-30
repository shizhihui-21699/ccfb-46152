package gov.msa.cert.crypto;

import gov.msa.cert.TestCase;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class RsaSignerTest extends TestCase {

    private final RsaSigner signer = KeyToolSupport.generateDemoKeyPair();

    public RsaSignerTest() {
        test("签名/验签往返成功", () -> {
            String payload = "certNo=MSA001\nexpiryDate=2031-02-28";
            String signature = signer.sign(payload);
            assertTrue(signer.verify(payload, signature), "合法签名必须通过");
        });

        test("载荷被改动一个字符即验签失败", () -> {
            String payload = "certNo=MSA001\nexpiryDate=2031-02-28";
            String signature = signer.sign(payload);
            assertFalse(signer.verify(payload + " ", signature), "追加空格也算篡改");
            assertFalse(signer.verify(payload.replace("MSA001", "MSA002"), signature),
                    "替换字段值算篡改");
        });

        test("非法 Base64 签名返回 false 而不是抛异常", () ->
                assertFalse(signer.verify("payload", "@@@not-base64@@@"),
                        "脏数据安全拒绝"));

        test("null 签名返回 false", () ->
                assertFalse(signer.verify("payload", null), "null 签名"));

        test("只持公钥的核验端不能执行签名，但可以验签", () -> {
            RsaSigner verifyOnly = KeyToolSupport.verifyOnly(signer.publicKey());
            assertThrows(IllegalStateException.class, () -> verifyOnly.sign("x"),
                    "无私钥签名必须拒绝");
            String signature = signer.sign("payload");
            assertTrue(verifyOnly.verify("payload", signature),
                    "公钥核验端正常验签");
        });

        test("签名是标准 Base64 且可解码", () -> {
            String signature = signer.sign("payload");
            byte[] decoded = Base64.getDecoder().decode(signature);
            assertTrue(decoded.length == 256, "RSA-2048 签名长度应为 256 字节");
            // UTF-8 编码一致性：中文载荷
            String chinese = "持证人=张伟\n职务=船长";
            String sig = signer.sign(chinese);
            assertTrue(signer.verify(chinese, sig), "中文载荷验签");
            assertFalse(signer.verify(new String(chinese.getBytes(StandardCharsets.ISO_8859_1)),
                    sig), "编码被破坏后验签失败");
        });
    }
}
