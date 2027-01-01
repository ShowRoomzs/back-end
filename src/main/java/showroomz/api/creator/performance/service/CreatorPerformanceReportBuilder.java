package showroomz.api.creator.performance.service;

import showroomz.api.common.performance.report.PerformanceReportPdf;
import showroomz.api.common.performance.report.ReportCharts;
import showroomz.api.common.performance.report.ReportDocument;
import showroomz.api.common.performance.report.ReportDocument.Bar;
import showroomz.api.common.performance.report.ReportDocument.Bars;
import showroomz.api.common.performance.report.ReportDocument.Block;
import showroomz.api.common.performance.report.ReportDocument.Cell;
import showroomz.api.common.performance.report.ReportDocument.Column;
import showroomz.api.common.performance.report.ReportDocument.Confidential;
import showroomz.api.common.performance.report.ReportDocument.Definitions;
import showroomz.api.common.performance.report.ReportDocument.Donut;
import showroomz.api.common.performance.report.ReportDocument.Kpi;
import showroomz.api.common.performance.report.ReportDocument.Kpis;
import showroomz.api.common.performance.report.ReportDocument.Kv;
import showroomz.api.common.performance.report.ReportDocument.Legend;
import showroomz.api.common.performance.report.ReportDocument.Notes;
import showroomz.api.common.performance.report.ReportDocument.Row;
import showroomz.api.common.performance.report.ReportDocument.Section;
import showroomz.api.common.performance.report.ReportDocument.Segment;
import showroomz.api.common.performance.report.ReportDocument.Sentences;
import showroomz.api.common.performance.report.ReportDocument.Side;
import showroomz.api.common.performance.report.ReportDocument.Span;
import showroomz.api.common.performance.report.ReportDocument.Table;
import showroomz.api.common.performance.report.ReportDocument.TableRow;
import showroomz.api.common.performance.report.ReportFormats;
import showroomz.api.common.performance.report.ReportSections;
import showroomz.api.common.performance.report.ReportSections.AgeLine;
import showroomz.api.common.performance.report.ReportSections.Numbering;
import showroomz.api.creator.performance.dto.CreatorPerformanceDto;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.performance.service.PerformanceDetailFacts;
import showroomz.domain.performance.service.PerformanceFacts;
import showroomz.global.utils.Percent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static showroomz.api.common.performance.report.ReportFormats.compact;
import static showroomz.api.common.performance.report.ReportFormats.number;
import static showroomz.api.common.performance.report.ReportFormats.percent;
import static showroomz.api.common.performance.report.ReportFormats.rate;

/**
 * 스튜디오판 성과 보고서(63 성과보고서 설계서 4-2 · 견본 v0.9) — 정산 완료 공구만. 거래액 · 리워드율 · 리워드를 넣고 끝에 계약 제16조 대외비
 * 고지를 붙인다. 원가 · 취소 반품 사유 · 배송 품질 · ROAS(파트너 전용)는 넣지 않는다.
 */
final class CreatorPerformanceReportBuilder {

    static final String CONFIDENTIAL = "본 보고서에는 거래 금액과 계약 조건(1개당 리워드 · 원고료(고정 지급))이 포함되어 있습니다. 공동구매 계약 제16조(비밀유지의무)에 "
            + "따라 상대방의 동의 없이 제3자에게 공개할 수 없으며, 이 의무는 계약 종료일부터 1년간 유지됩니다.";
    static final String HIDDEN = "구매 소비자가 %d명 미만이라 분포를 공개하지 않습니다."
            .formatted(CreatorPerformanceDistribution.MINIMUM_SAMPLE_SIZE);
    private static final String DASH = "-";

    private final GroupBuy groupBuy;
    private final PerformanceDetailFacts d;
    private final PerformanceFacts f;
    private final CreatorPerformanceDto.Detail detail;
    private final Numbering no = new Numbering();

    private CreatorPerformanceReportBuilder(GroupBuy groupBuy, PerformanceDetailFacts d, CreatorPerformanceDto.Detail detail) {
        this.groupBuy = groupBuy;
        this.d = d;
        this.f = d.facts();
        this.detail = detail;
    }

    static PerformanceReportPdf.Source build(GroupBuy groupBuy, PerformanceDetailFacts d, CreatorPerformanceDto.Detail detail,
                                             LocalDateTime now) {
        return new PerformanceReportPdf.Source(new CreatorPerformanceReportBuilder(groupBuy, d, detail).document(now),
                ReportSections.filename(groupBuy));
    }

    private ReportDocument document(LocalDateTime now) {
        String hidden = detail.consumers().distribution().suppressed() ? HIDDEN : null;
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(List.of(ReportSections.overview(no.next(), d), summary()), "", false));
        rows.add(ReportSections.full(new Section(null, null, null, List.of(kpis()))));
        rows.add(new Row(List.of(ReportSections.funnel(no.next(), f, false), ReportSections.productShare(no.next(), f)), "wide", false));
        rows.add(ReportSections.full(products()));
        rows.add(ReportSections.full(ReportSections.content(no.next(), d, null)));
        rows.add(ReportSections.full(ReportSections.daily(no.next(), d, false)));
        rows.add(new Row(List.of(ReportSections.newAndRepeat(no.next(), f, detail.consumers().repeatBuyerCount(),
                "신규 = 내 쇼룸 공구 첫 구매 · 재구매 = 내 쇼룸 이전 공구에서 구매", null),
                ReportSections.gender(no.next(), f, hidden)), "", false));
        rows.add(ReportSections.full(ages(hidden)));
        rows.add(ReportSections.full(followers()));
        rows.add(ReportSections.full(reward()));
        rows.add(ReportSections.full(definitions()));
        return new ReportDocument(groupBuy.getCreator().getShowroomName(), ReportSections.title(groupBuy),
                "브랜드 %s · %s".formatted(groupBuy.getMarket().getMarketName(), ReportFormats.period(f.periodStart(), f.periodEnd())),
                ReportSections.metas(groupBuy, d, now), rows);
    }

    // ------------------------------------------------------------------ 요약 · 핵심 지표

    /** 팔로워 구매전환율 ÷ 비팔로워 구매전환율 — 소수 1자리 · 어느 쪽이든 없거나 0 이면 null. */
    private String followerMultiple() {
        CreatorPerformanceDto.Side follower = detail.followers().follower();
        CreatorPerformanceDto.Side other = detail.followers().nonFollower();
        if (follower.confirmedOrders() == 0 || other.confirmedOrders() == 0 || follower.visitors() == 0 || other.visitors() == 0) {
            return null;
        }
        return BigDecimal.valueOf(follower.confirmedOrders()).multiply(BigDecimal.valueOf(other.visitors()))
                .divide(BigDecimal.valueOf(follower.visitors()).multiply(BigDecimal.valueOf(other.confirmedOrders())), 1, RoundingMode.HALF_UP)
                .toPlainString() + "배";
    }

    private Section summary() {
        List<List<Span>> lines = new ArrayList<>();
        lines.add(ReportSections.conversionSentence(f, "구매전환율", "거래액"));
        PerformanceFacts.PostFacts p = f.post();
        if (p != null && p.impressionCount() > 0) {
            lines.add(List.of(Span.of("게시물 조회의 "), Span.accent(percent(Percent.oneDecimal(p.productViewCount(), p.impressionCount()))),
                    Span.of("가 상품 상세로 이동, "), Span.accent("이어진 주문 %s건".formatted(number(p.orderCount())))));
        }
        String multiple = followerMultiple();
        lines.add(List.of(Span.of("공구 기간 팔로워 "), Span.accent(signed(f.followers().delta()) + "명"),
                Span.of(multiple == null ? "" : ", 팔로워 구매전환율이 비팔로워의 "), Span.accent(multiple == null ? "" : multiple)));
        return ReportSections.section(no.next(), "성과 요약", null, new Sentences(lines));
    }

    private Kpis kpis() {
        PerformanceFacts.Orders o = f.orders();
        CreatorPerformanceDto.Consumers c = detail.consumers();
        long sales = detail.reward().finalRewardAmount();
        PerformanceFacts.PostFacts p = f.post();
        return new Kpis(List.of(
                new Kpi("확정 거래액", number(o.confirmedSalesAmount()), "원",
                        "구매확정 %s건 · %s개".formatted(number(o.confirmedCount()), number(o.confirmedQuantity())), true),
                rateKpi("구매전환율", detail.kpi().conversionRate().value(),
                        "구매확정 ÷ 쇼룸 방문 %s명".formatted(number(f.traffic().visitorCount()))),
                rateKpi("재구매율", detail.kpi().repeatRate().value(),
                        "구매 소비자 %s명 중 %s명".formatted(number(c.buyerCount()), number(c.repeatBuyerCount()))),
                new Kpi("리워드 합계", number(sales + f.fixedFeeAmount()), "원",
                        "판매 %s + 고정 %s".formatted(number(sales), number(f.fixedFeeAmount())), true),
                p == null ? new Kpi("게시물 조회", DASH, null, "연결된 게시물 없음", false)
                        : new Kpi("게시물 조회", number(p.impressionCount()), "회", "고유 조회 %s명".formatted(number(p.uniqueViewerCount())), false),
                followerDelta(),
                rateKpi("구매 소비자 중 팔로워", c.followerBuyerRate(), "결제 시점 팔로워 기준"),
                new Kpi("쇼룸 방문", number(f.traffic().visitorCount()), "명", "공구 기간 고유 방문자", false)), 4);
    }

    private Kpi followerDelta() {
        return new Kpi("팔로워 증감", signed(f.followers().delta()), "명",
                "종료 시점 %s명".formatted(number(f.followers().countAtEnd())), true);
    }

    private static Kpi rateKpi(String label, Double value, String basis) {
        return new Kpi(label, value == null ? DASH : value.toString(), value == null ? null : "%", basis, false);
    }

    private static String signed(long value) {
        return (value > 0 ? "+" : "") + number(value);
    }

    // ------------------------------------------------------------------ 상품 · 옵션

    private Section products() {
        long all = f.orders().confirmedQuantity();
        List<TableRow> rows = new ArrayList<>();
        for (int i = 0; i < f.products().size(); i++) {
            PerformanceFacts.ProductLine p = f.products().get(i);
            List<PerformanceDetailFacts.OptionLine> options = d.products().get(i).options();
            rows.add(new TableRow("", List.of(new Cell(p.productName(), options.isEmpty() ? "옵션 없음" : null, "b"),
                    Cell.of(number(p.detailViewCount())), Cell.of(number(p.orderCount())), Cell.of(number(p.confirmedQuantity()) + "개", "b"),
                    Cell.of(percent(Percent.whole(p.confirmedQuantity(), all)), "a"), Cell.of(number(p.confirmedAmount()), "b"))));
            for (PerformanceDetailFacts.OptionLine o : options) {
                rows.add(new TableRow("opt", List.of(
                        new Cell("└ " + ReportSections.optionName(o), ReportSections.optionSub(o, p.confirmedQuantity()), ""),
                        Cell.of(DASH, "m"), Cell.of(number(o.orderCount())), Cell.of(number(o.confirmedQuantity()) + "개"),
                        Cell.of(percent(Percent.whole(o.confirmedQuantity(), all))), Cell.of(number(o.confirmedAmount())))));
            }
        }
        long views = f.products().stream().mapToLong(PerformanceFacts.ProductLine::detailViewCount).sum();
        rows.add(new TableRow("sum", List.of(Cell.of("합계"), Cell.of(number(views)), Cell.of(number(f.orders().orderCount())),
                Cell.of(number(all) + "개"), Cell.of(all > 0 ? "100%" : DASH), Cell.of(number(f.orders().confirmedSalesAmount())))));
        List<Column> columns = List.of(new Column("상품 · 옵션", "l", "36%"), new Column("상세 조회", "r", null),
                new Column("주문", "r", null), new Column("확정 수량", "r", null), new Column("수량 비중", "r", null),
                new Column("확정 거래액(원)", "r", null));
        List<Block> blocks = new ArrayList<>(ReportSections.optionMix(d));
        blocks.add(new Table(columns, rows));
        blocks.add(new Notes(List.of(("조회는 상품 단위로만 집계(옵션 줄 -) · 주문 합계는 중복 제외 · 수량 비중 = 전체 %s개 대비 · "
                + "상품 안 = 그 상품 확정 수량 대비").formatted(number(all)))));
        return new Section(no.next(), "상품 · 옵션별 성과", "확정 기준", blocks);
    }

    // ------------------------------------------------------------------ 소비자 · 팔로워

    private Section ages(String hidden) {
        CreatorPerformanceDto.Distribution distribution = detail.consumers().distribution();
        long sample = distribution.sampleSize();
        List<AgeLine> lines = new ArrayList<>();
        CreatorPerformanceDto.AgeGroup most = null;
        for (CreatorPerformanceDto.AgeGroup g : distribution.ageGroups()) {
            // 응답은 전체 대비 % 라 인원으로 되돌린다 — 막대 길이에만 쓴다
            lines.add(new AgeLine(g.label(), Math.round(g.female() * sample / 100), Math.round(g.male() * sample / 100), g.count(),
                    percent(g.total())));
            boolean named = !CreatorPerformanceDistribution.OTHER_LABEL.equals(g.label()) && !"미확인".equals(g.label());
            if (named && (most == null || g.count() > most.count())) {
                most = g;
            }
        }
        String note = (most == null ? "" : "%s가 %s로 가장 많음 · ".formatted(most.label(), percent(most.total())))
                + "구매 소비자 %d명 미만이면 분포 비공개".formatted(distribution.minimumSampleSize());
        return ReportSections.ages(no.next(), f.buyers().size(), lines, note, hidden);
    }

    private Section followers() {
        CreatorPerformanceDto.Side a = detail.followers().follower();
        CreatorPerformanceDto.Side b = detail.followers().nonFollower();
        Table table = new Table(List.of(new Column("구분", "l", "28%"), new Column("쇼룸 방문", "r", null),
                new Column("주문", "r", null), new Column("구매전환율", "r", null)), List.of(side("팔로워", a), side("비팔로워", b)));
        double max = Math.max(value(a.conversionRate()), value(b.conversionRate()));
        Bars bars = new Bars(List.of(bar("팔로워", a, max, ReportCharts.BLUE), bar("비팔로워", b, max, ReportCharts.LIGHT)), List.of(), null);
        Kpi share = rateKpi("구매 소비자 중 팔로워", detail.consumers().followerBuyerRate(), "결제 시점 팔로워 기준");
        String multiple = followerMultiple();
        return ReportSections.section(no.next(), "팔로워", multiple == null ? null : "팔로워 구매전환율 = 비팔로워의 " + multiple,
                new Side(List.of(table, new Notes(List.of("")), bars), List.of(new Kpis(List.of(
                        new Kpi("공구 기간 팔로워 증감", signed(f.followers().delta()), "명", "종료 시점 %s명".formatted(
                                number(f.followers().countAtEnd())), true), share), 1))));
    }

    private static TableRow side(String label, CreatorPerformanceDto.Side s) {
        return new TableRow("", List.of(Cell.of(label, "b"), Cell.of(number(s.visitors()) + "명"), Cell.of(number(s.orders()) + "건"),
                Cell.of(percent(s.conversionRate()), "a")));
    }

    private static Bar bar(String label, CreatorPerformanceDto.Side s, double max, String color) {
        double width = max <= 0 ? 0 : value(s.conversionRate()) / max * 100;
        return new Bar(label, List.of(new Segment(color, "%.1f%%".formatted(width))), percent(s.conversionRate()), null);
    }

    private static double value(Double rate) {
        return rate == null ? 0 : rate;
    }

    // ------------------------------------------------------------------ 리워드 · 정의

    private Section reward() {
        CreatorPerformanceDto.Reward r = detail.reward();
        long finalReward = r.finalRewardAmount();
        long total = finalReward + f.fixedFeeAmount();
        boolean byRate = f.hasRewardRate();
        List<TableRow> rows = byRate ? rateRows() : unitRewardRows();
        long byProduct = f.products().stream().mapToLong(PerformanceFacts.ProductLine::rewardAmount).sum();
        if (finalReward != byProduct) {
            rows.add(new TableRow("", List.of(new Cell("정산 조정", "합의 반영", ""), Cell.of(""), Cell.of(""),
                    Cell.of(signed(finalReward - byProduct)))));
        }
        rows.add(new TableRow("sum", List.of(Cell.of("판매 리워드 소계"),
                Cell.of(byRate ? number(f.orders().confirmedSalesAmount()) : number(f.orders().confirmedQuantity()) + "개"),
                Cell.of(""), Cell.of(number(finalReward)))));
        rows.add(new TableRow("", List.of(new Cell("원고료(고정 지급)", f.fixedFeeAmount() > 0 ? "브랜드 직접 지급" : "계약에 없음", ""),
                Cell.of(""), Cell.of(""), Cell.of(number(f.fixedFeeAmount())))));
        rows.add(new TableRow("hi", List.of(Cell.of("리워드 합계(세전)"), Cell.of(""), Cell.of(""), Cell.of(number(total)))));
        Table table = new Table(List.of(new Column("항목", "l", "42%"), new Column(byRate ? "확정 거래액" : "확정 수량", "r", null),
                new Column(byRate ? "리워드율" : "1개당 리워드", "r", null), new Column("리워드(원)", "r", null)), rows);
        Long salesPercent = Percent.whole(finalReward, total);
        Donut donut = new Donut(ReportCharts.donut(List.of(new ReportCharts.Slice(ReportCharts.BLUE, finalReward),
                new ReportCharts.Slice(ReportCharts.NAVY, f.fixedFeeAmount())), compact(total), "리워드 합계"),
                List.of(new Legend(ReportCharts.BLUE, "판매", percent(salesPercent)),
                        new Legend(ReportCharts.NAVY, "고정", percent(salesPercent == null ? null : 100 - salesPercent))), null, null, true);
        return ReportSections.section(no.next(), "리워드", "세전 · 계약 기준", new Side(List.of(table, new Notes(List.of(
                "세전 · 계약 기준 금액. 원천징수 등을 반영한 실지급액은 쇼룸 스튜디오 정산 관리에서 확인"))), List.of(donut)));
    }

    /** %로 서명한 계약 — 상품마다 거래액 × 율. */
    private List<TableRow> rateRows() {
        List<TableRow> rows = new ArrayList<>();
        for (PerformanceFacts.ProductLine p : f.products()) {
            rows.add(new TableRow("", List.of(Cell.of(p.productName()), Cell.of(number(p.confirmedAmount())),
                    Cell.of(rate(p.rewardRate())), Cell.of(number(p.rewardAmount())))));
        }
        return rows;
    }

    /** 1개당 금액으로 적은 계약 — 상품마다 수량 × 금액. 옵션마다 금액이 다른 상품은 옵션마다 한 줄이다. */
    private List<TableRow> unitRewardRows() {
        List<TableRow> rows = new ArrayList<>();
        for (int i = 0; i < f.products().size(); i++) {
            PerformanceFacts.ProductLine p = f.products().get(i);
            List<PerformanceDetailFacts.OptionLine> options = d.products().get(i).options();
            if (p.unitReward() != null || options.isEmpty()) {
                rows.add(unitRewardRow(Cell.of(p.productName()), p.confirmedQuantity(), p.unitReward(), p.rewardAmount()));
                continue;
            }
            for (PerformanceDetailFacts.OptionLine o : options) {
                rows.add(unitRewardRow(new Cell(p.productName(), o.name(), ""), o.confirmedQuantity(), o.unitReward(), o.rewardAmount()));
            }
        }
        return rows;
    }

    private static TableRow unitRewardRow(Cell name, long quantity, Long unitReward, long amount) {
        return new TableRow("", List.of(name, Cell.of(number(quantity) + "개"),
                Cell.of(unitReward == null ? DASH : number(unitReward) + "원"), Cell.of(number(amount))));
    }

    private Section definitions() {
        return ReportSections.section(no.next(), "지표 정의", null, new Definitions(List.of(
                new Kv("확정 거래액", "구매확정된 주문의 결제 금액 합계(취소 · 반품 · 배송 예외 제외)"),
                new Kv("구매전환율", "구매확정 건수 ÷ 쇼룸 고유 방문자 수"),
                new Kv("재구매율", "구매 소비자 중 이 공구 시작 전 같은 쇼룸의 다른 공구에서 구매확정한 소비자의 비율"),
                new Kv("게시물 → 주문", "공구 게시물에서 상품 상세로 이동한 뒤 발생한 주문. 게시물을 거치지 않은 주문은 포함하지 않음"),
                new Kv("판매 리워드", f.hasRewardRate() ? "상품별 확정 거래액 × 상품별 리워드율의 합계"
                        : "상품(옵션)별 1개당 리워드 × 확정 수량의 합계"),
                new Kv("팔로워 판정", "첫 방문 · 결제 시점에 내 쇼룸을 팔로우하고 있었는지 기준"))),
                new Notes(ReportSections.COMMON_NOTES), new Confidential(CONFIDENTIAL));
    }
}
