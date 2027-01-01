package showroomz.api.seller.performance.service;

import showroomz.api.common.performance.report.PerformanceReportPdf;
import showroomz.api.common.performance.report.ReportCharts;
import showroomz.api.common.performance.report.ReportCharts.WaterfallStep;
import showroomz.api.common.performance.report.ReportDocument;
import showroomz.api.common.performance.report.ReportDocument.Bar;
import showroomz.api.common.performance.report.ReportDocument.Bars;
import showroomz.api.common.performance.report.ReportDocument.Block;
import showroomz.api.common.performance.report.ReportDocument.Cell;
import showroomz.api.common.performance.report.ReportDocument.Chart;
import showroomz.api.common.performance.report.ReportDocument.Column;
import showroomz.api.common.performance.report.ReportDocument.Definitions;
import showroomz.api.common.performance.report.ReportDocument.Donut;
import showroomz.api.common.performance.report.ReportDocument.Gauge;
import showroomz.api.common.performance.report.ReportDocument.Gauges;
import showroomz.api.common.performance.report.ReportDocument.Headline;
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
import showroomz.api.common.performance.report.ReportSections;
import showroomz.api.common.performance.report.ReportSections.AgeLine;
import showroomz.api.common.performance.report.ReportSections.Numbering;
import showroomz.api.seller.performance.dto.SellerPerformanceDto;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.performance.service.PerformanceDetailFacts;
import showroomz.domain.performance.service.PerformanceFacts;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.global.utils.Percent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static showroomz.api.common.performance.report.ReportFormats.compact;
import static showroomz.api.common.performance.report.ReportFormats.compactWon;
import static showroomz.api.common.performance.report.ReportFormats.number;
import static showroomz.api.common.performance.report.ReportFormats.percent;
import static showroomz.api.common.performance.report.ReportFormats.period;
import static showroomz.api.common.performance.report.ReportFormats.rate;

/**
 * 파트너판 성과 보고서(63 성과보고서 설계서 4-1 · 견본 v0.8) — 정산 완료 공구만. 숫자는 성과 상세 응답({@link SellerPerformanceDto.Detail})과
 * 같은 재료에서 나온다. 수익성은 받을 때 고른 경우에만 새 쪽으로 넣는다.
 */
final class SellerPerformanceReportBuilder {

    private static final String DASH = "-";

    private final GroupBuy groupBuy;
    private final PerformanceDetailFacts d;
    private final PerformanceFacts f;
    private final SellerPerformanceDto.Detail detail;
    private final Numbering no = new Numbering();

    private SellerPerformanceReportBuilder(GroupBuy groupBuy, PerformanceDetailFacts d, SellerPerformanceDto.Detail detail) {
        this.groupBuy = groupBuy;
        this.d = d;
        this.f = d.facts();
        this.detail = detail;
    }

    static PerformanceReportPdf.Source build(GroupBuy groupBuy, PerformanceDetailFacts d, SellerPerformanceDto.Detail detail,
                                             boolean profitability, LocalDateTime now) {
        return new PerformanceReportPdf.Source(new SellerPerformanceReportBuilder(groupBuy, d, detail).document(profitability, now),
                ReportSections.filename(groupBuy));
    }

    private ReportDocument document(boolean profitability, LocalDateTime now) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(List.of(ReportSections.overview(no.next(), d), summary()), "", false));
        rows.add(ReportSections.full(new Section(null, null, null, List.of(kpis()))));
        rows.add(new Row(List.of(ReportSections.funnel(no.next(), f, true), ReportSections.productShare(no.next(), f)), "wide", false));
        rows.add(ReportSections.full(products()));
        rows.add(new Row(List.of(reasons("취소 사유", detail.breakdown().cancel(), ReportCharts.BLUE, "취소가 없었습니다."),
                reasons("반품 사유", detail.breakdown().returned(), ReportCharts.DARK, "반품이 없었습니다.")), "", false));
        rows.add(ReportSections.full(operations()));
        rows.add(ReportSections.full(ReportSections.content(no.next(), d, groupBuy.getCreator().getShowroomName())));
        rows.add(ReportSections.full(ReportSections.daily(no.next(), d, true)));
        rows.add(new Row(List.of(ReportSections.newAndRepeat(no.next(), f, SellerPerformanceMoney.repeatCount(f),
                "신규 = 이 브랜드 첫 구매 · 재구매 = 이 브랜드 이전 공구에서 구매",
                f.buyers().isEmpty() ? DASH : "%s명 · %s".formatted(number(detail.consumers().followerBuyerCount()),
                        percent(detail.consumers().followerShare().value()))),
                ReportSections.gender(no.next(), f, null)), "", false));
        rows.add(ReportSections.full(ages()));
        rows.add(ReportSections.full(spend()));
        rows.add(ReportSections.full(definitions()));
        if (profitability) {
            rows.add(new Row(List.of(profit()), "", true));
        }
        return new ReportDocument(groupBuy.getMarket().getMarketName(), ReportSections.title(groupBuy),
                "인플루언서 %s · %s".formatted(groupBuy.getCreator().getShowroomName(),
                        period(f.periodStart(), f.periodEnd())),
                ReportSections.metas(groupBuy, d, now), rows);
    }

    // ------------------------------------------------------------------ 요약 · 핵심 지표

    private long spendAmount() {
        return SellerPerformanceMoney.spendOf(f, f.settlement().getRewardAmount());
    }

    /** 집행비 1원당 거래액 — 소수 1자리 · 집행비 0 이면 null. */
    private String perWon() {
        long spend = spendAmount();
        return spend <= 0 ? null : BigDecimal.valueOf(f.orders().confirmedSalesAmount())
                .divide(BigDecimal.valueOf(spend), 1, RoundingMode.HALF_UP).toPlainString() + "원";
    }

    private Section summary() {
        long buyers = f.buyers().size();
        long fresh = buyers - SellerPerformanceMoney.repeatCount(f);
        Long acquisition = detail.consumers().acquisitionCost().value();
        List<List<Span>> lines = new ArrayList<>();
        lines.add(ReportSections.conversionSentence(f, "전환율", "확정 거래액"));
        lines.add(perWon() == null ? List.of(Span.of("원고료(고정 지급)와 판매 리워드가 모두 0원이라 ROAS는 계산하지 않음"))
                : List.of(Span.of("총 비용 %s으로 ".formatted(compactWon(spendAmount()))),
                        Span.accent("ROAS " + percent(detail.kpi().roas().value())), Span.of(", 비용 1원당 거래액 " + perWon())));
        lines.add(List.of(Span.of("구매 소비자 %s명 중 ".formatted(number(buyers))),
                Span.accent("신규 %s명(%s)".formatted(number(fresh), percent(Percent.oneDecimal(fresh, buyers)))),
                Span.of(acquisition == null ? "" : ", 획득 단가 " + number(acquisition) + "원")));
        return ReportSections.section(no.next(), "성과 요약", null, new Sentences(lines));
    }

    private Kpis kpis() {
        PerformanceFacts.Orders o = f.orders();
        SellerPerformanceDto.Kpi k = detail.kpi();
        long buyers = f.buyers().size();
        long repeat = SellerPerformanceMoney.repeatCount(f);
        Long acquisition = detail.consumers().acquisitionCost().value();
        return new Kpis(List.of(
                new Kpi("확정 거래액", number(o.confirmedSalesAmount()), "원",
                        "구매확정 %s건 · %s개".formatted(number(o.confirmedCount()), number(o.confirmedQuantity())), true),
                new Kpi("쇼룸 방문", number(f.traffic().visitorCount()), "명", "공구 기간 고유 방문자", false),
                kpi("전환율", k.conversionRate().value(), "%", "구매확정 ÷ 쇼룸 방문", false),
                kpi("ROAS", k.roas().value(), "%", "거래액 ÷ 총 비용 %s원".formatted(number(spendAmount())), true),
                kpi("구매확정률", k.confirmRate().value(), "%",
                        "구매확정 %s ÷ 주문 %s".formatted(number(o.confirmedCount()), number(o.orderCount())), false),
                kpi("AOV", k.aov().value(), "원", "확정 거래액 ÷ 구매확정", false),
                kpi("재구매율", k.repurchaseRate().value(), "%",
                        "구매 소비자 %s명 중 %s명".formatted(number(buyers), number(repeat)), false),
                kpi("신규 고객 획득 단가", acquisition, "원", "총 비용 ÷ 신규 %s명".formatted(number(buyers - repeat)), false)), 4);
    }

    private static Kpi kpi(String label, Number value, String unit, String basis, boolean accent) {
        if (value == null) {
            return new Kpi(label, DASH, null, basis, false);
        }
        return new Kpi(label, value instanceof Long l ? number(l) : value.toString(), unit, basis, accent);
    }

    // ------------------------------------------------------------------ 상품 · 옵션

    private Section products() {
        long all = f.orders().confirmedQuantity();
        List<TableRow> rows = new ArrayList<>();
        for (int i = 0; i < f.products().size(); i++) {
            PerformanceFacts.ProductLine p = f.products().get(i);
            List<PerformanceDetailFacts.OptionLine> options = d.products().get(i).options();
            rows.add(new TableRow("", List.of(new Cell(p.productName(), options.isEmpty() ? "옵션 없음" : null, "b"),
                    Cell.of(number(p.detailViewCount())), Cell.of(number(p.detailViewerCount())), Cell.of(number(p.orderCount())),
                    Cell.of(percent(Percent.oneDecimal(p.orderCount(), p.detailViewerCount()))),
                    Cell.of(number(p.confirmedQuantity()) + "개", "b"), Cell.of(percent(Percent.whole(p.confirmedQuantity(), all)), "a"),
                    Cell.of(number(p.confirmedAmount()), "b"), Cell.of(percent(Percent.oneDecimal(p.returnedQuantity(), p.confirmedQuantity()))))));
            for (PerformanceDetailFacts.OptionLine o : options) {
                rows.add(new TableRow("opt", List.of(
                        new Cell("└ " + ReportSections.optionName(o), ReportSections.optionSub(o, p.confirmedQuantity()), ""),
                        Cell.of(DASH, "m"), Cell.of(DASH, "m"), Cell.of(number(o.orderCount())), Cell.of(DASH, "m"),
                        Cell.of(number(o.confirmedQuantity()) + "개"), Cell.of(percent(Percent.whole(o.confirmedQuantity(), all))),
                        Cell.of(number(o.confirmedAmount())), Cell.of(percent(Percent.oneDecimal(o.returnedQuantity(), o.confirmedQuantity()))))));
            }
        }
        long views = f.products().stream().mapToLong(PerformanceFacts.ProductLine::detailViewCount).sum();
        long returned = f.products().stream().mapToLong(PerformanceFacts.ProductLine::returnedQuantity).sum();
        long viewers = f.traffic().productViewerCount();
        rows.add(new TableRow("sum", List.of(Cell.of("합계"), Cell.of(number(views)), Cell.of(number(viewers)),
                Cell.of(number(f.orders().orderCount())), Cell.of(percent(Percent.oneDecimal(f.orders().orderCount(), viewers))),
                Cell.of(number(all) + "개"), Cell.of(all > 0 ? "100%" : DASH), Cell.of(number(f.orders().confirmedSalesAmount())),
                Cell.of(percent(Percent.oneDecimal(returned, all))))));
        List<Column> columns = List.of(new Column("상품 · 옵션", "l", "29%"), new Column("상세 조회", "r", null),
                new Column("조회자", "r", null), new Column("주문", "r", null), new Column("전환율", "r", null),
                new Column("확정 수량", "r", null), new Column("수량 비중", "r", null), new Column("확정 거래액", "r", null),
                new Column("반품률", "r", null));
        List<Block> blocks = new ArrayList<>(ReportSections.optionMix(d));
        blocks.add(new Table(columns, rows));
        blocks.add(new Notes(List.of(("금액 단위 원 · 전환율 = 조회자 대비 주문 · 조회자 · 주문 합계는 중복 제외 · 반품률 = 확정 수량 대비 · "
                + "조회는 상품 단위로만 집계(옵션 줄 -) · 수량 비중 = 전체 %s개 대비").formatted(number(all)))));
        return new Section(no.next(), "상품 · 옵션별 성과", "확정 기준", blocks);
    }

    // ------------------------------------------------------------------ 취소 · 반품 · 운영

    private Section reasons(String title, SellerPerformanceDto.BreakdownGroup group, String color, String empty) {
        List<SellerPerformanceDto.BreakdownLine> lines = group.lines().stream().filter(l -> l.count() > 0)
                .sorted(Comparator.comparingInt(SellerPerformanceDto.BreakdownLine::count).reversed()).toList();
        String number = no.next();
        boolean returns = title.startsWith("반품");
        if (lines.isEmpty()) {
            return ReportSections.section(number, title, null, new Notes(List.of(group.amount() > 0
                    ? "주문 전체가 빠진 건은 없었습니다. 일부 수량만 빠진 금액 %s원".formatted(number(group.amount())) : empty)));
        }
        List<Span> head = new ArrayList<>(List.of(Span.of("%s건 · %s원".formatted(number(group.count()), number(group.amount())))));
        if (returns) {
            head.add(Span.of(" · "));
            head.add(Span.accent("%s %s".formatted(lines.get(0).label(), percent(Percent.whole(lines.get(0).count(), group.count())))));
        }
        List<Block> blocks = new ArrayList<>(List.of(new Headline(head), new Bars(lines.stream().map(l -> new Bar(l.label(),
                List.of(new Segment(color, ReportSections.width(l.count(), group.count()))), number(l.count()) + "건", null)).toList(),
                List.of(), null)));
        SellerPerformanceDto.BreakdownGroup exception = detail.breakdown().deliveryException();
        if (returns && exception.count() > 0) {
            blocks.add(new Notes(List.of("배송 예외 %s건(%s원 · 반송 · 분실 등)은 소비자 요청이 아니므로 반품률에서 제외".formatted(
                    number(exception.count()), number(exception.amount())))));
        }
        return new Section(number, title, null, blocks);
    }

    private Section operations() {
        PerformanceFacts.Delivery v = f.delivery();
        Double onTime = Percent.oneDecimal(v.shippedOnTimeCount(), v.shipDueTrackedCount());
        Double claims = Percent.oneDecimal(v.deliveryClaimCount(), f.orders().orderCount());
        return ReportSections.section(no.next(), "운영 품질", "공구 기간 전체 · 시간 게이지 기준 = 3일 · 24시간", new Gauges(List.of(
                new Gauge(ReportCharts.gauge(ratio(onTime, 100), percent(onTime), ReportCharts.BLUE), "발송기한 준수율",
                        "발송 %s건 중 %s건".formatted(number(v.shipDueTrackedCount()), number(v.shippedOnTimeCount()))),
                new Gauge(ReportCharts.gauge(ratio(v.avgShipDays(), 3), v.avgShipDays() == null ? DASH : v.avgShipDays().toPlainString() + "일",
                        ReportCharts.BLUE), "평균 발송 소요", "결제완료 → 송장 등록"),
                new Gauge(ReportCharts.gauge(ratio(claims, 100), percent(claims), ReportCharts.DARK), "배송 클레임률",
                        "반송 · 분실 %s건 ÷ 주문 %s건".formatted(number(v.deliveryClaimCount()), number(f.orders().orderCount()))),
                new Gauge(ReportCharts.gauge(ratio(v.avgInquiryHours(), 24), v.avgInquiryHours() == null ? DASH
                        : v.avgInquiryHours().toPlainString() + "시간", ReportCharts.BLUE), "문의 응답 평균", "상품 문의 접수 → 답변"))));
    }

    private static Double ratio(Number value, double full) {
        return value == null ? null : value.doubleValue() / full;
    }

    // ------------------------------------------------------------------ 소비자

    private Section ages() {
        List<AgeLine> lines = new ArrayList<>();
        String most = null;
        long mostCount = 0;
        for (SellerPerformanceDto.AgeBand band : detail.consumers().ageBands()) {
            String label = "50대+".equals(band.label()) ? "50대 이상" : band.label();
            lines.add(new AgeLine(label, band.female(), band.male(), band.total(), percent(band.ratio())));
            if (band.merged() || "UNKNOWN".equals(band.band())) {
                continue;
            }
            // 5명 미만 칸은 문장으로도 짚지 않는다(§47-2)
            if (band.female() > mostCount && band.female() >= SellerPerformanceSections.MIN_BAND_SIZE) {
                most = label + " 여성";
                mostCount = band.female();
            }
            if (band.male() > mostCount && band.male() >= SellerPerformanceSections.MIN_BAND_SIZE) {
                most = label + " 남성";
                mostCount = band.male();
            }
        }
        return ReportSections.ages(no.next(), f.buyers().size(), lines,
                most == null ? null : "%s %s명이 가장 많음".formatted(most, number(mostCount)), null);
    }

    // ------------------------------------------------------------------ 비용 · 정의

    private Section spend() {
        long reward = f.settlement().getRewardAmount();
        long spend = spendAmount();
        String rewardBasis = SellerPerformanceMoney.agreed(f) ? "조정 합의 금액"
                : !f.hasRewardRate() ? ReportSections.unitRewardBasis(f)
                : ReportSections.rewardRates(f).contains("~") ? "상품별 거래액 × 리워드율" : "거래액 × " + ReportSections.rewardRates(f);
        List<TableRow> rows = List.of(
                new TableRow("", List.of(Cell.of("확정 거래액 (A)", "b"), Cell.of(number(f.orders().confirmedSalesAmount()) + "원"),
                        Cell.of("구매확정 %s건".formatted(number(f.orders().confirmedCount())), "m"))),
                new TableRow("", List.of(Cell.of("원고료(고정 지급)"), Cell.of(number(f.fixedFeeAmount()) + "원"),
                        Cell.of(f.fixedFeeAmount() > 0 ? "브랜드 직접 지급" : "계약에 없음", "m"))),
                new TableRow("", List.of(Cell.of("판매 리워드"), Cell.of(number(reward) + "원"), Cell.of(rewardBasis, "m"))),
                new TableRow("sum", List.of(Cell.of("총 비용 (B)"), Cell.of(number(spend) + "원"), Cell.of("고정 + 리워드", "m"))),
                new TableRow("hi", List.of(Cell.of("ROAS (A ÷ B)"), Cell.of(percent(detail.kpi().roas().value())),
                        Cell.of(perWon() == null ? DASH : "1원당 " + perWon()))));
        Table table = new Table(List.of(new Column("항목", "l", "36%"), new Column("금액 · 값", "r", "28%"),
                new Column("산출 근거", "l", null)), rows);
        Long fixedPercent = Percent.whole(f.fixedFeeAmount(), spend);
        Donut donut = new Donut(ReportCharts.donut(List.of(new ReportCharts.Slice(ReportCharts.NAVY, f.fixedFeeAmount()),
                new ReportCharts.Slice(ReportCharts.MID, reward)), compact(spend), "총 비용"),
                List.of(new Legend(ReportCharts.NAVY, "고정", percent(fixedPercent)),
                        new Legend(ReportCharts.MID, "리워드", percent(fixedPercent == null ? null : 100 - fixedPercent))), null, null, true);
        return ReportSections.section(no.next(), "비용 · 효율", null, new Side(List.of(table, new Notes(List.of(
                "결제 수수료 등 차감 내역과 최종 정산액은 파트너센터 정산 관리(%s)에서 확인".formatted(f.settlement().getSettlementNumber())))),
                List.of(donut)));
    }

    private Section definitions() {
        return ReportSections.section(no.next(), "지표 정의", null, new Definitions(List.of(
                new Kv("확정 거래액", "구매확정된 주문의 결제 금액 합계(취소 · 반품 · 배송 예외 제외)"),
                new Kv("전환율", "구매확정 건수 ÷ 쇼룸 고유 방문자 수"),
                new Kv("구매확정률", "구매확정 건수 ÷ 주문 건수"),
                new Kv("AOV", "확정 거래액 ÷ 구매확정 주문 건수"),
                new Kv("ROAS", "확정 거래액 ÷ 총 비용(원고료(고정 지급) + 판매 리워드)"),
                new Kv("재구매율", "구매 소비자 중 이 공구 시작 전 같은 브랜드의 다른 공구에서 구매확정한 소비자의 비율"),
                new Kv("게시물 → 주문", "공구 게시물에서 상품 상세로 이동한 뒤 발생한 주문. 게시물을 거치지 않은 주문은 포함하지 않음"))),
                new Notes(ReportSections.COMMON_NOTES));
    }

    // ------------------------------------------------------------------ 수익성(선택)

    /** 확정 거래액 → 정산액 → 수익. 정산액 줄은 정산 계산기의 산식 그대로이고, 0원인 항목(플랫폼 이용료 · 부가세 · 기타)은 줄을 만들지 않는다. */
    private Section profit() {
        Settlement s = f.settlement();
        SellerPerformanceDto.Cost cost = detail.cost();
        long sales = f.orders().confirmedSalesAmount();
        long payout = SellerPerformanceMoney.payoutAmount(s);
        long delivery = s.getConsumerDeliveryFeeAmount() + s.getReshipFeeAmount() + s.getReturnDeductionFeeAmount()
                + s.getFreightAdjustmentAmount();
        long productCost = cost.items().stream().mapToLong(i -> i.subtotal() == null ? 0 : i.subtotal()).sum();
        // 원가를 일부만 입력했으면 상세의 수익은 비어 있다 — 보고서는 입력한 원가로 계산하고 빠진 상품을 적는다(AA-2).
        List<String> missing = cost.items().stream().filter(i -> i.unitCost() == null)
                .map(SellerPerformanceDto.CostItem::productName).toList();
        long profit = payout - f.fixedFeeAmount() - productCost - zero(cost.packagingCost()) - zero(cost.shippingCost())
                - zero(cost.returnDisposalCost()) - zero(cost.etcCost());
        String profitRate = percent(SellerPerformanceNumbers.pct(profit, sales));

        Ledger ledger = new Ledger(sales);
        ledger.start("확정 거래액", "구매확정 %s건".formatted(number(f.orders().confirmedCount())));
        ledger.add("판매 리워드", "리워드", -s.getRewardAmount(), SellerPerformanceMoney.agreed(f) ? "조정 합의 금액"
                : f.hasRewardRate() ? "확정 거래액 × " + ReportSections.rewardRates(f) : ReportSections.unitRewardBasis(f), true);
        ledger.add("리워드 부가세", "리워드 부가세", -s.getRewardVatAmount(), "판매 리워드의 부가세", false);
        ledger.add("결제 수수료", "결제 수수료", -s.getPgFeeAmount(), "카드 · 간편결제 " + ratePercent(s.getPgFeeRate()) + " · 부가세 포함", true);
        ledger.add("플랫폼 이용료", "이용료", -s.getPlatformFeeAmount(), "확정 거래액 × " + ratePercent(s.getPlatformFeeRate()), false);
        ledger.add("배송비 합계", "배송비 합계", delivery, "소비자가 낸 배송비 · 교환 · 재발송 · 반품 배송비", true);
        ledger.total("정산액", payout, "정산 관리 " + s.getSettlementNumber(), "sum");
        ledger.add("원고료(고정 지급)", "원고료", -f.fixedFeeAmount(), "계약 금액 · 브랜드 직접 지급", true);
        String firstInput = ledger.nextLetter();
        ledger.add("상품 원가", "상품 원가", -productCost, missing.isEmpty()
                ? "개당 원가 × 확정 수량 %s개".formatted(number(f.orders().confirmedQuantity()))
                : "개당 원가 × 확정 수량 · 원가를 입력한 상품 %d개만".formatted(cost.items().size() - missing.size()), true);
        ledger.add("부자재비", "부자재비", -zero(cost.packagingCost()), "박스 · 완충재 · 증정품 · 인쇄물", true);
        ledger.add("배송비(실지출)", "배송비 지출", -zero(cost.shippingCost()), "실제 택배비 지출", true);
        ledger.add("반품 폐기 손실", "폐기 손실", -zero(cost.returnDisposalCost()), "재판매 불가 상품 원가", true);
        ledger.add("기타", "기타", -zero(cost.etcCost()), "그 밖의 비용", false);
        String lastInput = ledger.lastLetter();
        ledger.total("원가 차감 후 수익", profit, null, "hi");

        Headline headline = new Headline(profit >= 0
                ? List.of(Span.of("원가를 빼고 "), Span.accent(number(profit) + "원"), Span.of("이 남았어요 · 수익률 "),
                Span.accent(profitRate))
                : List.of(Span.of("원가를 빼면 "), Span.accent(number(-profit) + "원"), Span.of(" 손실이에요 · 수익률 "),
                Span.accent(profitRate)));
        List<String> notes = new ArrayList<>();
        if (!missing.isEmpty()) {
            notes.add("원가를 입력하지 않은 상품(%s)의 원가는 빠져 있어 실제 수익은 이보다 적을 수 있음".formatted(String.join(" · ", missing)));
        }
        notes.add("%s ~ %s는 브랜드가 성과 관리에 직접 입력한 값 · 인플루언서와 SHOWROOMZ 운영팀에는 공개되지 않음".formatted(firstInput, lastInput));
        Table table = new Table(List.of(new Column("항목", "l", "30%"), new Column("금액(원)", "r", "18%"),
                new Column("거래액 대비", "r", "14%"), new Column("산출 근거", "l", null)), ledger.rows);
        return new Section(no.next(), "수익성", "내부용 · 받을 때 「원가 · 수익 포함」을 고른 경우에만 들어가는 쪽",
                List.of(headline, new Chart(ReportCharts.waterfall(ledger.steps), List.of()), table, new Notes(notes)));
    }

    /** 수익성 표 · 폭포를 한 번에 쌓는다 — 글자(A · B …)는 실제로 들어간 줄에만 붙고 합계 산식도 그 글자로 쓴다. */
    private static final class Ledger {

        private final long sales;
        private final List<TableRow> rows = new ArrayList<>();
        private final List<WaterfallStep> steps = new ArrayList<>();
        private final StringBuilder formula = new StringBuilder();
        private char letter = 'A';

        private Ledger(long sales) {
            this.sales = sales;
        }

        private String nextLetter() {
            return String.valueOf(letter);
        }

        private String lastLetter() {
            return String.valueOf((char) (letter - 1));
        }

        private void start(String label, String basis) {
            formula.append(letter);
            rows.add(new TableRow("", List.of(Cell.of(letter++ + ". " + label, "b"), Cell.of(number(sales)),
                    Cell.of(sales > 0 ? "100.0%" : DASH), Cell.of(basis, "m"))));
            steps.add(new WaterfallStep(label, sales, true, ReportCharts.NAVY));
        }

        private void add(String label, String shortLabel, long amount, String basis, boolean always) {
            if (amount == 0 && !always) {
                return;
            }
            formula.append(amount > 0 || label.startsWith("배송비 합계") ? " + " : " − ").append(letter);
            rows.add(new TableRow("", List.of(Cell.of(letter++ + ". " + label),
                    Cell.of((amount > 0 ? "+" : "") + number(amount)), Cell.of(percent(Percent.oneDecimal(Math.abs(amount), sales)), "m"),
                    Cell.of(basis, "m"))));
            if (amount != 0) {
                steps.add(new WaterfallStep(shortLabel, amount, false, amount > 0 ? ReportCharts.MID : ReportCharts.DARK));
            }
        }

        /** @param basis null 이면 산식을 근거로 쓴다 */
        private void total(String label, long amount, String basis, String style) {
            rows.add(new TableRow(style, List.of(Cell.of(basis == null ? label : label + " (" + formula + ")"), Cell.of(number(amount)),
                    Cell.of(percent(Percent.of(amount, sales, 1))), Cell.of(basis == null ? formula.toString() : basis, basis == null ? "" : "m"))));
            steps.add(new WaterfallStep(basis == null ? "수익" : label, amount, true, ReportCharts.BLUE));
            formula.setLength(0);
            formula.append(label);
        }
    }

    private static String ratePercent(BigDecimal rate) {
        return rate == null ? DASH : rate(rate.movePointRight(2).setScale(2, RoundingMode.HALF_UP));
    }

    private static long zero(Long value) {
        return value == null ? 0 : value;
    }
}
