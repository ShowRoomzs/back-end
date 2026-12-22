package showroomz.api.common.performance.report;

import org.jsoup.nodes.Entities;

import java.util.List;
import java.util.Locale;

/**
 * 성과 보고서 차트 — 렌더러가 JS 를 끄므로 SVG 문자열을 서버에서 만든다(63 설계서 5-2). 색은 견본(파트너 v0.8 · 스튜디오 v0.9) 그대로다.
 * 모든 값은 옆 범례 · 표에 글자로도 나온다(흑백 인쇄 · 색각).
 */
public final class ReportCharts {

    public static final String NAVY = "#1A2A5E";
    public static final String BLUE = "#3B5BDB";
    public static final String MID = "#7B91E8";
    public static final String LIGHT = "#C5CFF5";
    public static final String DARK = "#3A3F4B";
    public static final String RED = "#E5484D";
    public static final String TRACK = "#E9EBF1";
    public static final String GRAY = "#C9CCD4";
    /** 상품 비중 — 앞 5개까지 고유 색, 나머지는 「그 외」 회색으로 합친다. */
    public static final List<String> SHARES = List.of(BLUE, LIGHT, NAVY, MID, DARK);
    /** 옵션 비중 막대 — 견본 05 의 순서. 한 상품의 옵션이 이웃한 파랑으로 이어진다. */
    public static final List<String> OPTION_SHARES = List.of(BLUE, MID, LIGHT, NAVY, DARK);
    private static final String INK = "#1B2230";
    private static final String MUTED = "#6B7280";
    private static final String GRID = "#E7E9EF";

    private ReportCharts() {
    }

    public record Slice(String color, long value) {
    }

    /** 도넛 — 합이 0 이면 빈 고리. */
    public static String donut(List<Slice> slices, String main, String sub) {
        double total = slices.stream().mapToLong(Slice::value).sum();
        StringBuilder svg = new StringBuilder("<svg viewBox='0 0 100 100' width='104' height='104' role='img'>");
        svg.append(ring(TRACK));
        double from = 0;
        for (Slice slice : slices) {
            if (slice.value() <= 0) {
                continue;
            }
            double share = slice.value() / total;
            svg.append(share >= 1 ? ring(slice.color()) : sector(slice.color(), from, from + share));
            from += share;
        }
        svg.append(f("<text x='50' y='%s' text-anchor='middle' font-size='%s' font-weight='800' fill='%s'>%s</text>",
                sub == null ? "54" : "51", main.length() > 6 ? "11" : "14", NAVY, esc(main)));
        if (sub != null) {
            svg.append(f("<text x='50' y='61' text-anchor='middle' font-size='7' fill='%s'>%s</text>", MUTED, esc(sub)));
        }
        return svg.append("</svg>").toString();
    }

    /** 고리 전체 — 바깥 원에서 안쪽 원을 뺀 채움. */
    private static String ring(String color) {
        return f("<path fill-rule='evenodd' fill='%s' d='M 50 3.5 A 46.5 46.5 0 1 1 50 96.5 A 46.5 46.5 0 1 1 50 3.5 Z "
                + "M 50 20.5 A 29.5 29.5 0 1 1 50 79.5 A 29.5 29.5 0 1 1 50 20.5 Z'/>", color);
    }

    /** 고리 조각 — from · to 는 12시부터 시계 방향 비율(0 ~ 1). */
    private static String sector(String color, double from, double to) {
        double a = 2 * Math.PI * from;
        double b = 2 * Math.PI * to;
        int large = to - from > 0.5 ? 1 : 0;
        return f("<path fill='%s' d='M %.3f %.3f A 46.5 46.5 0 %d 1 %.3f %.3f L %.3f %.3f A 29.5 29.5 0 %d 0 %.3f %.3f Z'/>", color,
                50 + 46.5 * Math.sin(a), 50 - 46.5 * Math.cos(a), large, 50 + 46.5 * Math.sin(b), 50 - 46.5 * Math.cos(b),
                50 + 29.5 * Math.sin(b), 50 - 29.5 * Math.cos(b), large, 50 + 29.5 * Math.sin(a), 50 - 29.5 * Math.cos(a));
    }

    /** 반원 게이지 — ratio 0 ~ 1(넘으면 1) · 값이 없으면 null. */
    public static String gauge(Double ratio, String text, String color) {
        double r = 40;
        double half = Math.PI * r;
        double length = ratio == null ? 0 : half * Math.max(0, Math.min(1, ratio));
        String arc = "M 10 50 A 40 40 0 0 1 90 50";
        return f("<svg viewBox='0 0 100 54' width='124' height='67' role='img'><path d='%s' fill='none' stroke='%s' stroke-width='10'/>"
                        + "<path d='%s' fill='none' stroke='%s' stroke-width='10' stroke-dasharray='%.3f %.3f'%s/>"
                        + "<text x='50' y='47' text-anchor='middle' font-size='13' font-weight='800' fill='%s'>%s</text></svg>",
                arc, TRACK, arc, color, length, half * 2, length <= 0 ? " stroke-opacity='0'" : "", NAVY, esc(text));
    }

    /**
     * @param views 게시물 조회 — 날짜별 기록이 없으면 null
     */
    public record DayPoint(String label, long amount, Long views) {
    }

    /** 날짜별 확정 거래액(막대 · 왼쪽 눈금) + 게시물 조회(선 · 오른쪽 눈금) — 견본 09. */
    public static String days(List<DayPoint> points) {
        int width = 660;
        int left = 44;
        int right = 616;
        int top = 24;
        int bottom = 196;
        boolean hasViews = points.stream().anyMatch(p -> p.views() != null);
        long maxAmount = points.stream().mapToLong(DayPoint::amount).max().orElse(0);
        long unit = maxAmount >= 100_000 ? 10_000 : 1;
        double amountTop = niceTop((double) maxAmount / unit);
        double viewTop = niceTop(points.stream().mapToLong(p -> p.views() == null ? 0 : p.views()).max().orElse(0));

        StringBuilder svg = new StringBuilder(f("<svg viewBox='0 0 %d 218' width='100%%' role='img'>", width));
        for (int i = 0; i <= 4; i++) {
            double y = bottom - (bottom - top) * i / 4.0;
            svg.append(f("<line x1='%d' x2='%d' y1='%.1f' y2='%.1f' stroke='%s' stroke-width='1'/>", left, right, y, y, i == 0 ? GRAY : GRID));
            svg.append(f("<text x='%d' y='%.1f' text-anchor='end' font-size='9' fill='%s'>%s</text>", left - 6, y + 3, MUTED,
                    tick(amountTop * i / 4)));
            if (hasViews) {
                svg.append(f("<text x='%d' y='%.1f' font-size='9' fill='%s'>%s</text>", right + 6, y + 3, MUTED, tick(viewTop * i / 4)));
            }
        }
        svg.append(f("<text x='%d' y='12' text-anchor='end' font-size='8.5' fill='%s'>(%s)</text>", left - 6, MUTED, unit == 1 ? "원" : "만원"));
        if (hasViews) {
            svg.append(f("<text x='%d' y='12' font-size='8.5' fill='%s'>(회)</text>", right + 6, MUTED));
        }
        double band = (double) (right - left) / Math.max(1, points.size());
        double bar = Math.min(38, band * 0.52);
        int labelEvery = (int) Math.ceil(points.size() / 12.0);
        StringBuilder line = new StringBuilder();
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < points.size(); i++) {
            DayPoint p = points.get(i);
            double x = left + band * (i + 0.5);
            double h = amountTop <= 0 ? 0 : (bottom - top) * ((double) p.amount() / unit) / amountTop;
            if (h > 0) {
                svg.append(f("<rect x='%.1f' y='%.1f' width='%.1f' height='%.1f' fill='%s'/>", x - bar / 2, bottom - h, bar, h,
                        p.amount() == maxAmount ? BLUE : LIGHT));
            }
            if (p.views() != null) {
                double y = viewTop <= 0 ? bottom : bottom - (bottom - top) * p.views() / viewTop;
                line.append(f("%s%.1f %.1f", line.isEmpty() ? "M" : " L", x, y));
                dots.append(f("<circle cx='%.1f' cy='%.1f' r='3.4' fill='#fff' stroke='%s' stroke-width='1.8'/>", x, y, DARK));
            }
            if (i % labelEvery == 0) {
                svg.append(f("<text x='%.1f' y='211' text-anchor='middle' font-size='9' fill='%s'>%s</text>", x, INK, esc(p.label())));
            }
        }
        if (!line.isEmpty()) {
            svg.append(f("<path d='%s' fill='none' stroke='%s' stroke-width='2' stroke-linejoin='round'/>", line, DARK)).append(dots);
        }
        return svg.append("</svg>").toString();
    }

    /**
     * @param total 바닥에서 시작하는 합계 막대인가 — 아니면 앞 막대에서 이어지는 증감
     */
    public record WaterfallStep(String label, long value, boolean total, String color) {
    }

    /** 폭포 — 확정 거래액에서 수익까지(견본 16). 중간 합이 음수로 내려가도 그린다. */
    public static String waterfall(List<WaterfallStep> steps) {
        double max = 0;
        double min = 0;
        double running = 0;
        for (WaterfallStep s : steps) {
            running = s.total() ? s.value() : running + s.value();
            max = Math.max(max, running);
            min = Math.min(min, running);
        }
        double span = max - min <= 0 ? 1 : max - min;
        int width = 660;
        int top = 20;
        int bottom = 156;
        double zero = bottom + (bottom - top) * min / span;
        double band = (double) width / steps.size();
        double bar = Math.min(36, band * 0.62);
        StringBuilder svg = new StringBuilder(f("<svg viewBox='0 0 %d 176' width='100%%' role='img'>", width));
        running = 0;
        for (int i = 0; i < steps.size(); i++) {
            WaterfallStep s = steps.get(i);
            double from = s.total() ? 0 : running;
            double to = s.total() ? s.value() : running + s.value();
            double yTop = zero - (bottom - top) * Math.max(from, to) / span;
            double yBottom = zero - (bottom - top) * Math.min(from, to) / span;
            double x = band * i + band / 2;
            if (i > 0) {
                double y = zero - (bottom - top) * running / span;
                svg.append(f("<line x1='%.1f' x2='%.1f' y1='%.1f' y2='%.1f' stroke='%s' stroke-width='1' stroke-dasharray='3 2'/>",
                        x - band + bar / 2, x - bar / 2, y, y, GRAY));
            }
            svg.append(f("<rect x='%.1f' y='%.1f' width='%.1f' height='%.1f' fill='%s'/>", x - bar / 2, yTop, bar,
                    Math.max(1.5, yBottom - yTop), s.color()));
            String text = (s.total() || s.value() < 0 ? "" : "+") + ReportFormats.compact(s.value());
            svg.append(f("<text x='%.1f' y='%.1f' text-anchor='middle' font-size='8.5' font-weight='700' fill='%s'>%s</text>", x,
                    yTop - 5, NAVY, esc(text)));
            svg.append(f("<text x='%.1f' y='171' text-anchor='middle' font-size='8.5' fill='%s'>%s</text>", x, MUTED, esc(s.label())));
            running = to;
        }
        svg.append(f("<line x1='0' x2='%d' y1='%.1f' y2='%.1f' stroke='%s' stroke-width='1'/>", width, zero, zero, GRAY));
        return svg.append("</svg>").toString();
    }

    /** 눈금 4칸이 깔끔하게 떨어지는 위 끝 — 값이 없으면 4. */
    static double niceTop(double max) {
        if (max <= 4) {
            return 4;
        }
        double step = max / 4;
        double pow = Math.pow(10, Math.floor(Math.log10(step)));
        for (double m : new double[]{1, 1.5, 2, 2.5, 3, 4, 5, 7.5, 10}) {
            double candidate = m * pow;
            if (candidate >= step && (candidate == Math.rint(candidate))) {
                return candidate * 4;
            }
        }
        return 40 * pow;
    }

    private static String tick(double value) {
        return "%,d".formatted(Math.round(value));
    }

    private static String esc(String value) {
        return Entities.escape(value == null ? "" : value);
    }

    private static String f(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }
}
