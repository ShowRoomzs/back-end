package showroomz.api.creator.settlement.dto;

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
 * 쇼룸 스튜디오 정산 관리(12) 응답(44 스튜디오 설계서 2절). 응답에 <b>없는 것</b> — 고정 지급비 · PG · 플랫폼 수수료 행 · 브랜드 수취액
 * · 브랜드 몫 · 결제 수수료(지급 경로 행에 금액 없음) · 조정 상한 · 정산 후 환불 차감(개편정리 2026-12-09 2-2) · 반품 · 교환 배송비 블록
 * · 이력 · 소비자 정보. FE 가 숨기는 것이 아니라 서버가 안 내린다.
 */
public final class CreatorSettlementDto {

    private CreatorSettlementDto() {
    }

    // ------------------------------------------------------------------ 목록(2-2)

    @Schema(name = "CreatorSettlementListItem")
    public record ListItem(
            Long settlementId,
            String settlementNumber,
            Long groupBuyId,
            String groupBuyTitle,
            @Schema(example = "벨라코스") String brandName,
            @Schema(description = "확정 거래액") long confirmedSalesAmount,
            @Schema(description = "판매 리워드") long rewardAmount,
            long creatorVatAmount,
            @Schema(description = "실지급액") long creatorPayoutAmount,
            @Schema(description = "5종 — 확정 뒤에는 **내 몫 지급 결과** 기준(수정요청 Z-8 ③ · 브랜드 몫만 실패하면 PAID). 지급 실패는 PAYOUT_FAILED(라벨 「지급 실패」)") SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            @Schema(description = "내 행의 지급 예정일 · 지급일 — 확인 중 · 협의 · 보류 · 실패면 null", nullable = true) LocalDate payoutDate,
            @Schema(description = "SCHEDULED(「09.09 예정」) · PAID(「09.02」) · RETRY(내 몫 지급 실패 — 「재지급 예정」 · payoutDate null · Z-8 ①)",
                    nullable = true) String payoutDateKind,
            @Schema(description = "내 지급 행 보류 이유 — 상태는 「지급 예정」 그대로 · 보조 배지 「이용 정지 · 지급 정지」(S6). 보류가 아니면 null", nullable = true) PayoutHoldView payoutHold,
            @Schema(description = "현금영수증 — 간이과세자(세금계산서 발급 불가) 정산 ∧ 인플루언서 몫 지급 완료 후만 · 그 밖 null(1222 S-4)", nullable = true)
            SettlementPartyDto.CashReceiptSummary cashReceipt
    ) {
    }

    // ------------------------------------------------------------------ 요약(2-3)

    @Schema(name = "CreatorSettlementSummary", description = "인플루언서 전체 기준 — 검색어 · 상태 칩과 무관. 빈 값은 amount = null")
    public record Summary(
            @Schema(description = "누적 수령 — 내 행 PAID · 실지급액(세후)") SettlementPartyDto.Kpi totalPaid,
            @Schema(description = "지급 예정 — 내 행 SCHEDULED · BLOCKED") ScheduledKpi payoutScheduled,
            ReviewingKpi reviewing,
            CountKpi adjusting,
            SettlementPartyDto.StatusCounts statusCounts,
            @Schema(description = "GNB 배지 = 요청 가능 창이 열린 정산 확인 중 + 세금계산서 입력 대기 · 반려") long attentionCount,
            @Schema(description = "지급 조건 — `TAX_INVOICE_UNVERIFIED` 면 지급 예정 중 세금계산서 확인 전이라 보류된 건이 있다"
                    + "(「지급 조건 세금계산서 확인 후」). 없으면 null", example = "TAX_INVOICE_UNVERIFIED", nullable = true)
            String payoutCondition
    ) {
    }

    @Schema(name = "CreatorSettlementScheduledKpi")
    public record ScheduledKpi(@Schema(description = "지급 예정 + 보류 + 지급 실패(재지급 예정 · Z-8 ①)", nullable = true) Long amount, long count,
                               @Schema(description = "가장 가까운 지급 예정일(보류 · 실패 건 제외)", nullable = true) LocalDate nearestDate,
                               @Schema(description = "그중 지급 실패 · 재지급 예정 건수 — 「N건 · 지급 실패 1건 재지급 예정」", example = "0") long retryCount) {
    }

    @Schema(name = "CreatorSettlementReviewingKpi")
    public record ReviewingKpi(long count, @Schema(nullable = true) LocalDateTime nearestDueAt) {
    }

    @Schema(name = "CreatorSettlementCountKpi")
    public record CountKpi(long count) {
    }

    // ------------------------------------------------------------------ 상세(2-4)

    @Schema(name = "CreatorSettlementDetail")
    public record Detail(
            SettlementHeader settlement,
            Timeline timeline,
            @Schema(description = "정산 확인 중에서만 · 그 외 null", nullable = true) Review review,
            Breakdown breakdown,
            Payouts payouts,
            @Schema(description = "내 계좌 · 뒤 6자리 — 계좌가 없으면 null", nullable = true) Payment payment,
            @Schema(nullable = true) SettlementPartyDto.AdjustmentBlock adjustment,
            @Schema(description = "비사업자만 · 사업자 null", nullable = true) Withholding withholding,
            @Schema(description = "증빙 = 세금계산서 ∧ 확정 후만 · 그 밖 null", nullable = true) TaxInvoice taxInvoice,
            @Schema(description = "증빙 = 현금영수증(간이과세자 · 세금계산서 발급 불가) ∧ 내 몫 지급 완료 후만 · 그 밖 null(D6 ~ D6c · 2026-12-10)",
                    nullable = true) CashReceipt cashReceipt,
            Items items,
            @Schema(description = "내 몫 지급 실패 — 「지급하지 못했어요 / MM.DD 입금이 은행에서 돌아왔어요 · 운영팀이 다시 보내요」(Z-8 ②). 내 행이 실패일 때만",
                    nullable = true) SettlementPartyDto.PayoutFailure payoutFailure,
            @Schema(description = "지급 예정일 · 기준 문장(Z-11) — 「YYYY.MM.DD · 자동 확정일 + 3영업일」", nullable = true)
            SettlementPartyDto.PayoutForecast payoutForecast
    ) {
    }

    @Schema(name = "CreatorSettlementHeader")
    public record SettlementHeader(
            Long settlementId, String settlementNumber, Long groupBuyId, String groupBuyTitle, String brandName,
            Long marketId, LocalDateTime periodStartAt, LocalDateTime periodEndAt,
            SettlementStatus status, String statusLabel, SettlementTone statusTone,
            CreatorBusinessType creatorBusinessType,
            @Schema(description = "과세유형 — 사업자만 · 비사업자 · 12.10 이전 사업자 null", nullable = true)
            showroomz.domain.member.creator.type.CreatorTaxType creatorTaxType,
            @Schema(description = "증빙 유형 — WITHHOLDING(원천징수) · TAX_INVOICE(세금계산서) · CASH_RECEIPT(현금영수증). 확정 전은 잠정값 · 확정일 기준으로 다시 정해진다")
            showroomz.domain.settlement.type.SettlementEvidenceType evidenceType,
            @Schema(example = "세금계산서") String evidenceTypeLabel,
            @Schema(description = "증빙 = 세금계산서") boolean taxInvoiceRequired,
            @Schema(description = "증빙 = 현금영수증") boolean cashReceiptRequired,
            @Schema(description = "내 지급 행 보류 이유 — 지급 예정일 「정지 해제 다음 영업일 · 원래 09.09」", nullable = true) PayoutHoldView payoutHold
    ) {
    }

    @Schema(name = "CreatorSettlementTimeline")
    public record Timeline(
            LocalDateTime createdAt,
            LocalDateTime ordersClosedAt,
            LocalDateTime reviewDueAt,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(nullable = true) SettlementConfirmReason confirmReason,
            @Schema(nullable = true) String confirmReasonLabel,
            @Schema(description = "내 행 지급 예정일 — 사업자 발행 전 · 확인 중 · 협의면 null", nullable = true) LocalDate payoutDueDate,
            @Schema(description = "「자동 확정 08.28 + 3영업일」 · 「발행 확인 후 + 3영업일」 · 「정지 해제 다음 영업일 지급」 등 — 서버 문장. 내 행 보류면 보류 사유를 따른다", nullable = true) String payoutDueNote,
            @Schema(nullable = true) LocalDateTime paidAt
    ) {
    }

    @Schema(name = "CreatorSettlementReview", description = "조정 상한은 내리지 않는다 — 요청 금액은 서버가 검증한다(개편정리 2026-12-09 2-2)")
    public record Review(boolean canRequestAdjustment, LocalDateTime requestDeadlineAt) {
    }

    @Schema(name = "CreatorSettlementBreakdown", description = "분해 — 브랜드 축 상단(확정 거래액까지) + 인플루언서 축")
    public record Breakdown(
            long grossOrderAmount,
            SettlementPartyDto.AmountCount cancel,
            @JsonProperty("return") @Schema(description = "반품 차감") SettlementPartyDto.AmountCount returned,
            SettlementPartyDto.AmountCount deliveryException,
            long confirmedSalesAmount,
            @Schema(description = "리워드율 표기 — %로 서명한 계약만 · 1개당 금액으로 적은 계약이면 null", nullable = true) String rewardRateLabel,
            @Schema(description = "「상품별」일 때 주석") List<ProductRate> rewardRates,
            @Schema(description = "1개당 리워드 × 반영 수량 — 1개당 금액으로 적은 계약만. %로 서명한 계약이면 []")
            List<SettlementPartyDto.UnitReward> unitRewards,
            long originalRewardAmount,
            long rewardAmount,
            BigDecimal withholdingIncomeRate,
            BigDecimal withholdingLocalRate,
            @Schema(description = "원천징수 합계 = 소득세 + 지방소득세") long withholdingAmount,
            @Schema(description = "원천징수 소득세 = floor(리워드 × 3%)") long withholdingIncomeAmount,
            @Schema(description = "원천징수 지방소득세 = floor(리워드 × 0.3%)") long withholdingLocalAmount,
            BigDecimal creatorVatRate,
            long creatorVatAmount,
            long creatorPayoutAmount
    ) {
    }

    @Schema(name = "CreatorSettlementProductRate")
    public record ProductRate(String productName, BigDecimal rate) {
    }

    @Schema(name = "CreatorSettlementPayouts")
    public record Payouts(
            @Schema(description = "확정 전(REVIEWING · ADJUSTING)이면 true — 금액만 보이고 상태는 「확인 기간 후 지급」 · 「보류 중」") boolean shownAfterConfirm,
            @Schema(description = "지급 경로 — 인플루언서(내 행) 첫 행 · 브랜드 · 플랫폼. 브랜드 · 플랫폼 행은 금액 없이 경로 · 상태만") List<PayoutRow> rows
    ) {
    }

    @Schema(name = "CreatorSettlementPayoutRow")
    public record PayoutRow(
            SettlementPayee payee,
            @Schema(example = "인플루언서") String payeeLabel,
            @Schema(example = "소연 쇼룸") String name,
            @Schema(description = "내 행만 — 브랜드 몫 · 결제 수수료(브랜드 · 플랫폼 행)는 null", nullable = true) Long amount,
            @Schema(nullable = true) String note,
            @Schema(description = "지급 실패는 누구 행이든 FAILED(「지급 실패 · 재지급 예정」)") PayoutStatus status,
            @Schema(example = "10.12 지급 예정") String statusLabel,
            @Schema(nullable = true) LocalDate date,
            @Schema(description = "[내 행] 보류 이유", nullable = true) PayoutHoldView hold
    ) {
    }

    @Schema(name = "CreatorSettlementPayment")
    public record Payment(
            @Schema(nullable = true) String bankName,
            @Schema(nullable = true) String accountNumberMasked,
            @Schema(nullable = true) String accountHolder,
            @Schema(nullable = true) LocalDate dueDate,
            @Schema(nullable = true) String dueNote,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(description = "내 행 PAID 일 때만", nullable = true) String pgReference
    ) {
    }

    @Schema(name = "CreatorSettlementWithholding")
    public record Withholding(
            @Schema(description = "영수증 발급(위임 처리)", example = "SHOWROOMZ") String receiptIssuer,
            @Schema(description = "원천징수의무자 — 브랜드(소득세법 127조②)", example = "BRAND") String withholdingAgent,
            @Schema(example = "브랜드") String withholdingAgentLabel,
            @Schema(description = "소득세 + 지방소득세") long amount,
            @Schema(description = "소득세 3%") long incomeTaxAmount,
            @Schema(description = "지방소득세 0.3%") long localTaxAmount,
            @Schema(description = "지급 완료 ∧ 원천징수영수증 생성 완료") boolean receiptAvailable,
            @Schema(example = "징수 예정액") String receiptLabel
    ) {
    }

    @Schema(name = "CreatorSettlementTaxInvoice", description = "사업자 세금계산서 카드(D5 ~ D5c) — 브랜드 앞으로 발행한 세금계산서 파일을 올리면 운영팀이 확인한다")
    public record TaxInvoice(
            @Schema(description = "PENDING_INPUT(발행 필요) · SUBMITTED(확인 중) · REJECTED(반려) · VERIFIED(승인)") String cardStatus,
            @Schema(description = "세금계산서 발행 정보 — 공급받는자 = 공구 브랜드") Recipient recipient,
            @Schema(description = "품목", example = "공동구매 리워드 (데일리 선크림 공구)") String itemName,
            @Schema(description = "공급가액 = 리워드 ÷ 1.1(원 미만 절사)") long supplyAmount,
            @Schema(description = "세액 = 리워드 − 공급가액") long vatAmount,
            @Schema(description = "합계 = 리워드") long totalAmount,
            @Schema(nullable = true) LocalDateTime submittedAt,
            @Schema(description = "제출한 파일 이름", nullable = true) String attachmentName,
            @Schema(description = "application/pdf · image/jpeg · image/png", nullable = true) String attachmentContentType,
            @Schema(description = "반려 사유(운영팀 입력 텍스트)", nullable = true) String rejectReason,
            @Schema(nullable = true) LocalDateTime rejectedAt,
            @Schema(description = "승인 시각", nullable = true) LocalDateTime verifiedAt
    ) {
    }

    @Schema(name = "CreatorSettlementCashReceipt",
            description = "간이과세자(세금계산서 발급 불가) 현금영수증 카드(D6 ~ D6c · 2026-12-10) — 브랜드 사업자번호 앞 지출증빙용 현금영수증 파일을 "
                    + "올리면 브랜드가 확인한다. 제출일 + 2영업일 끝까지 반려가 없으면 자동 확인")
    public record CashReceipt(
            @Schema(description = "PENDING_INPUT(발급 필요) · SUBMITTED(브랜드 확인 중) · REJECTED(반려) · VERIFIED(확인 완료)") String cardStatus,
            @Schema(description = "발급 대상 — 공구 브랜드(상호 · 사업자등록번호)") Recipient recipient,
            @Schema(description = "용도", example = "지출증빙용") String purpose,
            @Schema(description = "금액 = 리워드 전액(부가세 구분 없음)") long amount,
            @Schema(nullable = true) LocalDateTime submittedAt,
            @Schema(description = "제출한 파일 이름", nullable = true) String attachmentName,
            @Schema(description = "application/pdf · image/jpeg · image/png", nullable = true) String attachmentContentType,
            @Schema(description = "자동 확인 예정 시각 = 제출일 + 2영업일 끝(주말 · 공휴일 제외) — 확인 중일 때만", nullable = true)
            LocalDateTime autoConfirmAt,
            @Schema(description = "반려 사유(브랜드 입력 텍스트)", nullable = true) String rejectReason,
            @Schema(nullable = true) LocalDateTime rejectedAt,
            @Schema(description = "확인 시각", nullable = true) LocalDateTime confirmedAt,
            @Schema(description = "확인 주체 — BRAND(브랜드 확인) · AUTO(자동 확인)", nullable = true) String confirmedBy,
            @Schema(example = "자동 확인", nullable = true) String confirmedByLabel,
            @Schema(description = "제출 기한 = 입금일 + 5일(주말 · 공휴일 포함 · 1222 S-4) — 지나도 올릴 수 있다. D-day 는 화면이 센다",
                    example = "2026-10-19", nullable = true) LocalDate submitDueDate,
            @Schema(description = "미제출 — 기한이 지나도록 한 번도 올리지 않았다. 상태값은 PENDING_INPUT 그대로 · 반려는 기한이 지나도 false")
            boolean submitOverdue
    ) {
    }

    @Schema(name = "CreatorSettlementTaxInvoiceRecipient", description = "공급받는자 — 공구 브랜드의 사업자등록 정보(빈 값은 null). 작성일자는 발행 당일")
    public record Recipient(@Schema(description = "상호", nullable = true) String name,
                            @Schema(description = "대표자", nullable = true) String representative,
                            @Schema(description = "사업자등록번호", nullable = true) String registrationNumber,
                            @Schema(description = "사업장 주소", nullable = true) String address,
                            @Schema(description = "업태", nullable = true) String businessCondition,
                            @Schema(description = "세금계산서 수신 이메일", nullable = true) String taxEmail) {
    }

    @Schema(name = "CreatorSettlementItems")
    public record Items(@Schema(description = "명세 미리보기 5건 · 주문번호 내림차순") List<Item> preview, long totalCount,
                        @Schema(description = "확정 후만") boolean downloadAvailable) {
    }

    @Schema(name = "CreatorSettlementItem", description = "명세 행 — 소비자 열 없음")
    public record Item(
            String orderNumber,
            String productName,
            @Schema(nullable = true) String optionName,
            int quantity,
            int settledQuantity,
            long paidAmount,
            SettlementItemStatus status,
            String statusLabel,
            long settledAmount,
            @Schema(description = "리워드율(%) — %로 서명한 계약만 · 1개당 금액으로 적은 계약이면 null", example = "10.0", nullable = true) BigDecimal rewardRate,
            @Schema(description = "1개당 리워드(원)", example = "2000") long unitReward,
            @Schema(description = "내 리워드") long rewardAmount
    ) {
    }

    // ------------------------------------------------------------------ 세금계산서 제출(3-1)

    @Schema(name = "CreatorTaxInvoiceSubmitResponse")
    public record TaxInvoiceSubmitResponse(Long settlementId, TaxInvoice taxInvoice) {
    }

    @Schema(name = "CreatorCashReceiptSubmitResponse")
    public record CashReceiptSubmitResponse(Long settlementId, CashReceipt cashReceipt) {
    }
}
