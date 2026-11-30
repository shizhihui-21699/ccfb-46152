package gov.msa.cert.time;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;

/**
 * 复现旧系统缺陷的渲染器：pattern 使用大写 {@code YYYY}（week-based-year，周年）。
 *
 * <p>周年的跨年规则取决于 {@link Locale} 对应的 {@link java.time.temporal.WeekFields}：
 * <ul>
 *   <li>ISO 规则（中国/欧洲等，一周起始周一、每年至少 4 天）：
 *       2024-12-30、12-31 同属 2025 年第 1 周，周年渲染成 2025。</li>
 *   <li>美制规则（一周起始周日、最少 1 天）：
 *       2023-01-01（周日）被算作 2023 年第 1 周，而 ISO 规则下仍是 2022 年。</li>
 * </ul>
 * 因此同一台服务器换个默认 Locale，受影响的日期窗口就不同——这正是必须把 Locale
 * 钉死、并改用日历年的原因。本类仅用于存量扫描反查与测试复现，新签发流程禁止使用。
 */
public final class LegacyWeekYearRenderer {

    private final DateTimeFormatter legacyFormatter;
    private final Locale locale;

    private LegacyWeekYearRenderer(Locale locale) {
        this.locale = locale;
        // 大写 YYYY = week-based-year；其余部分与旧模板保持一致
        this.legacyFormatter = DateTimeFormatter.ofPattern("YYYY-MM-dd")
                .withLocale(locale)
                .withResolverStyle(ResolverStyle.SMART);
    }

    /** 按指定 Locale 的周年规则构造旧渲染器。 */
    public static LegacyWeekYearRenderer of(Locale locale) {
        if (locale == null) {
            throw new IllegalArgumentException("locale 不能为 null");
        }
        return new LegacyWeekYearRenderer(locale);
    }

    public Locale locale() {
        return locale;
    }

    /** 旧系统对该日期渲染出的文本（可能是错误年份）。 */
    public String render(LocalDate date) {
        return legacyFormatter.format(date);
    }

    /**
     * 该日期在这个 Locale 的周年规则下，渲染结果是否与日历年不一致。
     * 不一致即意味着旧系统在该日期上会写错年份。
     */
    public boolean isDivergent(LocalDate date) {
        return !render(date).equals(LicenseDates.render(date));
    }
}
