package showroomz.api.seller.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.SettlementFile;
import showroomz.api.seller.settlement.dto.SellerTaxReportDto;
import showroomz.domain.market.entity.Market;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.payment.type.PaymentMethod;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.service.SettlementStatementExcel;
import showroomz.domain.settlement.service.SettlementTableExcel;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 파트너센터 부가세 신고 자료(68 계획 3-4 · 요청서 AI-38 · 결정 7-43 · 파트너센터 13 V1 V2) — 비밀번호를 다시 묻지 않는다.
 *
 * <ul>
 *   <li>기간 = 3개월씩(2027Q1) · 반년(2027H1) · 1년(2027), 최근 2년까지. 지나지 않은 기간은 어제까지.</li>
 *   <li>매출 = 구매확정된 하위주문에서 소비자가 낸 금액(배송비 포함, 구매확정 전에 끝난 환불은 뺀다) − 구매확정 뒤 환불. 매출은 구매확정된 날,
 *       환불은 환불한 날의 기간에 넣는다. 결제수단별. 수수료와 리워드는 빼지 않는다. 공급가액 = 금액 ÷ 1.1 버림, 세액 = 나머지.</li>
 *   <li>받은 세금계산서 = 작성일자가 기간인 SHOWROOMZ 세금계산서 · 수정세금계산서(음수) · 인플루언서 세금계산서. 현금영수증은 넣지 않는다.</li>
 *   <li>소비자 이름과 연락처는 넣지 않는다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerVatReportService {

    private static final Pattern PERIOD = Pattern.compile("^(\\d{4})(?:(Q)([1-4])|(H)([12]))?$");
    static final String NOT_CLOSED = "기간이 종료되지 않음 — 어제까지의 값입니다";

    private final SellerSettlementAccessGuard accessGuard;
    private final OrderDeliveryGroupRepository deliveryGroups;
    private final SettlementTaxDocumentRepository taxDocuments;
    private final SettlementTableExcel tableExcel;

    /** 기간 — [시작일, 끝 날(포함)]. */
    record Period(String code, LocalDate from, LocalDate to) {
    }

    public SellerTaxReportDto.VatReport report(String sellerEmail, String periodCode) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        LocalDate today = KstDates.today();
        Period period = parse(periodCode, today);
        Data data = load(market, period, today);
        return new SellerTaxReportDto.VatReport(period.code(), period.from(), data.to(), data.closed(),
                !data.sales().isEmpty() || !data.refunds().isEmpty(), salesRows(data), salesTotal(data),
                invoiceSummaries(data.invoices()), availablePeriods(today));
    }

    public SettlementFile excel(String sellerEmail, String periodCode) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        LocalDate today = KstDates.today();
        Period period = parse(periodCode, today);
        Data data = load(market, period, today);
        String note = data.closed() ? null : NOT_CLOSED + "(" + data.to() + "까지)";

        List<List<Object>> monthly = new ArrayList<>();
        for (SellerTaxReportDto.VatSalesRow r : salesRows(data)) {
            monthly.add(List.of(r.month(), r.paymentMethodLabel(), r.confirmedAmount(), r.refundedAmount(),
                    r.net().totalAmount(), r.net().supplyAmount(), r.net().vatAmount()));
        }
        SellerTaxReportDto.VatAmount total = salesTotal(data);
        List<List<Object>> orders = new ArrayList<>();
        for (Object[] g : data.sales()) {
            long groupId = (Long) g[0];
            orders.add(List.of(g[1], date(g[2]), date(g[3]), date(g[4]), label((PaymentMethod) g[5]),
                    data.netSales().getOrDefault(groupId, 0L), "", ""));
        }
        for (Object[] r : data.refunds()) {
            orders.add(List.of(r[1], date(r[2]), date(r[3]), date(r[4]), label((PaymentMethod) r[5]), "",
                    date(r[7]), ((Number) r[6]).longValue()));
        }
        List<List<Object>> invoices = new ArrayList<>();
        for (Object[] row : data.invoices()) {
            SettlementTaxDocument d = (SettlementTaxDocument) row[0];
            long sign = d.getType() == TaxDocumentType.BRAND_TAX_INVOICE_CREDIT ? -1 : 1;
            invoices.add(List.of(invoiceLabel(d.getType()), issuer(d), d.getApprovalNumber() == null ? "" : d.getApprovalNumber(),
                    d.getIssuedDate().toString(), sign * d.getSupplyAmount(), sign * d.getVatAmount()));
        }
        SettlementStatementExcel.File file = tableExcel.writeSheets("부가세신고자료_%s.xlsx".formatted(period.code()), List.of(
                new SettlementTableExcel.SheetSpec("월별 결제수단별", note,
                        List.of("월", "결제수단", "구매확정 금액", "구매확정 뒤 환불", "합계", "공급가액", "세액"), monthly,
                        List.of("합계", "", "", "", total.totalAmount(), total.supplyAmount(), total.vatAmount())),
                new SettlementTableExcel.SheetSpec("주문별", note,
                        List.of("주문번호", "결제한 날", "배송 완료한 날", "구매확정된 날", "결제수단", "결제 금액", "환불한 날", "환불 금액"),
                        orders, null),
                new SettlementTableExcel.SheetSpec("받은 세금계산서", note,
                        List.of("서류", "발행한 쪽", "승인번호", "작성일자", "공급가액", "세액"), invoices, null)));
        return new SettlementFile(file.filename(), SettlementFile.XLSX, file.content());
    }

    // ------------------------------------------------------------------ 계산

    private record Data(LocalDate to, boolean closed, List<Object[]> sales, Map<Long, Long> netSales,
                        List<Object[]> refunds, List<Object[]> invoices) {
    }

    private Data load(Market market, Period period, LocalDate today) {
        boolean closed = period.to().isBefore(today);
        LocalDate to = closed ? period.to() : today.minusDays(1);
        LocalDateTime fromAt = KstDates.startOfDay(period.from());
        LocalDateTime toAt = KstDates.startOfDay(to.plusDays(1));
        List<Object[]> sales = to.isBefore(period.from()) ? List.of()
                : deliveryGroups.findConfirmedForVat(market.getId(), fromAt, toAt);
        Map<Long, LocalDateTime> confirmedAt = new HashMap<>();
        Map<Long, Long> net = new LinkedHashMap<>();
        for (Object[] g : sales) {
            long groupId = (Long) g[0];
            confirmedAt.put(groupId, (LocalDateTime) g[4]);
            net.put(groupId, number(g[6]) + number(g[7]));
        }
        // 구매확정 전에 끝난 환불(부분 취소 · 반품)은 매출에서 뺀다 — 구매확정 뒤 환불은 환불한 날의 기간에 따로 넣는다.
        if (!net.isEmpty()) {
            for (Object[] r : deliveryGroups.findDoneRefundsForGroups(net.keySet())) {
                long groupId = (Long) r[0];
                LocalDateTime refundedAt = (LocalDateTime) r[2];
                if (refundedAt == null || !refundedAt.isAfter(confirmedAt.get(groupId))) {
                    net.merge(groupId, -number(r[1]), Long::sum);
                }
            }
        }
        List<Object[]> refunds = to.isBefore(period.from()) ? List.of()
                : deliveryGroups.findRefundsAfterConfirmForVat(market.getId(), fromAt, toAt);
        List<Object[]> invoices = to.isBefore(period.from()) ? List.of()
                : taxDocuments.findReceivedInvoicesForVat(market.getId(), period.from(), to);
        return new Data(to, closed, sales, net, refunds, invoices);
    }

    private static List<SellerTaxReportDto.VatSalesRow> salesRows(Data data) {
        Map<String, long[]> byKey = new TreeMap<>();
        for (Object[] g : data.sales()) {
            String key = month(g[4]) + "|" + ((PaymentMethod) g[5]).name();
            byKey.computeIfAbsent(key, k -> new long[2])[0] += data.netSales().getOrDefault((Long) g[0], 0L);
        }
        for (Object[] r : data.refunds()) {
            String key = month(r[7]) + "|" + ((PaymentMethod) r[5]).name();
            byKey.computeIfAbsent(key, k -> new long[2])[1] += number(r[6]);
        }
        List<SellerTaxReportDto.VatSalesRow> rows = new ArrayList<>();
        byKey.forEach((key, amounts) -> {
            String[] parts = key.split("\\|");
            PaymentMethod method = PaymentMethod.valueOf(parts[1]);
            rows.add(new SellerTaxReportDto.VatSalesRow(parts[0], method.name(), label(method), amounts[0], amounts[1],
                    SellerTaxReportDto.VatAmount.of(amounts[0] - amounts[1])));
        });
        return rows;
    }

    private static SellerTaxReportDto.VatAmount salesTotal(Data data) {
        long total = salesRows(data).stream().mapToLong(r -> r.net().totalAmount()).sum();
        return SellerTaxReportDto.VatAmount.of(total);
    }

    private static List<SellerTaxReportDto.VatInvoiceSummary> invoiceSummaries(List<Object[]> invoices) {
        Map<TaxDocumentType, long[]> byType = new LinkedHashMap<>();
        for (Object[] row : invoices) {
            SettlementTaxDocument d = (SettlementTaxDocument) row[0];
            long sign = d.getType() == TaxDocumentType.BRAND_TAX_INVOICE_CREDIT ? -1 : 1;
            long[] sum = byType.computeIfAbsent(d.getType(), t -> new long[3]);
            sum[0]++;
            sum[1] += sign * d.getSupplyAmount();
            sum[2] += sign * d.getVatAmount();
        }
        List<SellerTaxReportDto.VatInvoiceSummary> rows = new ArrayList<>();
        byType.forEach((type, sum) -> rows.add(new SellerTaxReportDto.VatInvoiceSummary(type.name(), invoiceLabel(type),
                (int) sum[0], sum[1], sum[2])));
        return rows;
    }

    // ------------------------------------------------------------------ 기간

    static Period parse(String code, LocalDate today) {
        Matcher m = code == null ? null : PERIOD.matcher(code.strip().toUpperCase());
        if (m == null || !m.matches()) {
            throw new BusinessException(ErrorCode.SETTLEMENT_REPORT_PERIOD_INVALID);
        }
        int year = Integer.parseInt(m.group(1));
        LocalDate from;
        LocalDate to;
        if (m.group(2) != null) {
            int q = Integer.parseInt(m.group(3));
            from = LocalDate.of(year, (q - 1) * 3 + 1, 1);
            to = from.plusMonths(3).minusDays(1);
        } else if (m.group(4) != null) {
            int h = Integer.parseInt(m.group(5));
            from = LocalDate.of(year, h == 1 ? 1 : 7, 1);
            to = from.plusMonths(6).minusDays(1);
        } else {
            from = LocalDate.of(year, 1, 1);
            to = LocalDate.of(year, 12, 31);
        }
        // 최근 2년까지 · 아직 시작하지 않은 기간은 받지 않는다.
        if (from.isAfter(today) || to.isBefore(today.minusYears(2))) {
            throw new BusinessException(ErrorCode.SETTLEMENT_REPORT_PERIOD_INVALID);
        }
        return new Period(m.group(0), from, to);
    }

    /** 고를 수 있는 기간 — 최근 2년 · 최신 순(연 → 반기 → 분기). */
    static List<String> availablePeriods(LocalDate today) {
        List<String> codes = new ArrayList<>();
        for (int year = today.getYear(); year >= today.getYear() - 2; year--) {
            for (String code : List.of(String.valueOf(year), year + "H2", year + "H1", year + "Q4", year + "Q3",
                    year + "Q2", year + "Q1")) {
                try {
                    parse(code, today);
                    codes.add(code);
                } catch (BusinessException ignored) {
                    // 범위 밖
                }
            }
        }
        return codes;
    }

    // ------------------------------------------------------------------ 표기

    private static String label(PaymentMethod method) {
        return method == null ? "" : method.getLabel();
    }

    private static String invoiceLabel(TaxDocumentType type) {
        return switch (type) {
            case BRAND_TAX_INVOICE -> "SHOWROOMZ 세금계산서";
            case BRAND_TAX_INVOICE_CREDIT -> "수정세금계산서";
            case CREATOR_TAX_INVOICE -> "인플루언서 세금계산서";
            default -> type.getLabel();
        };
    }

    private static String issuer(SettlementTaxDocument d) {
        if (d.getType().isBrandInvoice()) {
            return "SHOWROOMZ";
        }
        return d.getCounterpartyName() == null ? "인플루언서" : d.getCounterpartyName();
    }

    private static String month(Object serverTime) {
        return YearMonth.from(KstDates.toKstDate((LocalDateTime) serverTime)).toString();
    }

    private static String date(Object serverTime) {
        return serverTime == null ? "" : KstDates.toKstDate((LocalDateTime) serverTime).toString();
    }

    private static long number(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
