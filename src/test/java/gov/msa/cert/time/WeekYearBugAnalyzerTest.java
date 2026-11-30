package gov.msa.cert.time;

import gov.msa.cert.TestCase;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * 预期值来自 JDK 21 实测探针（WeekFields.of(locale)）：
 * <ul>
 *   <li>ROOT / zh_CN / en_US：firstDayOfWeek=SUNDAY, minimalDays=1；</li>
 *   <li>de_DE / en_GB / fr_FR：firstDayOfWeek=MONDAY, minimalDays=4（ISO 规则）。</li>
 * </ul>
 */
public class WeekYearBugAnalyzerTest extends TestCase {

    private final WeekYearBugAnalyzer analyzer = WeekYearBugAnalyzer.withDefaults();

    public WeekYearBugAnalyzerTest() {
        test("ISO 规则(德国)：2024-12-30/31 周年被渲染成 2025", () -> {
            LegacyWeekYearRenderer iso = LegacyWeekYearRenderer.of(Locale.GERMANY);
            assertEquals("2025-12-30", iso.render(LocalDate.of(2024, 12, 30)),
                    "ISO 第 1 周落在 2025 周年");
            assertEquals("2025-12-31", iso.render(LocalDate.of(2024, 12, 31)),
                    "ISO 第 1 周落在 2025 周年");
            assertTrue(iso.isDivergent(LocalDate.of(2024, 12, 31)), "存在分歧");
        });

        test("中国/ROOT 规则：2026 年 12-28 起就已进入 2027 周年（4 天窗口）", () -> {
            LegacyWeekYearRenderer cn = LegacyWeekYearRenderer.of(Locale.CHINA);
            assertEquals("2027-12-28", cn.render(LocalDate.of(2026, 12, 28)),
                    "minimalDays=1 规则下周一即跨年");
            assertEquals("2027-12-31", cn.render(LocalDate.of(2026, 12, 31)),
                    "年底最后一天周年属于 2027");
        });

        test("ISO 规则(德国)：2026 年底仍属第 53 周不分歧，2027 年初前三天反向分歧", () -> {
            LegacyWeekYearRenderer de = LegacyWeekYearRenderer.of(Locale.GERMANY);
            assertEquals("2026-12-31", de.render(LocalDate.of(2026, 12, 31)),
                    "周四仍在 2026 第 53 周");
            // 2027-01-01(周五)/01-02(周六)/01-03(周日) 仍属 ISO 2026 第 53 周
            assertEquals("2026-01-01", de.render(LocalDate.of(2027, 1, 1)),
                    "年初周五仍挂上年周年");
            assertEquals("2026-01-03", de.render(LocalDate.of(2027, 1, 3)),
                    "年初周日仍挂上年周年");
        });

        test("美制规则：2023-01-01 算 2023 年第 1 周，ISO(德国) 仍是 2022 年", () -> {
            LegacyWeekYearRenderer us = LegacyWeekYearRenderer.of(Locale.US);
            LegacyWeekYearRenderer iso = LegacyWeekYearRenderer.of(Locale.GERMANY);
            LocalDate d = LocalDate.of(2023, 1, 1);
            assertEquals("2023-01-01", us.render(d), "美制周日起周、minimalDays=1");
            assertEquals("2022-01-01", iso.render(d), "ISO 仍属 2022 第 52 周");
        });

        test("matchBuggyText 命中 ISO Locale（年底案例）", () -> {
            LocalDate authoritative = LocalDate.of(2026, 12, 31);
            Locale hit = analyzer.matchBuggyText(authoritative, "2027-12-31");
            assertTrue(hit != null, "至少一个候选 Locale 能解释错误文本");
        });

        test("matchBuggyText 命中 ISO Locale（年初反向案例）", () -> {
            LocalDate authoritative = LocalDate.of(2023, 1, 1);
            // 文本恰好与日历年一致，按定义不属于缺陷
            assertEquals(null, analyzer.matchBuggyText(authoritative, "2023-01-01"),
                    "文本正确时不应判定为缺陷");
            // 德/英/法 ISO 规则把它渲染成 2022；候选列表中 UK 排在 GERMANY 前，
            // 且两者 WeekFields 相同，故首个命中为 UK
            Locale isoHit = analyzer.matchBuggyText(authoritative, "2022-01-01");
            assertEquals(Locale.UK, isoHit, "ISO 系渲染器能解释 2022 文本");
        });

        test("文本本身正确时 matchBuggyText 返回 null", () ->
                assertEquals(null,
                        analyzer.matchBuggyText(LocalDate.of(2026, 7, 1), "2026-07-01"),
                        "无分歧"));

        test("任何候选 Locale 都解释不了的错误文本返回 null", () ->
                assertEquals(null,
                        analyzer.matchBuggyText(LocalDate.of(2026, 7, 1), "1999-07-01"),
                        "离奇年份不属于周年缺陷"));

        test("分歧日期只集中在年初年末，7 月全年无分歧", () -> {
            List<LocalDate> divergent = analyzer.findDivergentDates(
                    LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), Locale.CHINA);
            assertEquals(0L, divergent.size(), "7 月不可能触发周年分歧");
        });

        test("跨年区间内 ISO(德国) 分歧窗口只在 2027 年头三天", () -> {
            List<LocalDate> divergent = analyzer.findDivergentDates(
                    LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3), Locale.GERMANY);
            assertEquals(List.of(
                            LocalDate.of(2027, 1, 1),
                            LocalDate.of(2027, 1, 2),
                            LocalDate.of(2027, 1, 3)),
                    divergent, "ISO 规则下该窗口的分歧全部落在年初三天");
        });

        test("2026 年底中国规则分歧窗口为 12-28 至 12-31 四天", () -> {
            List<LocalDate> divergent = analyzer.findDivergentDates(
                    LocalDate.of(2026, 12, 27), LocalDate.of(2027, 1, 2), Locale.CHINA);
            assertEquals(List.of(
                            LocalDate.of(2026, 12, 28),
                            LocalDate.of(2026, 12, 29),
                            LocalDate.of(2026, 12, 30),
                            LocalDate.of(2026, 12, 31)),
                    divergent, "minimalDays=1 规则下窗口更长，更说明 Locale 风险");
        });
    }
}
