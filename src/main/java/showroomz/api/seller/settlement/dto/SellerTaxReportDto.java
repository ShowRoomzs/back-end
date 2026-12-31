package showroomz.api.seller.settlement.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 파트너센터 세금 신고 자료(68 계획 3-3 · 3-4 · 요청서 AI-32 · AI-38). */
public final class SellerTaxReportDto {

    private SellerTaxReportDto() {
    }

    // ------------------------------------------------------------------ 원천세(AI-32)

    @Schema(name = "SellerWithholdingReportMonth", description = "원천징수한 달 — 인플루언서에게 실제로 지급된 달(한국 날짜)")
    public record WithholdingMonth(
            @Schema(example = "2027-01") String month,
            @Schema(description = "인원 — 같은 사람이 여러 번 나와도 1명", example = "3") int peopleCount,
            @Schema(description = "낼 세금 = 소득세 + 지방소득세", example = "36168") long withholdingTotal,
            @Schema(description = "신고 · 납부 기한 — 다음 달 10일, 토 · 일 · 공휴일이면 다음 영업일", example = "2027-02-10") LocalDate dueDate) {
    }

    @Schema(name = "SellerWithholdingReport", description = "한 달의 원천세 신고 자료(W1) — 주민등록번호 · 실명은 엑셀에만")
    public record WithholdingReport(
            @Schema(example = "2027-01") String month,
            @Schema(example = "2027-02-10") LocalDate dueDate,
            List<WithholdingRow> rows,
            WithholdingTotals totals) {
    }

    @Schema(name = "SellerWithholdingReportRow", description = "한 줄 = 정산 하나")
    public record WithholdingRow(
            Long settlementId,
            @Schema(example = "STL-20270105-001") String settlementNumber,
            @Schema(description = "인플루언서(쇼룸 이름)", example = "소연 쇼룸") String creatorName,
            @Schema(description = "업종코드 — 인적용역 기타 모집수당(940306)", example = "940306") String industryCode,
            @Schema(description = "공구", example = "겨울 보습 공구") String groupBuyTitle,
            @Schema(description = "지급일(한국 날짜)", example = "2027-01-08") LocalDate paidDate,
            @Schema(description = "리워드(지급액 — 차감 후)", example = "548000") long rewardAmount,
            @Schema(description = "세율 표기", example = "2.2%") String rateLabel,
            @Schema(example = "0.02") BigDecimal incomeTaxRate,
            @Schema(example = "0.002") BigDecimal localTaxRate,
            @Schema(example = "10960") long incomeTaxAmount,
            @Schema(example = "1096") long localTaxAmount) {
    }

    @Schema(name = "SellerWithholdingReportTotals")
    public record WithholdingTotals(
            @Schema(description = "인원 — 같은 사람은 1명", example = "1") int peopleCount,
            @Schema(example = "548000") long rewardAmount,
            @Schema(example = "10960") long incomeTaxAmount,
            @Schema(example = "1096") long localTaxAmount,
            @Schema(description = "낼 세금 합계", example = "12056") long withholdingAmount) {
    }

    // ------------------------------------------------------------------ 부가세(AI-38)

    @Schema(name = "SellerVatReport", description = "부가세 신고 자료(V1) — 매출(구매확정 기준) · 받은 세금계산서")
    public record VatReport(
            @Schema(description = "기간 코드 — 2027Q1 · 2027H1 · 2027", example = "2027Q1") String period,
            @Schema(example = "2027-01-01") LocalDate from,
            @Schema(description = "끝 날(포함). 지나지 않은 기간이면 어제", example = "2027-03-31") LocalDate to,
            @Schema(description = "기간이 끝났는가 — false 면 어제까지의 값 · 엑셀에 「기간이 종료되지 않음」") boolean closed,
            @Schema(description = "판매한 내역이 있는가 — false 면 「이 기간에는 판매한 내역이 없어요」 · [엑셀 다운로드] 비활성") boolean hasSales,
            List<VatSalesRow> sales,
            VatAmount salesTotal,
            List<VatInvoiceSummary> receivedInvoices,
            @Schema(description = "고를 수 있는 기간 — 최근 2년(최신 순)") List<String> availablePeriods) {
    }

    @Schema(name = "SellerVatSalesRow", description = "월 × 결제수단 매출 — 매출(구매확정) − 구매확정 뒤 환불")
    public record VatSalesRow(
            @Schema(example = "2027-01") String month,
            @Schema(example = "CARD") String paymentMethod,
            @Schema(example = "카드") String paymentMethodLabel,
            @Schema(description = "구매확정 금액(배송비 포함)", example = "1100000") long confirmedAmount,
            @Schema(description = "구매확정 뒤 환불", example = "110000") long refundedAmount,
            VatAmount net) {
    }

    @Schema(name = "SellerVatAmount", description = "합계 = 공급가액 + 세액. 공급가액 = 합계 ÷ 1.1 버림")
    public record VatAmount(long totalAmount, long supplyAmount, long vatAmount) {

        public static VatAmount of(long total) {
            long supply = total >= 0 ? total * 10 / 11 : -((-total) * 10 / 11);
            return new VatAmount(total, supply, total - supply);
        }
    }

    @Schema(name = "SellerVatInvoiceSummary", description = "받은 세금계산서 — 서류별 건수 · 합계(수정세금계산서는 음수)")
    public record VatInvoiceSummary(
            @Schema(example = "PLATFORM_TAX_INVOICE") String type,
            @Schema(example = "SHOWROOMZ 세금계산서") String label,
            @Schema(example = "2") int count,
            @Schema(example = "300000") long supplyAmount,
            @Schema(example = "30000") long vatAmount) {
    }
}
