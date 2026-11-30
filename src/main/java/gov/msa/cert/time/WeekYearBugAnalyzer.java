package gov.msa.cert.time;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 周年缺陷分析器：判定某个具体日期/文本是否落在旧系统的受影响窗口内。
 *
 * <p>存量证照的签发服务器历史 Locale 可能变化，扫描时用候选 Locale 集合逐一反查，
 * 任一 Locale 的旧渲染结果能解释证照内的错误文本，即判定为受影响证照。
 */
public final class WeekYearBugAnalyzer {

    /**
     * 存量扫描默认覆盖的候选 Locale：
     * ROOT/中国为 ISO 规则，美/英/德/法/日覆盖不同周历规则，足够解释历史数据。
     */
    public static final List<Locale> DEFAULT_CANDIDATE_LOCALES = List.of(
            Locale.ROOT,
            Locale.CHINA,
            Locale.US,
            Locale.UK,
            Locale.GERMANY,
            Locale.FRANCE,
            Locale.JAPAN);

    private final List<LegacyWeekYearRenderer> renderers;

    public WeekYearBugAnalyzer(List<Locale> candidateLocales) {
        if (candidateLocales == null || candidateLocales.isEmpty()) {
            throw new IllegalArgumentException("候选 Locale 集合不能为空");
        }
        List<LegacyWeekYearRenderer> list = new ArrayList<>();
        for (Locale locale : candidateLocales) {
            list.add(LegacyWeekYearRenderer.of(locale));
        }
        this.renderers = List.copyOf(list);
    }

    public static WeekYearBugAnalyzer withDefaults() {
        return new WeekYearBugAnalyzer(DEFAULT_CANDIDATE_LOCALES);
    }

    /**
     * 判断证照内嵌文本是否就是旧系统在某候选 Locale 下对权威日期渲染出的错误文本。
     *
     * @param authoritativeDate 权威档案中的真实日期
     * @param embeddedText      已签发证照文本里的日期
     * @return 命中的 Locale；未命中返回 null
     */
    public Locale matchBuggyText(LocalDate authoritativeDate, String embeddedText) {
        if (authoritativeDate == null || embeddedText == null) {
            return null;
        }
        String correct = LicenseDates.render(authoritativeDate);
        if (correct.equals(embeddedText)) {
            return null; // 文本正确，不可能是周年缺陷
        }
        for (LegacyWeekYearRenderer renderer : renderers) {
            if (renderer.render(authoritativeDate).equals(embeddedText)) {
                return renderer.locale();
            }
        }
        return null;
    }

    /** 枚举区间内（含端点）在指定 Locale 周年规则下会渲染错年份的日期，供测试/报表使用。 */
    public List<LocalDate> findDivergentDates(LocalDate start, LocalDate end, Locale locale) {
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("start 不能晚于 end");
        }
        LegacyWeekYearRenderer renderer = LegacyWeekYearRenderer.of(locale);
        List<LocalDate> result = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (renderer.isDivergent(d)) {
                result.add(d);
            }
        }
        return result;
    }

    public List<LegacyWeekYearRenderer> renderers() {
        return renderers;
    }
}
