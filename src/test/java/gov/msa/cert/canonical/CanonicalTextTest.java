package gov.msa.cert.canonical;

import gov.msa.cert.TestCase;

import java.util.LinkedHashMap;
import java.util.Map;

public class CanonicalTextTest extends TestCase {

    public CanonicalTextTest() {
        test("按固定顺序输出，与 Map 插入顺序无关", () -> {
            Map<String, String> reverse = new LinkedHashMap<>();
            reverse.put(CanonicalText.KEY_ALGORITHM, "SHA256withRSA");
            reverse.put(CanonicalText.KEY_CERT_NO, "MSA001");
            Map<String, String> natural = new LinkedHashMap<>();
            natural.put(CanonicalText.KEY_CERT_NO, "MSA001");
            natural.put(CanonicalText.KEY_ALGORITHM, "SHA256withRSA");
            assertEquals(CanonicalText.render(natural), CanonicalText.render(reverse),
                    "规范化输出必须与插入顺序无关");
            assertTrue(CanonicalText.render(natural).startsWith("certNo=MSA001\n"),
                    "certNo 按约定顺序在前");
        });

        test("null 字段被跳过（reissuedAt 缺省场景）", () -> {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put(CanonicalText.KEY_CERT_NO, "MSA001");
            fields.put(CanonicalText.KEY_REISSUED_AT, null);
            String text = CanonicalText.render(fields);
            assertFalse(text.contains("reissuedAt"), "null 字段不应出现");
        });

        test("转义可逆：等号、反斜杠、换行", () -> {
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put(CanonicalText.KEY_HOLDER, "张=伟\n\\测试");
            String text = CanonicalText.render(fields);
            Map<String, String> parsed = CanonicalText.parse(text);
            assertEquals("张=伟\n\\测试", parsed.get(CanonicalText.KEY_HOLDER),
                    "特殊字符往返一致");
        });

        test("解析非法行抛出异常", () ->
                assertThrows(IllegalArgumentException.class,
                        () -> CanonicalText.parse("没有等号的一行"), "缺少 ="));

        test("非法转义序列抛出异常", () ->
                assertThrows(IllegalArgumentException.class,
                        () -> CanonicalText.parse("k=bad\\x"), "非法反斜杠转义"));

        test("空文本解析为空 Map", () ->
                assertEquals(0, CanonicalText.parse("").size(), "空文本"));
    }
}
