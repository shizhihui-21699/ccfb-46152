package gov.msa.cert.canonical;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 证照签名载荷的规范化文本（canonical form）。
 *
 * <p>签发端写签名与核验端重建签名必须逐字节一致，因此约定：
 * <ol>
 *   <li>字段按固定顺序排列（{@link #ORDERED_KEYS}），与 Map 迭代顺序无关；</li>
 *   <li>每行 {@code key=value}，以 {@code \n} 分隔，结尾无多余换行；</li>
 *   <li>key/value 中的 {@code =}、{@code \}、换行符做反斜杠转义，保证无歧义可逆；</li>
 *   <li>只接受字符串值，日期等类型由调用方先用
 *       {@link gov.msa.cert.time.LicenseDates} 统一渲染后传入。</li>
 * </ol>
 * schemaVersion 也参与签名，防止版本降级伪造。
 */
public final class CanonicalText {

    public static final String KEY_SCHEMA_VERSION = "schemaVersion";
    public static final String KEY_CERT_NO = "certNo";
    public static final String KEY_HOLDER = "holder";
    public static final String KEY_RANK = "rank";
    public static final String KEY_ISSUE_DATE = "issueDate";
    public static final String KEY_EXPIRY_DATE = "expiryDate";
    public static final String KEY_VALIDITY_YEARS = "validityYears";
    public static final String KEY_ISSUED_AT = "issuedAt";
    public static final String KEY_REISSUED_AT = "reissuedAt";
    public static final String KEY_ALGORITHM = "signAlgorithm";

    /** 规范化字段顺序；reissuedAt 仅在有值时输出。 */
    public static final List<String> ORDERED_KEYS = List.of(
            KEY_SCHEMA_VERSION,
            KEY_CERT_NO,
            KEY_HOLDER,
            KEY_RANK,
            KEY_ISSUE_DATE,
            KEY_EXPIRY_DATE,
            KEY_VALIDITY_YEARS,
            KEY_ISSUED_AT,
            KEY_REISSUED_AT,
            KEY_ALGORITHM);

    private CanonicalText() {
    }

    /** 按固定顺序把字段渲染为规范化文本，null 值字段跳过。 */
    public static String render(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (String key : ORDERED_KEYS) {
            if (!fields.containsKey(key)) {
                continue;
            }
            String value = fields.get(key);
            if (value == null) {
                continue;
            }
            if (!first) {
                sb.append('\n');
            }
            sb.append(escape(key)).append('=').append(escape(value));
            first = false;
        }
        // 兼容调用方传入了约定之外字段的情况：按字典序追加，保证确定性
        List<String> extras = new ArrayList<>();
        for (String key : fields.keySet()) {
            if (!ORDERED_KEYS.contains(key) && fields.get(key) != null) {
                extras.add(key);
            }
        }
        extras.sort(String::compareTo);
        for (String key : extras) {
            if (!first) {
                sb.append('\n');
            }
            sb.append(escape(key)).append('=').append(fields.get(key));
            first = false;
        }
        return sb.toString();
    }

    /** 解析规范化文本，保持字段出现顺序（主要用于审计/调试）。 */
    public static Map<String, String> parse(String text) {
        Map<String, String> result = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        for (String line : text.split("\n", -1)) {
            // 文件以换行结尾时 split 会产生末尾空串，空白行一律跳过
            if (line.isEmpty()) {
                continue;
            }
            int eq = indexOfUnescapedEquals(line);
            if (eq < 0) {
                throw new IllegalArgumentException("非法规范化行（缺少 =）: " + line);
            }
            String key = unescape(line.substring(0, eq));
            String value = unescape(line.substring(eq + 1));
            result.put(key, value);
        }
        return result;
    }

    private static int indexOfUnescapedEquals(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') {
                i++; // 跳过被转义字符
                continue;
            }
            if (c == '=') {
                return i;
            }
        }
        return -1;
    }

    static String escape(String raw) {
        StringBuilder sb = new StringBuilder(raw.length() + 4);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '=' -> sb.append("\\=");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    static String unescape(String escaped) {
        StringBuilder sb = new StringBuilder(escaped.length());
        for (int i = 0; i < escaped.length(); i++) {
            char c = escaped.charAt(i);
            if (c == '\\' && i + 1 < escaped.length()) {
                char next = escaped.charAt(++i);
                switch (next) {
                    case '\\' -> sb.append('\\');
                    case '=' -> sb.append('=');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    default -> throw new IllegalArgumentException("非法转义: \\" + next);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
