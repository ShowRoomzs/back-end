package showroomz.api.common.performance.report;

import showroomz.global.utils.KstDates;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/** 성과 보고서 숫자 · 날짜 · 이름 표기(63 설계서 5-3). 날짜는 KST. */
public final class ReportFormats {

    static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy.MM.dd");
    static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");
    private static final DateTimeFormatter YMD_HM = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm");
    private static final String[] WEEKDAYS = {"월", "화", "수", "목", "금", "토", "일"};
    static final String NONE = "-";

    private ReportFormats() {
    }

    public static String number(long value) {
        return value < 0 ? "−%,d".formatted(-value) : "%,d".formatted(value);
    }

    /** 「548만」 · 「94.8만」 · 「1.2억」 — 1만 미만은 숫자 그대로. */
    public static String compact(long value) {
        long abs = Math.abs(value);
        String sign = value < 0 ? "-" : "";
        if (abs >= 100_000_000) {
            return sign + oneDecimal(abs, 100_000_000) + "억";
        }
        return abs >= 10_000 ? sign + oneDecimal(abs, 10_000) + "만" : sign + "%,d".formatted(abs);
    }

    /** 「548만원」. */
    public static String compactWon(long value) {
        return compact(value) + "원";
    }

    private static String oneDecimal(long value, long unit) {
        BigDecimal v = BigDecimal.valueOf(value).divide(BigDecimal.valueOf(unit), 1, RoundingMode.HALF_UP);
        return v.stripTrailingZeros().scale() <= 0 ? "%,d".formatted(v.longValue()) : "%,.1f".formatted(v);
    }

    public static String percent(Number value) {
        return value == null ? NONE : (value instanceof BigDecimal b ? b.toPlainString() : value.toString()) + "%";
    }

    /** 율 — 10.0 → 「10%」 · 7.5 → 「7.5%」. */
    public static String rate(BigDecimal value) {
        return value == null ? NONE : value.stripTrailingZeros().toPlainString() + "%";
    }

    public static String date(LocalDateTime serverTime) {
        return serverTime == null ? NONE : KstDates.toKst(serverTime).format(YMD);
    }

    public static String monthDay(LocalDateTime serverTime) {
        return KstDates.toKst(serverTime).format(MD);
    }

    public static String dateTime(LocalDateTime serverTime) {
        return KstDates.toKst(serverTime).format(YMD_HM);
    }

    public static String weekday(LocalDate date) {
        return WEEKDAYS[date.getDayOfWeek().getValue() - 1];
    }

    /** 「2026.08.01 ~ 08.07 (7일)」 — 해가 바뀌면 뒤에도 연도를 쓴다. */
    public static String period(LocalDateTime from, LocalDateTime to) {
        LocalDate first = KstDates.toKstDate(from);
        LocalDate last = KstDates.toKstDate(to);
        return first.format(YMD) + " ~ " + last.format(first.getYear() == last.getYear() ? MD : YMD)
                + " (" + (ChronoUnit.DAYS.between(first, last) + 1) + "일)";
    }

    /** 이름들에서 앞에 똑같이 붙은 낱말을 뗀다 — 「데일리 선크림 50ml · 데일리 선크림 리필」 → 「50ml · 리필」. 뗄 수 없으면 그대로. */
    public static List<String> shortNames(List<String> names) {
        List<String> safe = names.stream().map(n -> n == null || n.isBlank() ? "상품" : n.strip()).toList();
        if (safe.size() < 2) {
            return safe;
        }
        List<String[]> words = safe.stream().map(n -> n.split("\\s+")).toList();
        int common = 0;
        int shortest = words.stream().mapToInt(w -> w.length).min().orElse(0);
        while (common < shortest - 1) {
            int at = common;
            String word = words.get(0)[at];
            if (!words.stream().allMatch(w -> Objects.equals(w[at], word))) {
                break;
            }
            common++;
        }
        int skip = common;
        return words.stream().map(w -> String.join(" ", java.util.Arrays.copyOfRange(w, skip, w.length))).toList();
    }
}
