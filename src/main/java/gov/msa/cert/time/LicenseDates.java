package gov.msa.cert.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;

/**
 * 证照日期领域的唯一入口。
 *
 * <p>修复要点：
 * <ul>
 *   <li>年份一律使用日历年 pattern 小写 {@code yyyy}（year-of-era），
 *       绝不再使用周年 pattern 大写 {@code YYYY}（week-based-year）。</li>
 *   <li>格式化器固定 {@link Locale#ROOT}，结果与服务器默认 Locale 完全无关。</li>
 *   <li>所有"今天/到期判断"固定在 {@code Asia/Shanghai} 时区下取日期，
 *       不依赖 JVM 默认时区，避免 UTC 跨日边界误判。</li>
 *   <li>解析采用 STRICT 模式，非法日期直接拒绝，不做静默容错。</li>
 * </ul>
 */
public final class LicenseDates {

    /** 海事证照业务法定时区：北京时间。 */
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 固定 Locale，格式化结果不随服务器地区设置漂移。 */
    public static final Locale FIXED_LOCALE = Locale.ROOT;

    /** 证照日期统一文本格式：日历年-月-日。 */
    public static final String DATE_PATTERN = "yyyy-MM-dd";

    /**
     * 日期格式化器。
     * 注意是小写 yyyy（日历年），不是旧代码里的大写 YYYY（周年）。
     * 解析时不使用 STRICT：pattern 中没有 era 字段，STRICT 模式无法把
     * YearOfEra 还原成 LocalDate；非法日期的严格拒绝由 {@link #parseDate} 显式保证。
     */
    public static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern(DATE_PATTERN)
                    .withLocale(FIXED_LOCALE)
                    .withResolverStyle(ResolverStyle.SMART);

    /** 时间戳使用 ISO-8601 UTC 表达（如 2026-12-31T16:00:00Z），本身与时区、地区无关。 */
    public static final DateTimeFormatter INSTANT_FORMATTER = DateTimeFormatter.ISO_INSTANT;

    private LicenseDates() {
    }

    /** 把日期渲染为证照文本（日历年，不受 Locale 影响）。 */
    public static String render(LocalDate date) {
        if (date == null) {
            throw new IllegalArgumentException("date 不能为 null");
        }
        return DATE_FORMATTER.format(date);
    }

    /**
     * 解析证照文本日期。
     *
     * <p>SMART 解析器会把 2 月 30 日这类非法日期静默归一到月末，因此解析后
     * 必须重新渲染比对，确保输入与真实日历日期逐字符一致，杜绝宽松容错。
     */
    public static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) {
            throw new DateTimeParseException("日期文本为空", text == null ? "" : text, 0);
        }
        LocalDate parsed;
        try {
            parsed = LocalDate.parse(text, DATE_FORMATTER);
        } catch (DateTimeParseException e) {
            throw e;
        }
        if (!render(parsed).equals(text)) {
            throw new DateTimeParseException("非法或非规范化日历日期: " + text, text, 0);
        }
        return parsed;
    }

    public static String renderInstant(Instant instant) {
        if (instant == null) {
            throw new IllegalArgumentException("instant 不能为 null");
        }
        return INSTANT_FORMATTER.format(instant);
    }

    public static Instant parseInstant(String text) {
        if (text == null || text.isBlank()) {
            throw new DateTimeParseException("时间戳文本为空", text == null ? "" : text, 0);
        }
        return INSTANT_FORMATTER.parse(text, Instant::from);
    }

    /**
     * 到期日规则：自签发日起 N 个完整年度的最后一天
     * （即 issueDate + N 年 - 1 天）。
     *
     * <p>例：2026-03-01 签发、有效期 5 年 → 2031-02-28 到期。
     * 闰年 2 月 29 日签发时，{@link LocalDate#plusYears(long)} 会归一到 2 月 28 日，
     * 再减 1 天，结果确定且可复现。
     */
    public static LocalDate expiryDate(LocalDate issueDate, int validityYears) {
        if (issueDate == null) {
            throw new IllegalArgumentException("issueDate 不能为 null");
        }
        if (validityYears <= 0) {
            throw new IllegalArgumentException("validityYears 必须为正整数: " + validityYears);
        }
        return issueDate.plusYears(validityYears).minusDays(1);
    }

    /**
     * 在固定业务时区（Asia/Shanghai）下取"今天"。
     * 即使调用方传入的是 UTC Clock，也按北京时间落日期，杜绝跨日边界误判。
     */
    public static LocalDate today(Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("clock 不能为 null");
        }
        return clock.instant().atZone(ZONE).toLocalDate();
    }

    /**
     * 是否已经过期：到期日当天仍有效（有效期含到期日），次日零点起算过期。
     * 判断基准是北京时间的日期。
     */
    public static boolean isExpired(LocalDate expiryDate, Clock clock) {
        return today(clock).isAfter(expiryDate);
    }

    /** 某日期在业务时区下的零点（用于展示/审计的绝对时刻）。 */
    public static Instant startOfDayInstant(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant();
    }
}
