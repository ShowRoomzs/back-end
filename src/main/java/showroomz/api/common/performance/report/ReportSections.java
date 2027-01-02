package showroomz.api.common.performance.report;

import showroomz.api.common.performance.report.ReportDocument.Bar;
import showroomz.api.common.performance.report.ReportDocument.Block;
import showroomz.api.common.performance.report.ReportDocument.Cell;
import showroomz.api.common.performance.report.ReportDocument.Chart;
import showroomz.api.common.performance.report.ReportDocument.Column;
import showroomz.api.common.performance.report.ReportDocument.Donut;
import showroomz.api.common.performance.report.ReportDocument.FactLine;
import showroomz.api.common.performance.report.ReportDocument.Facts;
import showroomz.api.common.performance.report.ReportDocument.FlowBox;
import showroomz.api.common.performance.report.ReportDocument.Headline;
import showroomz.api.common.performance.report.ReportDocument.Kv;
import showroomz.api.common.performance.report.ReportDocument.Legend;
import showroomz.api.common.performance.report.ReportDocument.Notes;
import showroomz.api.common.performance.report.ReportDocument.PostFlow;
import showroomz.api.common.performance.report.ReportDocument.Row;
import showroomz.api.common.performance.report.ReportDocument.Section;
import showroomz.api.common.performance.report.ReportDocument.Segment;
import showroomz.api.common.performance.report.ReportDocument.Span;
import showroomz.api.common.performance.report.ReportDocument.Stack;
import showroomz.api.common.performance.report.ReportDocument.Step;
import showroomz.api.common.performance.report.ReportDocument.Table;
import showroomz.api.common.performance.report.ReportDocument.TableRow;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.performance.service.PerformanceDetailFacts;
import showroomz.domain.performance.service.PerformanceFacts;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.Percent;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

import static showroomz.api.common.performance.report.ReportFormats.NONE;
import static showroomz.api.common.performance.report.ReportFormats.compactWon;
import static showroomz.api.common.performance.report.ReportFormats.monthDay;
import static showroomz.api.common.performance.report.ReportFormats.number;
import static showroomz.api.common.performance.report.ReportFormats.percent;
import static showroomz.api.common.performance.report.ReportFormats.rate;

/** 파트너판 · 스튜디오판이 같이 쓰는 섹션(63 설계서 5-1). 숫자는 모두 {@link PerformanceDetailFacts} — 성과 상세 화면과 같은 값이다. */
public final class ReportSections {

    /** 보고서 끝 공통 고지. */
    public static final List<String> COMMON_NOTES = List.of(
            "· SHOWROOMZ가 집계한 쇼룸 안 데이터이며, 인스타그램 등 외부 채널 수치는 포함하지 않습니다.",
            "· 소비자 정보는 분포로만 제공하며, 개인을 식별할 수 있는 정보는 포함하지 않습니다. 5명 미만 연령대는 「기타」로 합산합니다.");
    static final String GENDER_NOTE = "성별 미확인 소비자는 비율 계산에서 제외";

    private ReportSections() {
    }

    /** 섹션 번호 — 넣지 않은 섹션 없이 01부터 이어진다. */
    public static final class Numbering {

        private int last;

        public String next() {
            return "%02d".formatted(++last);
        }
    }

    public static Row full(Section section) {
        return new Row(List.of(section), "", false);
    }

    public static Section section(String number, String title, String aside, Block... blocks) {
        return new Section(number, title, aside, List.of(blocks));
    }

    // ------------------------------------------------------------------ 머리 · 개요

    public static List<Kv> metas(GroupBuy groupBuy, PerformanceDetailFacts d, LocalDateTime issuedAt) {
        return List.of(new Kv("공구 번호", groupBuy.getGroupBuyNumber()),
                new Kv("정산 확정", ReportFormats.date(d.settlementConfirmedAt())),
                new Kv("발행일", ReportFormats.date(issuedAt)),
                new Kv("판매 채널", groupBuy.getCreator().getShowroomName() + " 쇼룸"));
    }

    public static String title(GroupBuy groupBuy) {
        return groupBuy.getContract().getTitle() + " 성과 보고서";
    }

    public static List<String> shortNames(PerformanceFacts f) {
        return ReportFormats.shortNames(f.products().stream().map(PerformanceFacts.ProductLine::productName).toList());
    }

    public static Section overview(String number, PerformanceDetailFacts d) {
        PerformanceFacts f = d.facts();
        List<FactLine> lines = new ArrayList<>();
        lines.add(new FactLine("판매 상품", productNames(f)));
        List<Span> prices = prices(d.products());
        if (!prices.isEmpty()) {
            lines.add(new FactLine("공구가", prices));
        }
        List<Span> terms = new ArrayList<>(List.of(Span.of("판매 리워드 "), Span.strong(rewardTerms(f))));
        if (f.fixedFeeAmount() > 0) {
            terms.add(Span.of(" · 원고료(고정 지급) "));
            terms.add(Span.strong(number(f.fixedFeeAmount()) + "원"));
        }
        lines.add(new FactLine("계약 조건", terms));
        StringBuilder progress = new StringBuilder(monthDay(f.periodEnd())).append(" 종료");
        if (d.ordersClosedAt() != null) {
            progress.append(" → ").append(monthDay(d.ordersClosedAt())).append(" 주문 완료");
        }
        if (d.settlementConfirmedAt() != null) {
            progress.append(" → ").append(monthDay(d.settlementConfirmedAt())).append(" 정산 확정");
        }
        lines.add(new FactLine("진행 경과", List.of(Span.of(progress.toString()))));
        return section(number, "공구 개요", null, new Facts(lines));
    }

    private static List<Span> productNames(PerformanceFacts f) {
        List<String> shorts = shortNames(f);
        if (shorts.size() <= 1) {
            return List.of(Span.of(shorts.isEmpty() ? NONE : shorts.get(0)));
        }
        String first = Objects.requireNonNullElse(f.products().get(0).productName(), shorts.get(0));
        int shown = Math.min(4, shorts.size());
        String names = first + " · " + String.join(" · ", shorts.subList(1, shown));
        return List.of(Span.of(names + (shorts.size() > shown ? " 외" : "") + " "), Span.muted(shorts.size() + "종"));
    }

    private static List<Span> prices(List<PerformanceDetailFacts.ProductInfo> products) {
        List<Integer> prices = products.stream().map(PerformanceDetailFacts.ProductInfo::groupBuyPrice)
                .filter(Objects::nonNull).toList();
        if (prices.isEmpty()) {
            return List.of();
        }
        int min = Collections.min(prices);
        int max = Collections.max(prices);
        String text = min == max ? (prices.size() > 1 ? "각 " : "") + number(min) + "원"
                : number(min) + "원 ~ " + number(max) + "원";
        TreeSet<Integer> discounts = new TreeSet<>(Comparator.reverseOrder());
        products.stream().map(PerformanceDetailFacts.ProductInfo::discountRate).filter(Objects::nonNull).forEach(discounts::add);
        List<Span> spans = new ArrayList<>(List.of(Span.strong(text)));
        if (!discounts.isEmpty()) {
            String rates = discounts.size() <= 3 ? String.join(" · ", discounts.stream().map(r -> r + "%").toList())
                    : discounts.last() + "% ~ " + discounts.first() + "%";
            spans.add(Span.muted(" 정가 대비 " + rates + " 할인"));
        }
        return spans;
    }

    /** 계약 조건의 판매 리워드 — %로 서명한 계약은 율, 1개당 금액으로 적은 계약은 금액. */
    private static String rewardTerms(PerformanceFacts f) {
        return f.hasRewardRate() ? rewardRates(f) : Objects.requireNonNullElse(f.unitRewardText(), NONE);
    }

    /** 1개당 금액으로 적은 계약의 산출 근거 — 「1개당 2,000원 × 274개」 · 금액이 여럿이면 「옵션별 1개당 리워드 × 확정 수량 274개」. */
    public static String unitRewardBasis(PerformanceFacts f) {
        String text = f.unitRewardText();
        return (text == null || text.contains("~") ? "옵션별 1개당 리워드 × 확정 수량 " : text + " × ")
                + number(f.orders().confirmedQuantity()) + "개";
    }

    /** 「10%」 — 상품마다 다르면 「7% ~ 12%」. */
    public static String rewardRates(PerformanceFacts f) {
        List<BigDecimal> rates = f.products().stream().map(PerformanceFacts.ProductLine::rewardRate)
                .filter(Objects::nonNull).toList();
        if (rates.isEmpty()) {
            return NONE;
        }
        BigDecimal min = Collections.min(rates);
        BigDecimal max = Collections.max(rates);
        return min.compareTo(max) == 0 ? rate(min) : rate(min) + " ~ " + rate(max);
    }

    // ------------------------------------------------------------------ 전환 · 상품 비중

    /** @param withShipped 발송 단계 — 파트너판만 */
    public static Section funnel(String number, PerformanceFacts f, boolean withShipped) {
        PerformanceFacts.Orders o = f.orders();
        long visitors = f.traffic().visitorCount();
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("쇼룸 방문", number(visitors) + "명", 88, ReportCharts.LIGHT, ReportCharts.NAVY, null, "시작"));
        steps.add(new Step("주문", number(o.orderCount()) + "건", 58, ReportCharts.MID, "#fff",
                percent(Percent.oneDecimal(o.orderCount(), visitors)), "방문 대비"));
        if (withShipped) {
            steps.add(new Step("발송", number(o.shippedCount()) + "건", 54, ReportCharts.BLUE, "#fff",
                    percent(Percent.oneDecimal(o.shippedCount(), o.orderCount())), "주문 대비"));
        }
        steps.add(new Step("구매확정", number(o.confirmedCount()) + "건", 50, ReportCharts.NAVY, "#fff",
                percent(withShipped ? Percent.oneDecimal(o.confirmedCount(), o.shippedCount())
                        : Percent.oneDecimal(o.confirmedCount(), o.orderCount())), withShipped ? "발송 대비" : "주문 대비"));
        return section(number, "전환 단계", "쇼룸 방문 → 구매확정", new ReportDocument.Steps(steps),
                new Notes(List.of("주문 %s건 = 구매확정 %s + 취소 %s + 반품 %s + 배송 예외 %s · 막대 길이는 단계 구분용(실제 비율 아님)".formatted(
                        number(o.orderCount()), number(o.confirmedCount()), number(o.cancelledCount()),
                        number(o.returnedCount()), number(o.deliveryExceptionCount())))));
    }

    public static Section productShare(String number, PerformanceFacts f) {
        List<String> names = shortNames(f);
        long total = f.orders().confirmedQuantity();
        List<Share> shares = new ArrayList<>();
        for (int i = 0; i < f.products().size(); i++) {
            shares.add(new Share(names.get(i), f.products().get(i).confirmedQuantity()));
        }
        List<Share> shown = top(shares);
        List<ReportCharts.Slice> slices = new ArrayList<>();
        List<Legend> legends = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            String color = colorOf(ReportCharts.SHARES, i);
            slices.add(new ReportCharts.Slice(color, shown.get(i).quantity()));
            legends.add(legend(color, shown.get(i), total));
        }
        return section(number, "상품별 수량 비중", null,
                new Donut(ReportCharts.donut(slices, number(total) + "개", "확정 수량"), legends, null, null, false));
    }

    private record Share(String name, long quantity) {
    }

    /** 앞 5개 + 「그 외」 — 색을 돌려쓰지 않는다. 수량이 많은 순. */
    private static List<Share> top(List<Share> shares) {
        List<Share> sorted = shares.stream().filter(s -> s.quantity() > 0)
                .sorted(Comparator.comparingLong(Share::quantity).reversed()).toList();
        int limit = ReportCharts.SHARES.size();
        if (sorted.size() <= limit) {
            return sorted;
        }
        List<Share> shown = new ArrayList<>(sorted.subList(0, limit));
        List<Share> rest = sorted.subList(limit, sorted.size());
        shown.add(new Share("그 외 " + rest.size() + "개", rest.stream().mapToLong(Share::quantity).sum()));
        return shown;
    }

    private static String colorOf(List<String> colors, int index) {
        return index < colors.size() ? colors.get(index) : ReportCharts.GRAY;
    }

    private static Legend legend(String color, Share share, long total) {
        return new Legend(color, share.name(), "%s개 · %s".formatted(number(share.quantity()),
                percent(Percent.whole(share.quantity(), total))));
    }

    /** 상품 · 옵션별 표 위의 한 문장과 비중 막대. */
    public static List<Block> optionMix(PerformanceDetailFacts d) {
        PerformanceFacts f = d.facts();
        long total = f.orders().confirmedQuantity();
        if (total <= 0) {
            return List.of();
        }
        List<String> names = shortNames(f);
        int best = 0;
        List<Share> shares = new ArrayList<>();
        for (int i = 0; i < f.products().size(); i++) {
            if (f.products().get(i).confirmedQuantity() > f.products().get(best).confirmedQuantity()) {
                best = i;
            }
            List<PerformanceDetailFacts.OptionLine> options = d.products().get(i).options();
            if (options.isEmpty()) {
                shares.add(new Share(names.get(i), f.products().get(i).confirmedQuantity()));
            }
            for (PerformanceDetailFacts.OptionLine option : options) {
                shares.add(new Share((names.size() > 1 ? names.get(i) + " " : "") + optionName(option), option.confirmedQuantity()));
            }
        }
        List<Block> blocks = new ArrayList<>();
        long bestQuantity = f.products().get(best).confirmedQuantity();
        List<Share> inside = top(d.products().get(best).options().stream()
                .map(o -> new Share(optionName(o), o.confirmedQuantity())).toList());
        String options = String.join(" · ", inside.stream().limit(3)
                .map(s -> s.name() + " " + percent(Percent.whole(s.quantity(), bestQuantity))).toList());
        List<Span> spans = new ArrayList<>();
        if (names.size() > 1) {
            spans.add(Span.of("판매 수량 %s개 중 ".formatted(number(total))));
            spans.add(Span.accent("%s %s".formatted(names.get(best), percent(Percent.whole(bestQuantity, total)))));
            if (!options.isEmpty()) {
                spans.add(Span.of(" · 그 안에서는 " + options));
            }
        } else if (!options.isEmpty()) {
            spans.add(Span.of("판매 수량 %s개 중 ".formatted(number(total))));
            spans.add(Span.accent(options));
        }
        if (!spans.isEmpty()) {
            blocks.add(new Headline(spans));
        }
        List<Share> shown = top(shares);
        if (shown.size() > 1) {
            List<Segment> segments = new ArrayList<>();
            List<Legend> legends = new ArrayList<>();
            for (int i = 0; i < shown.size(); i++) {
                String color = colorOf(ReportCharts.OPTION_SHARES, i);
                segments.add(new Segment(color, width(shown.get(i).quantity(), total)));
                legends.add(legend(color, shown.get(i), total));
            }
            blocks.add(new Stack(segments, legends));
        }
        return blocks;
    }

    public static String optionName(PerformanceDetailFacts.OptionLine option) {
        return option.name() == null || option.name().isBlank() ? "기본" : option.name();
    }

    /** 「+0원 · 상품 안 60%」. */
    public static String optionSub(PerformanceDetailFacts.OptionLine option, long productQuantity) {
        String extra = option.extraPrice() == null ? "" : (option.extraPrice() >= 0 ? "+" : "") + number(option.extraPrice()) + "원 · ";
        return extra + "상품 안 " + percent(Percent.whole(option.confirmedQuantity(), productQuantity));
    }

    // ------------------------------------------------------------------ 콘텐츠 · 일자별

    /** @param byline 게시물 카드 보조줄 앞에 붙는 쇼룸명 — 스튜디오판은 null */
    public static Section content(String number, PerformanceDetailFacts d, String byline) {
        PerformanceFacts f = d.facts();
        PerformanceFacts.PostFacts p = f.post();
        PerformanceDetailFacts.PostInfo info = d.post();
        if (p == null || info == null) {
            return section(number, "콘텐츠 성과", "쇼룸 안 지표 · 인스타그램 수치 미포함",
                    new Notes(List.of("이 공구에 연결된 게시물이 없습니다.")));
        }
        String meta = (byline == null ? "" : byline + " · ")
                + (info.publishedAt() == null ? "" : ReportFormats.dateTime(info.publishedAt()) + " 등록 · ")
                + monthDay(info.exposedFrom()) + " ~ " + monthDay(info.exposedTo()) + " 노출";
        List<FlowBox> boxes = List.of(
                new FlowBox("게시물 조회", number(p.impressionCount()) + "회",
                        "고유 %s명 · 좋아요 %s".formatted(number(p.uniqueViewerCount()), number(p.likeCount())), false),
                new FlowBox("상품 상세 이동", number(p.productViewCount()) + "회", "게시물에서 상품을 누른 횟수", false),
                new FlowBox("이어진 주문", number(p.orderCount()) + "건", "전체 주문 %s건의 %s".formatted(
                        number(f.orders().orderCount()), percent(Percent.oneDecimal(p.orderCount(), f.orders().orderCount()))), true));
        List<String> arrows = List.of(percent(Percent.oneDecimal(p.productViewCount(), p.impressionCount())),
                percent(Percent.oneDecimal(p.orderCount(), p.productViewCount())));
        List<ReportCharts.DayPoint> points = d.days().stream().map(day -> new ReportCharts.DayPoint(
                day.date().format(ReportFormats.MD) + " " + ReportFormats.weekday(day.date()), day.confirmedAmount(),
                d.postViewsAvailable() ? day.postImpressions() : null)).toList();
        List<Legend> legends = new ArrayList<>(List.of(new Legend(ReportCharts.LIGHT, "확정 거래액(주문일 기준)", null)));
        if (d.postViewsAvailable()) {
            legends.add(new Legend(ReportCharts.DARK, "게시물 조회", null));
        }
        return section(number, "콘텐츠 성과", "쇼룸 안 지표 · 인스타그램 수치 미포함",
                new PostFlow(info.title(), meta, "공구 게시물 1건", boxes, arrows), new Chart(ReportCharts.days(points), legends));
    }

    /** @param edges 첫날 · 마지막 날 비중 문장 — 파트너판만 */
    public static Section daily(String number, PerformanceDetailFacts d, boolean edges) {
        PerformanceFacts f = d.facts();
        boolean views = d.post() != null && d.postViewsAvailable();
        long total = f.orders().confirmedSalesAmount();
        List<TableRow> rows = new ArrayList<>();
        for (PerformanceDetailFacts.Day day : d.days()) {
            rows.add(new TableRow("", List.of(
                    Cell.of("%s (%s)".formatted(day.date().format(ReportFormats.MD), ReportFormats.weekday(day.date()))),
                    Cell.of(views ? number(day.postImpressions()) : NONE), Cell.of(number(day.orders())),
                    Cell.of(number(day.confirmedAmount())),
                    Cell.of(percent(Percent.oneDecimal(day.confirmedAmount(), total)), "a"),
                    Cell.of(views ? hour(day.peakViewHour()) : NONE, "m"), Cell.of(hour(day.peakOrderHour()), "m"))));
        }
        long dayViews = d.days().stream().mapToLong(PerformanceDetailFacts.Day::postImpressions).sum();
        rows.add(new TableRow("sum", List.of(Cell.of("합계"), Cell.of(views ? number(dayViews) : NONE),
                Cell.of(number(d.days().stream().mapToLong(PerformanceDetailFacts.Day::orders).sum())),
                Cell.of(number(total)), Cell.of(total > 0 ? "100%" : NONE), Cell.of(""), Cell.of(""))));
        String note = "주문 · 거래액은 주문일 기준 · 최다 = 그날 가장 많았던 1시간";
        if (edges && total > 0 && d.days().size() >= 3) {
            long both = d.days().get(0).confirmedAmount() + d.days().get(d.days().size() - 1).confirmedAmount();
            note += " · 오픈 첫날과 마지막 날 거래액이 전체의 " + percent(Percent.oneDecimal(both, total));
        }
        List<Column> columns = List.of(new Column("날짜", "l", "17%"), new Column("게시물 조회", "r", null),
                new Column("주문", "r", null), new Column("확정 거래액(원)", "r", "20%"), new Column("비중", "r", null),
                new Column("조회 최다", "c", null), new Column("주문 최다", "c", null));
        return new Section(number, "일자별 추이", "공구 기간 " + d.days().size() + "일",
                List.of(new Table(columns, rows), new Notes(List.of(note))));
    }

    private static String hour(Integer hour) {
        return hour == null ? NONE : hour + "시";
    }

    // ------------------------------------------------------------------ 소비자

    /** @param followers 쇼룸 팔로워 구매 비율 줄 — 스튜디오판은 팔로워 섹션이 따로 있어 null */
    public static Section newAndRepeat(String number, PerformanceFacts f, long repeat, String note, String followers) {
        long buyers = f.buyers().size();
        long fresh = buyers - repeat;
        return section(number, "신규 · 재구매", "구매확정 %s건".formatted(number(f.orders().confirmedCount())),
                new Donut(ReportCharts.donut(List.of(new ReportCharts.Slice(ReportCharts.BLUE, fresh),
                        new ReportCharts.Slice(ReportCharts.LIGHT, repeat)), number(buyers) + "명", "구매 소비자"),
                        List.of(new Legend(ReportCharts.BLUE, "신규", "%s명 · %s".formatted(number(fresh), percent(Percent.oneDecimal(fresh, buyers)))),
                                new Legend(ReportCharts.LIGHT, "재구매", "%s명 · %s".formatted(number(repeat), percent(Percent.oneDecimal(repeat, buyers))))),
                        followers == null ? null : "쇼룸 팔로워 구매", followers, false),
                new Notes(List.of(note)));
    }

    /** @param hidden 비공개 사유 — 공개하면 null */
    public static Section gender(String number, PerformanceFacts f, String hidden) {
        long female = f.buyers().stream().filter(b -> "FEMALE".equalsIgnoreCase(b.gender())).count();
        long male = f.buyers().stream().filter(b -> "MALE".equalsIgnoreCase(b.gender())).count();
        Long femalePercent = Percent.whole(female, female + male);
        if (hidden != null || femalePercent == null) {
            return section(number, "성별", null, new Notes(List.of(hidden != null ? hidden : "성별을 확인할 수 있는 구매 소비자가 없습니다.")));
        }
        long malePercent = 100 - femalePercent;
        boolean femaleFirst = femalePercent >= malePercent;
        Legend femaleLegend = new Legend(ReportCharts.RED, "여성", "%s명 · %d%%".formatted(number(female), femalePercent));
        Legend maleLegend = new Legend(ReportCharts.BLUE, "남성", "%s명 · %d%%".formatted(number(male), malePercent));
        ReportCharts.Slice femaleSlice = new ReportCharts.Slice(ReportCharts.RED, female);
        ReportCharts.Slice maleSlice = new ReportCharts.Slice(ReportCharts.BLUE, male);
        return section(number, "성별", null, new Donut(ReportCharts.donut(
                femaleFirst ? List.of(femaleSlice, maleSlice) : List.of(maleSlice, femaleSlice),
                (femaleFirst ? femalePercent : malePercent) + "%", femaleFirst ? "여성" : "남성"),
                femaleFirst ? List.of(femaleLegend, maleLegend) : List.of(maleLegend, femaleLegend), null, null, false),
                new Notes(List.of(GENDER_NOTE)));
    }

    /** 연령대 한 줄 — 막대 길이는 가장 많은 구간 대비. */
    public record AgeLine(String label, long female, long male, long total, String ratio) {
    }

    public static Section ages(String number, long buyers, List<AgeLine> lines, String note, String hidden) {
        String aside = "구매 소비자 %s명".formatted(number(buyers));
        if (hidden != null || lines.isEmpty()) {
            return section(number, "연령대 · 성별 분포", aside, new Notes(List.of(hidden != null ? hidden : "구매 소비자가 없습니다.")));
        }
        long max = lines.stream().mapToLong(AgeLine::total).max().orElse(1);
        List<Bar> bars = lines.stream().map(line -> new Bar(line.label(), List.of(
                new Segment(ReportCharts.RED, width(line.female(), max)), new Segment(ReportCharts.BLUE, width(line.male(), max)),
                new Segment(ReportCharts.GRAY, width(line.total() - line.female() - line.male(), max))),
                number(line.total()) + "명", line.ratio())).toList();
        List<Legend> legends = new ArrayList<>(List.of(new Legend(ReportCharts.RED, "여성", null), new Legend(ReportCharts.BLUE, "남성", null)));
        if (lines.stream().anyMatch(line -> line.total() > line.female() + line.male())) {
            legends.add(new Legend(ReportCharts.GRAY, "성별 미확인", null));
        }
        return section(number, "연령대 · 성별 분포", aside, new ReportDocument.Bars(bars, legends, note));
    }

    // ------------------------------------------------------------------ 표기

    public static String width(long value, long total) {
        BigDecimal ratio = Percent.of(Math.max(0, value), total, 2);
        return ratio == null ? "0%" : ratio.toPlainString() + "%";
    }

    public static List<Span> conversionSentence(PerformanceFacts f, String rateName, String salesName) {
        return List.of(Span.of("방문 %s명 중 %s건 구매확정, ".formatted(number(f.traffic().visitorCount()), number(f.orders().confirmedCount()))),
                Span.accent("%s %s".formatted(rateName, percent(Percent.oneDecimal(f.orders().confirmedCount(), f.traffic().visitorCount())))),
                Span.of(" · "), Span.accent("%s %s".formatted(salesName, compactWon(f.orders().confirmedSalesAmount()))));
    }

    public static String filename(GroupBuy groupBuy) {
        return "SHOWROOMZ_성과보고서_" + groupBuy.getGroupBuyNumber() + ".pdf";
    }
}
