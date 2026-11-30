package gov.msa.cert.time;

import gov.msa.cert.TestCase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

/**
 * 回归防线：在多种 JVM 默认 Locale / 时区下，修复后的渲染与到期判断必须完全一致；
 * 同时全量扫描 2000-2031，证明旧渲染器的分歧日期确实只出现在年初年末窗口，
 * 而新渲染器在任何 Locale 下都永不分歧。
 */
public class LocaleIndependenceTest extends TestCase {

    private static final List<Locale> LOCALES = List.of(
            Locale.ROOT, Locale.CHINA, Locale.US, Locale.UK,
            Locale.GERMANY, Locale.FRANCE, Locale.JAPAN,
            new Locale("ar", "SA"), new Locale("th", "TH"), Locale.ENGLISH);

    private static final List<ZoneId> ZONES = List.of(
            ZoneId.of("Asia/Shanghai"),
            ZoneId.of("UTC"),
            ZoneId.of("America/New_York"),
            ZoneId.of("Europe/Berlin"),
            ZoneId.of("Pacific/Auckland"));

    public LocaleIndependenceTest() {
        test("修复后渲染器在所有 Locale 下输出完全相同", () -> {
            LocalDate start = LocalDate.of(2000, 1, 1);
            LocalDate end = LocalDate.of(2031, 12, 31);
            int checked = 0;
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                String baseline = LicenseDates.render(d);
                for (Locale locale : LOCALES) {
                    // 模拟服务器默认 Locale 被人为改动
                    String underLocale = DateTimeFormatterRunner.renderWithDefaultLocale(d, locale);
                    assertEquals(baseline, underLocale,
                            "日期 " + d + " 在 Locale " + locale + " 下渲染漂移");
                }
                checked++;
            }
            assertTrue(checked > 11000, "扫描天数应覆盖 31 年，实际 " + checked);
        });

        test("旧周年渲染器在 31 年扫描中分歧日期全部落在 1 月或 12 月", () -> {
            LocalDate start = LocalDate.of(2000, 1, 1);
            LocalDate end = LocalDate.of(2031, 12, 31);
            for (Locale locale : List.of(Locale.ROOT, Locale.US, Locale.GERMANY)) {
                LegacyWeekYearRenderer legacy = LegacyWeekYearRenderer.of(locale);
                for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                    if (legacy.isDivergent(d)) {
                        assertTrue(d.getMonthValue() == 12 || d.getMonthValue() == 1,
                                locale + " 分歧日出现在非边界月份: " + d);
                    }
                }
            }
        });

        test("同一日期事故窗口随 Locale 不同而不同（证明缺陷的地区敏感性）", () -> {
            // 2023-01-01：US/中国(minimalDays=1) 视为 2023 周，德国(ISO, minimalDays=4) 视为 2022 周
            LocalDate d = LocalDate.of(2023, 1, 1);
            String us = LegacyWeekYearRenderer.of(Locale.US).render(d);
            String iso = LegacyWeekYearRenderer.of(Locale.GERMANY).render(d);
            assertFalse(us.equals(iso), "US 与 ISO 对 2023-01-01 的周年判定必须不同");
            // 2026-12-30：中国规则已属 2027，德国 ISO 仍属 2026
            LocalDate yearEnd = LocalDate.of(2026, 12, 30);
            assertFalse(
                    LegacyWeekYearRenderer.of(Locale.CHINA).render(yearEnd)
                            .equals(LegacyWeekYearRenderer.of(Locale.GERMANY).render(yearEnd)),
                    "2026-12-30 在不同 Locale 下周年不同");
            // 而修复后渲染器对两个日期都给出确定的日历年文本
            assertEquals("2023-01-01", LicenseDates.render(d), "日历年不受 Locale 影响");
            assertEquals("2026-12-30", LicenseDates.render(yearEnd), "日历年不受 Locale 影响");
        });

        test("today/到期判断在任意默认时区下都按 Asia/Shanghai 落日期", () -> {
            Instant instant = Instant.parse("2026-12-31T17:30:00Z"); // 北京 2027-01-01 01:30
            LocalDate expected = LocalDate.of(2027, 1, 1);
            for (ZoneId defaultZone : ZONES) {
                Clock clock = Clock.fixed(instant, defaultZone);
                assertEquals(expected, LicenseDates.today(clock),
                        "默认时区 " + defaultZone + " 不应影响北京日期");
            }
        });

        test("跨日边界：北京零点两侧的过期判定与 UTC 时钟位置无关", () -> {
            LocalDate expiry = LocalDate.of(2026, 12, 31);
            // 北京 2027-01-01 00:00:00 = UTC 2026-12-31T16:00
            Clock firstSecondOfNextDay =
                    Clock.fixed(Instant.parse("2026-12-31T16:00:00Z"), ZoneOffset.UTC);
            Clock lastSecondOfDay =
                    Clock.fixed(Instant.parse("2026-12-31T15:59:59Z"), ZoneOffset.UTC);
            assertTrue(LicenseDates.isExpired(expiry, firstSecondOfNextDay),
                    "北京已进入次日 => 过期");
            assertFalse(LicenseDates.isExpired(expiry, lastSecondOfDay),
                    "北京仍在到期日当天 => 有效");
        });
    }

    /** 借助临时切换默认 Locale 模拟旧服务器环境（测试结束后恢复）。 */
    private static final class DateTimeFormatterRunner {
        static String renderWithDefaultLocale(LocalDate date, Locale locale) {
            Locale original = Locale.getDefault();
            try {
                Locale.setDefault(locale);
                return LicenseDates.DATE_FORMATTER.format(date);
            } finally {
                Locale.setDefault(original);
            }
        }
    }
}
