package gov.msa.cert.time;

import gov.msa.cert.TestCase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

public class LicenseDatesTest extends TestCase {

    public LicenseDatesTest() {
        test("yyyy 渲染使用日历年，2024-12-31 仍是 2024", () ->
                assertEquals("2024-12-31", LicenseDates.render(LocalDate.of(2024, 12, 31)),
                        "年底日期的日历年不能漂移"));

        test("2026 年底边界日期渲染稳定", () -> {
            assertEquals("2026-12-30", LicenseDates.render(LocalDate.of(2026, 12, 30)), "12-30");
            assertEquals("2026-12-31", LicenseDates.render(LocalDate.of(2026, 12, 31)), "12-31");
            assertEquals("2027-01-01", LicenseDates.render(LocalDate.of(2027, 1, 1)), "元旦");
        });

        test("严格解析往返一致", () -> {
            LocalDate date = LocalDate.of(2026, 2, 28);
            assertEquals(date, LicenseDates.parseDate(LicenseDates.render(date)), "往返");
        });

        test("非法日期(2026-02-30)在 STRICT 模式下拒绝", () ->
                assertThrows(DateTimeParseException.class,
                        () -> LicenseDates.parseDate("2026-02-30"), "非法日历日必须拒绝"));

        test("空文本解析拒绝", () ->
                assertThrows(DateTimeParseException.class,
                        () -> LicenseDates.parseDate("  "), "空文本"));

        test("到期日=签发日+N年-1天", () -> {
            assertEquals(LocalDate.of(2031, 2, 28),
                    LicenseDates.expiryDate(LocalDate.of(2026, 3, 1), 5),
                    "5 年期");
            assertEquals(LocalDate.of(2027, 6, 30),
                    LicenseDates.expiryDate(LocalDate.of(2026, 7, 1), 1),
                    "1 年期");
        });

        test("闰年 2 月 29 日签发的到期日确定可复现", () ->
                assertEquals(LocalDate.of(2025, 2, 27),
                        LicenseDates.expiryDate(LocalDate.of(2020, 2, 29), 5),
                        "plusYears 归一到 2/28 再减 1 天 => 2/27"));

        test("有效期年数必须为正数", () -> {
            assertThrows(IllegalArgumentException.class,
                    () -> LicenseDates.expiryDate(LocalDate.of(2026, 1, 1), 0), "0 年");
            assertThrows(IllegalArgumentException.class,
                    () -> LicenseDates.expiryDate(LocalDate.of(2026, 1, 1), -1), "负年数");
        });

        test("UTC 16:00 对应北京次日，today 按 Asia/Shanghai 落日期", () -> {
            Clock utc4pm = Clock.fixed(Instant.parse("2026-12-31T16:00:00Z"), ZoneOffset.UTC);
            assertEquals(LocalDate.of(2027, 1, 1), LicenseDates.today(utc4pm),
                    "UTC 12-31 16:00 = 北京 01-01 00:00");
            Clock utc3pm = Clock.fixed(Instant.parse("2026-12-31T15:59:59Z"), ZoneOffset.UTC);
            assertEquals(LocalDate.of(2026, 12, 31), LicenseDates.today(utc3pm),
                    "UTC 15:59 北京仍是 12-31");
        });

        test("到期日当天有效，次日起过期（北京时间）", () -> {
            LocalDate expiry = LocalDate.of(2026, 12, 31);
            // 北京 12-31 当天上午（UTC 12-31 01:00）
            Clock onDay = Clock.fixed(Instant.parse("2026-12-31T01:00:00Z"), ZoneOffset.UTC);
            // 北京 01-01 凌晨（UTC 12-31 16:00）
            Clock nextDay = Clock.fixed(Instant.parse("2026-12-31T16:00:00Z"), ZoneOffset.UTC);
            assertFalse(LicenseDates.isExpired(expiry, onDay), "到期日当天不算过期");
            assertTrue(LicenseDates.isExpired(expiry, nextDay), "北京进入次日算过期");
        });

        test("宽松解析器归一的非法日期被二次校验拒绝", () ->
                assertThrows(DateTimeParseException.class,
                        () -> LicenseDates.parseDate("2026-02-30"), "02-30 必须拒绝"));

        test("Instant 文本往返与时区无关", () -> {
            Instant instant = Instant.parse("2026-12-31T16:00:00Z");
            assertEquals(instant, LicenseDates.parseInstant(LicenseDates.renderInstant(instant)),
                    "Instant 往返");
            assertEquals("2026-12-31T16:00:00Z", LicenseDates.renderInstant(instant),
                    "ISO UTC 格式");
        });
    }
}
