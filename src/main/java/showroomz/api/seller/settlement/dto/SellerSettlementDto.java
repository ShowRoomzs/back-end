package showroomz.api.seller.settlement.dto;

import showroomz.api.common.settlement.dto.PayoutHoldView;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementConfirmReason;
import showroomz.domain.settlement.type.SettlementItemStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.SettlementTone;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 파트너센터 정산 관리(13) 응답(44 파트너 설계서 2절). 라벨 · 톤은 서버가 정한다 — FE 매핑표 없음. 응답에 <b>없는 것</b>은 서버가 안
 * 내린다 — 고정 지급비 · 인플루언서 원천징수 금액(분해) · 이력 · 소비자 식별 정보(명세의 마스킹 이름만).
 */
public final class SellerSettlementDto {

    private SellerSettlementDto() {
    }

    // ------------------------------------------------------------------ 목록(2-2)

    @Schema(name = "SellerSettlementListItem")
    public record ListItem(
            Long settlementId,
            @Schema(example = "STL-2610-004") String settlementNumber,
            Long groupBuyId,
            @Schema(example = "여름 수분 세럼 공구") String groupBuyTitle,
            Influencer influencer,
            LocalDateTime periodStartAt,
            LocalDateTime periodEndAt,
            @Schema(description = "확정 거래액") long confirmedSalesAmount,
            @Schema(description = "수수료 = PG + 플랫폼(시안 「수수료」 한 열)") long feeAmount,
            long rewardAmount,
            long rewardVatAmount,
            @Schema(description = "브랜드 수취액(차감 후)") long brandPayoutAmount,
            @Schema(description = "REVIEWING · ADJUSTING · PAYOUT_SCHEDULED · PAID · PAYOUT_FAILED(지급 실패) — 확정 뒤에는 **브랜드 몫 지급 결과** 기준"
                    + "(수정요청 Y-14 · 인플루언서 몫만 실패하면 PAID)") SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            @Schema(description = "「지급(예정)일」 열 — 브랜드 행 기준") Schedule schedule,
            @Schema(description = "내 지급 행 보류 이유(정지 · 세금계산서 등) — 상태는 「지급 예정」 그대로 · 보류가 아니면 null", nullable = true) PayoutHoldView payoutHold,
            @Schema(description = "현금영수증 — 간이과세자(세금계산서 발급 불가) 정산 ∧ 인플루언서 몫 지급 완료 후만 · 그 밖 null(1222 S-4)", nullable = true)
            SettlementPartyDto.CashReceiptSummary cashReceipt
    ) {
    }

    @Schema(name = "SellerSettlementInfluencer")
    public record Influencer(Long creatorId, @Schema(example = "소연 쇼룸") String showroomName) {
    }

    @Schema(name = "SellerSettlementSchedule", description = "REVIEW_DUE(「09.28까지 확인」) · PAYOUT_DUE(「10.12 예정」) · PAID(「07.24」) · "
            + "RETRY(브랜드 몫 지급 실패 — 「재지급 예정」 · date null) · NONE(—)")
    public record Schedule(String kind, @Schema(nullable = true) LocalDate date) {
    }

    // ------------------------------------------------------------------ 요약(2-3)

    @Schema(name = "SellerSettlementSummary", description = "마켓 전체 기준 — 검색어 · 상태 칩과 무관. 빈 값은 amount = null")
    public record Summary(
            @Schema(description = "누적 지급 — 브랜드 행 PAID") SettlementPartyDto.Kpi paid,
            @Schema(description = "지급 예정 — 브랜드 행 SCHEDULED · REQUESTED + 지급 실패(재지급 예정 · Z-8 ①과 같은 규칙)") SettlementPartyDto.Kpi scheduled,
            @Schema(description = "다음 지급 예정일", nullable = true) LocalDate nextPayoutDate,
            @Schema(description = "지급 예정 중 차감 반영 건이 있는가") boolean scheduledHasClawback,
            @Schema(description = "정산 확인 중 건수(요청 가능 창 열림)") long reviewingCount,
            @Schema(description = "가장 임박한 확인 마감", nullable = true) LocalDateTime reviewingDueAt,
            long adjustingCount,
            SettlementPartyDto.StatusCounts statusCounts,
            @Schema(description = "GNB 배지 = 요청 가능 창이 열린 정산 확인 중 — 조정 협의 「내 응답 필요」는 연결·소통 배지가 센다") long attentionCount,
            @Schema(description = "조정 협의 「내 응답 필요」 — 인플루언서가 보낸 제안이 응답 대기인 열린 협의 수(홈 정산 카드 · `GET /v1/seller/badges` 의 settlements)",
                    example = "1") long adjustmentMyTurnCount,
            @Schema(description = "확인할 현금영수증 — 인플루언서(간이과세자 · 세금계산서 발급 불가)가 제출해 브랜드 확인을 기다리는 건수(2026-12-10)",
                    example = "0") long cashReceiptToConfirmCount,
            @Schema(description = "지급 예정 중 지급 실패 · 재지급 예정 건수 — 「N건 · 지급 실패 1건 재지급 예정」", example = "0") long scheduledRetryCount
    ) {
    }

    // ------------------------------------------------------------------ 상세(2-4)

    @Schema(name = "SellerSettlementDetail")
    public record Detail(
            Long settlementId,
            String settlementNumber,
            GroupBuyRef groupBuy,
            Influencer influencer,
            LocalDateTime periodStartAt,
            LocalDateTime periodEndAt,
            SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            Dates dates,
            @Schema(nullable = true) SettlementPartyDto.AdjustmentBlock adjustment,
            Breakdown breakdown,
            @Schema(description = "지급 경로 — 브랜드 첫 행. 확정 전(REVIEWING · ADJUSTING)에도 내리며 status 가 WAITING · HELD 이고 금액은 지금 계산값(조정되면 바뀐다)")
            List<Payout> payouts,
            @Schema(description = "지급 정보 — 확정 전에는 지금 등록된 입금 계좌(지급일 · 참조번호는 null)") Payment payment,
            @Schema(description = "SHOWROOMZ 발행 세금계산서 — 확정 시 생긴다 · 확정 전 null", nullable = true) List<TaxDocument> taxDocuments,
            InfluencerTax influencerTax,
            @Schema(description = "인플루언서 현금영수증(간이과세자 · 세금계산서 발급 불가 · 2026-12-10) — 증빙 = 현금영수증 ∧ 인플루언서 몫 지급 완료 후만 · 그 밖 null. "
                    + "확인 주체는 브랜드 — 제출일 + 2영업일 끝까지 반려하지 않으면 자동 확인", nullable = true) CashReceipt cashReceipt,
            ClaimShipping claimShipping,
            @Schema(description = "명세 미리보기 5건 — 주문번호 내림차순") List<Item> items,
            long itemTotalCount,
            Actions actions,
            @Schema(description = "내 지급 행 보류 이유 — 「이용 정지 · 지급 정지 중 — 정지가 풀리면 다음 영업일에 지급」(S5)", nullable = true) PayoutHoldView payoutHold,
            @Schema(description = "브랜드 몫 지급 실패 — 「지급하지 못했어요」 패널(Y-14). 브랜드 행이 실패일 때만", nullable = true)
            SettlementPartyDto.PayoutFailure payoutFailure,
            @Schema(description = "지급 예정일 · 기준 문장(Z-11 · AA-10) — 「2026.10.12 · 자동 확정일 + 3영업일」", nullable = true)
            SettlementPartyDto.PayoutForecast payoutForecast,
            @Schema(description = "원천세 신고 · 납부 기한 — 인플루언서에게 지급한(예정이면 지급 예정일의) 다음 달 10일, 토 · 일 · 공휴일이면 다음 영업일. 신고 자료 API 의 "
                    + "`dueDate` 와 같은 규칙. 사업자 인플루언서거나 지급일을 아직 모르면 null", example = "2027-02-10", nullable = true)
            LocalDate withholdingReportDueDate
    ) {
    }

    @Schema(name = "SellerSettlementGroupBuyRef")
    public record GroupBuyRef(Long groupBuyId, String title) {
    }

    @Schema(name = "SellerSettlementDates")
    public record Dates(
            LocalDateTime createdAt,
            LocalDateTime ordersClosedAt,
            LocalDateTime reviewDueAt,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(nullable = true) SettlementConfirmReason confirmReason,
            @Schema(nullable = true) String confirmReasonLabel,
            @Schema(description = "브랜드 행 지급 예정일", nullable = true) LocalDate payoutDueDate,
            @Schema(description = "브랜드 행 지급 완료 시각", nullable = true) LocalDateTime paidAt,
            @Schema(description = "정산 근거 — 「자동 확정 10.06 + 3영업일 · 10.09 한글날 제외」", nullable = true) String payoutBasis
    ) {
    }

    @Schema(name = "SellerSettlementBreakdown", description = "정산 금액 분해 — 브랜드 축(계산 순서)")
    public record Breakdown(
            long grossOrderAmount,
            SettlementPartyDto.AmountCount cancel,
            @JsonProperty("return") @Schema(description = "반품 차감") SettlementPartyDto.AmountCount returned,
            SettlementPartyDto.AmountCount deliveryException,
            long confirmedSalesAmount,
            RateAmount pgFee,
            PlatformFee platformFee,
            @Schema(description = "원래 리워드 — rewardAmount 와 다르면 합의로 바뀐 것") long originalRewardAmount,
            long rewardAmount,
            RateAmount rewardVat,
            ReshipFee reshipFee,
            @Schema(description = "소비자 결제 배송비 — 브랜드 가산(§46 B-6 미결 행)") long consumerDeliveryFee,
            @Schema(description = "+ 반품 시 차감한 배송비 — 소비자 책임 반품의 환불액에서 뺀 최초 배송비(무료배송 주문) + 반품 배송비(고정 금액). 브랜드가 착불로 낸 "
                    + "운임이라 브랜드 정산에 더한다")
            SettlementPartyDto.AmountCount returnDeductionFee,
            @Schema(description = "± 운임 정산 — 책임 변경(사유 번복 · 책임 인정 · 이의 인용) · amount 는 부호 있음(소비자 부담 +, 환급 −) · 1021 기-93")
            SettlementPartyDto.AmountCount freightAdjustment,
            @Schema(description = "차감 전 브랜드 수취액") long brandPayoutBeforeClawback,
            @Schema(description = "차감 반영 — 이전 회차 환불의 회수(없으면 [])") List<Clawback> clawbacks,
            long brandClawbackAmount,
            @Schema(description = "이번 지급액 — 브랜드 몫") long brandPayoutAmount,
            @Schema(description = "원천세로 낼 돈 — 비사업자 인플루언서에게서 뗀 세금. 브랜드가 신고 · 납부하므로 정산금과 함께 입금한다(AI-31). 사업자면 0")
            long withholdingAmount,
            @Schema(description = "입금 금액 = 브랜드 몫 + 원천세로 낼 돈 — 브랜드 정산 계좌로 한 번에 들어가는 금액") long depositAmount,
            @Schema(description = "1개당 리워드 × 반영 수량 — 1개당 금액으로 적은 계약만. %로 서명한 계약이면 []")
            List<SettlementPartyDto.UnitReward> unitRewards
    ) {
    }

    @Schema(name = "SellerSettlementRateAmount")
    public record RateAmount(@Schema(example = "0.0352") BigDecimal rate, long amount) {
    }

    @Schema(name = "SellerSettlementPlatformFee")
    public record PlatformFee(BigDecimal rate, long amount, @Schema(description = "정상 요율(베타 종료 후)") BigDecimal normalRate) {
    }

    @Schema(name = "SellerSettlementClawback")
    public record Clawback(
            String clawbackNumber,
            String originSettlementNumber,
            String originGroupBuyTitle,
            String orderNumber,
            String reasonLabel,
            long amount,
            @Schema(description = "수정세금계산서 상태 — PENDING_ISSUE · ISSUED", nullable = true) String creditInvoiceStatus,
            @Schema(description = "지급 뒤 환불한 시각 — 이 차감을 만든 환불이 나간 때. 기록이 없으면 null", nullable = true) LocalDateTime refundedAt
    ) {
    }

    @Schema(name = "SellerSettlementReshipFee", description = "+ 재발송비 — 「교환 8건 · 반려 1건」")
    public record ReshipFee(
            @Schema(example = "27000") long amount,
            @Schema(description = "합계 건수", example = "9") int count,
            @Schema(description = "교환 재발송", example = "8") long exchangeCount,
            @Schema(description = "반려 재발송", example = "1") long rejectCount,
            @Schema(description = "사유 번복 재발송", example = "0") long overturnCount
    ) {
    }

    @Schema(name = "SellerSettlementPayout")
    public record Payout(
            SettlementPayee payee,
            @Schema(example = "우리") String label,
            long amount,
            @Schema(description = "「리워드 548,000 − 원천징수 12,056(2.2%)」 · 브랜드 「브랜드 몫 4,754,500 + 원천세로 낼 돈 12,056」 · 플랫폼 「리워드 부가세」", nullable = true) String note,
            @Schema(description = "수취자 상태 — 지급 실패는 누구 행이든 FAILED(「지급 실패 · 재지급 예정」)") PayoutStatus status,
            @Schema(example = "지급 예정") String statusLabel,
            @Schema(nullable = true) LocalDate dueDate,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(description = "[내 행] 보류 이유 — 「지급 정지 · 해제 다음 영업일 지급」", nullable = true) PayoutHoldView hold
    ) {
    }

    @Schema(name = "SellerSettlementPayment")
    public record Payment(
            @Schema(nullable = true) String bankName,
            @Schema(description = "뒤 6자리 노출", nullable = true) String accountMasked,
            @Schema(nullable = true) String accountHolder,
            @Schema(nullable = true) LocalDate payoutDueDate,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(description = "PG 참조번호 — 브랜드 행 PAID 일 때만", nullable = true) String pgReference
    ) {
    }

    @Schema(name = "SellerSettlementTaxDocument")
    public record TaxDocument(
            @Schema(description = "문서 ID — 원천징수영수증이 아직 만들어지지 않았으면 null", nullable = true) Long documentId,
            @Schema(description = "BRAND_TAX_INVOICE · BRAND_TAX_INVOICE_CREDIT · WITHHOLDING_RECEIPT(원천징수영수증 · 발행자 보관용 — 비사업자 인플루언서 정산만 · "
                    + "인플루언서 지급 완료 뒤 발급 · 수정요청 R-1)") String type,
            String typeLabel,
            long supplyAmount,
            long vatAmount,
            long totalAmount,
            @Schema(description = "PENDING_ISSUE(운영팀이 {due}까지 발행) · ISSUED · 원천징수영수증은 NOT_ISSUED(지급 완료 뒤 발급) · GENERATED") String status,
            String statusLabel,
            @Schema(nullable = true) LocalDate dueDate,
            @Schema(nullable = true) LocalDate issuedDate,
            @Schema(nullable = true) String approvalNumber,
            boolean downloadable,
            @Schema(description = "[원천징수영수증] 소득세 — 다른 문서는 null", example = "20000", nullable = true) Long incomeTaxAmount,
            @Schema(description = "[원천징수영수증] 지방소득세 — 다른 문서는 null", example = "2000", nullable = true) Long localIncomeTaxAmount
    ) {
    }

    @Schema(name = "SellerSettlementInfluencerTax", description = "인플루언서 세무 — 표시값만(「브랜드가 챙길 인플루언서 증빙은 없습니다」)")
    public record InfluencerTax(CreatorBusinessType businessType, String withholdingType,
                                @Schema(description = "증빙 유형 — WITHHOLDING · TAX_INVOICE · CASH_RECEIPT(확정일 기준 스냅샷 · 확정 전은 잠정)")
                                showroomz.domain.settlement.type.SettlementEvidenceType evidenceType,
                                @Schema(description = "원천징수의무자 — 비사업자 정산만 BRAND(소득세법 127조②) · 사업자 null", nullable = true)
                                String withholdingAgent,
                                @Schema(example = "비사업자 · 원천징수 2.2%(소득세 2% · 지방소득세 0.2%) · 신고와 납부는 브랜드") String label) {
    }

    @Schema(name = "SellerSettlementCashReceipt", description = "인플루언서 현금영수증 — 브랜드 사업자번호 앞 지출증빙용 · 리워드 전액 한 값")
    public record CashReceipt(
            Long documentId,
            @Schema(description = "PENDING_INPUT(인플루언서 발급 대기) · SUBMITTED(확인 대기) · REJECTED(반려 · 재제출 대기) · VERIFIED(확인 완료)")
            String status,
            @Schema(description = "인플루언서 발급 대기 · 미제출(제출 기한 지남) · 확인 대기 · 반려 · 재제출 대기 · 확인 완료", example = "확인 대기") String statusLabel,
            @Schema(description = "용도", example = "지출증빙용") String purpose,
            @Schema(description = "금액 = 리워드 전액(부가세 구분 없음)") long amount,
            @Schema(nullable = true) LocalDateTime submittedAt,
            @Schema(nullable = true) String attachmentName,
            @Schema(nullable = true) String attachmentContentType,
            @Schema(description = "자동 확인 예정 시각 = 제출일 + 2영업일 끝 — 확인 대기일 때만", nullable = true) LocalDateTime autoConfirmAt,
            @Schema(description = "반려 사유(브랜드 입력)", nullable = true) String rejectReason,
            @Schema(nullable = true) LocalDateTime rejectedAt,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(description = "BRAND(브랜드 확인) · AUTO(자동 확인)", nullable = true) String confirmedBy,
            @Schema(nullable = true) String confirmedByLabel,
            @Schema(description = "[확인] · [반려] 버튼 — 확인 대기일 때만") boolean canConfirm,
            @Schema(description = "제출 기한 = 입금일 + 5일(주말 · 공휴일 포함 · 1222 S-4) — 지나도 올릴 수 있다. D-day 는 화면이 센다",
                    example = "2026-10-19", nullable = true) LocalDate submitDueDate,
            @Schema(description = "미제출 — 기한이 지나도록 한 번도 올리지 않았다. 상태값은 PENDING_INPUT 그대로 · 반려는 기한이 지나도 false")
            boolean submitOverdue
    ) {
    }

    @Schema(name = "SellerCashReceiptRejectRequest")
    public record CashReceiptRejectRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500)
            @Schema(description = "반려 사유(필수 · 500자) — 인플루언서에게 그대로 보인다", example = "사업자등록번호가 다르게 발급됐습니다.")
            String reason) {
    }

    @Schema(name = "SellerSettlementClaimShipping", description = "반품 · 교환 배송비 — 분해 밖 · 표시 전용(1-1)")
    public record ClaimShipping(
            @Schema(description = "소비자 부담 — 반품 배송비 차감 합 · 브랜드 수취") SettlementPartyDto.AmountCount consumer,
            @Schema(description = "브랜드 부담 — 요금표 × 건수 · 정산 대상 아님") SettlementPartyDto.AmountCount brand
    ) {
    }

    @Schema(name = "SellerSettlementItem")
    public record Item(
            String orderNumber,
            @Schema(nullable = true) String subOrderNumber,
            @Schema(description = "소비자 이름 마스킹") String consumerNameMasked,
            String productName,
            @Schema(nullable = true) String optionName,
            int quantity,
            @Schema(description = "정산 반영 수량 — 부분 반품은 「확정 2/3」") int settledQuantity,
            long unitPrice,
            long paidAmount,
            SettlementItemStatus status,
            String statusLabel,
            long settledAmount,
            @Schema(description = "리워드율(%) — %로 서명한 계약만 · 1개당 금액으로 적은 계약이면 null", example = "10.0", nullable = true) BigDecimal rewardRate,
            @Schema(description = "1개당 리워드(원)", example = "2000") long unitReward,
            long rewardAmount
    ) {
    }

    @Schema(name = "SellerSettlementActions")
    public record Actions(
            @Schema(description = "정산 확인 중 ∧ 마감 전 ∧ 협의 없음") boolean canRequestAdjustment,
            @Schema(description = "조정 협의 차례 — MY_TURN · OPEN_FLOOR") boolean canRespondAdjustment,
            @Schema(description = "확정 후만") boolean canDownloadStatement,
            @Schema(description = "수수료 세금계산서 발행본 등록 후") boolean canDownloadTaxInvoice
    ) {
    }
}
