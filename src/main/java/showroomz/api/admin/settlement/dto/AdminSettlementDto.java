package showroomz.api.admin.settlement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import showroomz.api.admin.settlement.type.AdminPayoutAccountSource;
import showroomz.api.admin.settlement.type.AdminTaxInvoiceVerifyResult;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementActorType;
import showroomz.domain.settlement.type.SettlementConfirmReason;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.SettlementItemStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.SettlementTone;
import showroomz.global.dto.PaginationInfo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 어드민 정산 관리(07a · 07b) 응답 — 44 어드민 설계서 7절. 숫자는 정산 행의 스냅샷이고 파트너센터 · 스튜디오와 <b>같은 행</b>을 읽는다.
 * 어드민만 보는 값 — 계좌 전체 · 처리 이력 · 수취자 행 전량 · 재지급 횟수.
 */
public final class AdminSettlementDto {

    private AdminSettlementDto() {
    }

    // ------------------------------------------------------------------ 7-1 목록 · 7-2 툴바 · 7-3 요약

    @Schema(name = "AdminSettlementListResponse",
            description = "목록 — 정산 탭은 content = AdminSettlementListItem. 증빙 탭은 AdminSettlementEvidenceItem(문서 1건) · 현금영수증 미제출 탭은 AdminSettlementCashReceiptOverdueItem(미제출 1건) · 차감 탭은 AdminSettlementClawbackItem(차감 번호 1건)")
    public record ListResponse<T>(
            List<T> content,
            PaginationInfo pageInfo,
            @Schema(description = "합계 행 — 전체 탭만 · 지급 예정 · 지급 완료 · 지급 실패만 합산(정산 확인 중 · 조정 협의 제외)",
                    nullable = true) Footer footer,
            @Schema(description = "탭 툴바 — 조정 협의 · 지급 실패 · 증빙 · 현금영수증 미제출 · 차감 탭", nullable = true) Toolbar toolbar) {
    }

    @Schema(name = "AdminSettlementListItem")
    public record ListItem(
            Long settlementId,
            @Schema(example = "STL-2609-006") String settlementNumber,
            Long groupBuyId,
            @Schema(example = "여름 수분 세럼 공구") String groupBuyTitle,
            Long marketId,
            @Schema(example = "벨라코스") String brandName,
            Long creatorId,
            @Schema(example = "소연 쇼룸") String showroomName,
            CreatorBusinessType creatorBusinessType,
            LocalDateTime periodStartAt,
            LocalDateTime periodEndAt,
            long confirmedSalesAmount,
            long brandPayoutAmount,
            long creatorPayoutAmount,
            @Schema(description = "어드민은 지급 실패(PAYOUT_FAILED)를 접지 않는다") SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            @Schema(description = "「일정」 열 — 상태별 다음 날짜", nullable = true) LocalDateTime scheduleAt,
            @Schema(description = "REVIEW_DUE · AGREEMENT_DUE · PAYOUT_DUE · PAID_AT · FAILED_AT", example = "REVIEW_DUE")
            String scheduleKind) {
    }

    @Schema(name = "AdminSettlementFooter")
    public record Footer(long count, long confirmedSalesAmount, long brandPayoutAmount, long pgFeeAmount,
                         long creatorPayoutAmount, long withholdingAmount, long creatorVatAmount, long rewardVatAmount,
                         long platformFeeAmount) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "AdminSettlementToolbar", description = "탭마다 채우는 칸이 다르다 — 값이 있는 칸만 내려간다")
    public record Toolbar(
            @Schema(description = "[조정 협의] 보류 합계 = 확정 거래액 합") Long heldAmount,
            @Schema(description = "[조정 협의] 가장 이른 합의 기한") LocalDateTime earliestDeadlineAt,
            @Schema(description = "[지급 실패] 미지급 합계") Long undeliveredAmount,
            @Schema(description = "[지급 실패] 실패 수취자 — 「인플루언서 2 · 브랜드 1」") String failedPayeeLabel,
            @Schema(description = "[지급 실패] 최장 경과일") Long elapsedDays,
            @Schema(description = "[증빙 · 현금영수증 미제출 · 차감] 건수") Long count,
            @Schema(description = "[증빙] 운영자 조치 필요(확인 대기 + 발행 대기)") Long operatorActionCount,
            @Schema(description = "[증빙] 지급을 막는 문서 수") Long payoutBlockedCount,
            @Schema(description = "[차감] 미회수 건수") Long unrecoverableCount,
            @Schema(description = "[차감] 미회수 금액") Long unrecoverableAmount,
            @Schema(description = "[지급 실패] 수취자별 실패 건수(통합 요청 C11) — failedPayeeLabel 의 구조값. 실패가 없는 수취자는 빠진다",
                    example = "{\"CREATOR\": 2, \"BRAND\": 1}") Map<SettlementPayee, Long> failedPayeeCounts,
            @Schema(description = "[증빙] 대조 대기 — 인플루언서 세금계산서 확인 대기(어-24 · operatorActionCount 의 한 부분)")
            Long verifyPendingCount,
            @Schema(description = "[증빙] 발행 대기 — 수수료 세금계산서 발행 대기(어-24 · operatorActionCount 의 나머지)")
            Long issuePendingCount) {
    }

    @Schema(name = "AdminSettlementSummary")
    public record Summary(
            @Schema(description = "탭 숫자 — ALL · REVIEWING · ADJUSTING · PAYOUT_FAILED · EVIDENCE · CASH_RECEIPT_OVERDUE · CLAWBACK",
                    example = "{\"ALL\": 12, \"REVIEWING\": 3, \"ADJUSTING\": 1, \"PAYOUT_FAILED\": 1, \"EVIDENCE\": 0, \"CASH_RECEIPT_OVERDUE\": 0, \"CLAWBACK\": 0}")
            Map<String, Long> tabCounts,
            @Schema(description = "첫 화면 글자 줄의 숫자(68 계획 · AI-24) — TODO 처리할 일 · UPCOMING 지급할 정산 · PAID 지급 내역 · CLAWBACK 지급 뒤 환불. "
                    + "marketId 로 좁히면 함께 바뀐다", example = "{\"TODO\": 7, \"UPCOMING\": 5, \"PAID\": 8, \"CLAWBACK\": 3}")
            Map<String, Long> viewCounts,
            @Schema(description = "GNB 배지 = 전체 「처리할 일」 건수(홈 할 일과 같은 집합) — marketId 와 관계없이 전체",
                    example = "1") long gnbBadge) {
    }

    // ------------------------------------------------------------------ 7-4 상세

    @Schema(name = "AdminSettlementDetail")
    public record Detail(
            Long settlementId,
            @Schema(example = "STL-2609-006") String settlementNumber,
            SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            Overview overview,
            Stage stage,
            Breakdown breakdown,
            @Schema(description = "차감 반영(D3) — 이 정산에서 회수한 이전 회차 환불(없으면 [])") List<AppliedClawback> clawbacksApplied,
            @Schema(description = "조정 내역(D4) — 없으면 null", nullable = true) Adjustment adjustment,
            @Schema(description = "3자 분배 — 확정 전(REVIEWING · ADJUSTING) null(「확정 후 표시」)", nullable = true) Payouts payouts,
            @Schema(description = "계좌번호 마스킹 해제 상태(AF-2)") Unmask unmask,
            @Schema(description = "증빙 — 확정 시 생긴다(없으면 [])") List<TaxDocument> taxDocuments,
            @Schema(description = "원고료(고정 지급) — 계약 읽기 전용 · 정산 대상 아님", nullable = true) FixedFee fixedFee,
            Items items,
            Rail rail,
            Actions actions,
            @Schema(description = "처리 이력 — 최신순") List<History> history) {
    }

    @Schema(name = "AdminSettlementUnmask", description = "계좌번호 [마스킹 해제] 상태 — 「해제됨 · 처리자 · 시각 · N 후 잠금」")
    public record Unmask(@Schema(description = "해제 버튼 활성") boolean allowed, boolean unmasked, String operatorName,
                         java.time.LocalDateTime unmaskedAt, java.time.LocalDateTime expiresAt, Long remainingSeconds) {

        public static Unmask of(showroomz.api.admin.common.AdminPrivacySessions.View view) {
            return new Unmask(view.allowed(), view.unmasked(), view.operatorName(), view.unmaskedAt(), view.expiresAt(),
                    view.remainingSeconds());
        }
    }

    @Schema(name = "AdminSettlementUnmaskRequest")
    public record UnmaskRequest(
            @jakarta.validation.constraints.NotNull
            showroomz.domain.member.creator.type.CreatorPrivacyAccessReason reason) {
    }

    @Schema(name = "AdminSettlementOverview")
    public record Overview(
            Long groupBuyId,
            @Schema(example = "GB-20260814-041") String groupBuyNumber,
            @Schema(example = "여름 수분 세럼 공구") String groupBuyTitle,
            Long contractId,
            Long marketId,
            String brandName,
            Long creatorId,
            String showroomName,
            CreatorBusinessType creatorBusinessType,
            LocalDateTime periodStartAt,
            LocalDateTime periodEndAt,
            @Schema(description = "주문 완료 시각") LocalDateTime ordersClosedAt,
            @Schema(description = "정산 생성 시각") LocalDateTime createdAt,
            @Schema(description = "하위주문 수") long orderCount,
            @Schema(description = "종료 하위주문 수 — 정산은 전부 종료된 뒤 생기므로 orderCount 와 같다") long closedCount) {
    }

    @Schema(name = "AdminSettlementStage", description = "단계 줄 — 생성 · 확인 → (조정) → 확정 → 지급")
    public record Stage(
            @Schema(description = "REVIEW · ADJUSTMENT · CONFIRMED · PAID", example = "REVIEW") String current,
            @Schema(description = "조정 없이 확정됐다 — 「조정」 칸을 건너뜀으로") boolean adjustmentSkipped) {
    }

    @Schema(name = "AdminSettlementBreakdown", description = "금액 분해(두 축) — 요율은 정산 행의 스냅샷")
    public record Breakdown(BrandAxis brand, CreatorAxis creator,
                            @Schema(description = "플랫폼 몫") long platformShareAmount,
                            @Schema(description = "리워드율 표기(기-11 · 58 계획 5-18) — 계약 상품의 율이 하나면 「10%」, 여럿이면 「상품별」 · 1개당 금액으로 적은 계약이면 null",
                                    example = "10%", nullable = true) String rewardRateLabel,
                            @Schema(description = "1개당 리워드 × 반영 수량 — 1개당 금액으로 적은 계약만. %로 서명한 계약이면 []")
                            List<SettlementPartyDto.UnitReward> unitRewards) {
    }

    @Schema(name = "AdminSettlementReshipFee", description = "+ 재발송비 — 건수를 청구 종류별로 나눈다(58 계획 5-16)")
    public record ReshipFee(
            @Schema(example = "6000") long amount,
            @Schema(description = "합계 건수", example = "2") int count,
            @Schema(description = "교환 재발송(교환 요청 때 결제)", example = "1") long exchangeCount,
            @Schema(description = "반려 재발송", example = "1") long rejectCount,
            @Schema(description = "사유 번복 재발송", example = "0") long overturnCount) {
    }

    @Schema(name = "AdminSettlementFreightAdjustment", description = "± 운임 정산(1021 기-93) — 부호 있는 합 + 클레임별 줄(58 계획 5-17)")
    public record FreightAdjustment(
            @Schema(description = "부호 있음", example = "-3000") long amount,
            int count,
            List<FreightItem> items) {
    }

    @Schema(name = "AdminSettlementFreightItem")
    public record FreightItem(
            @Schema(description = "접수번호 — 요청 단위 행이면 null", example = "CLM-3021", nullable = true) String claimNumber,
            @Schema(description = "CHARGE_CONSUMER(소비자 부담 · +) · REFUND_CONSUMER(소비자 환급 · −)", example = "REFUND_CONSUMER")
            String direction,
            @Schema(description = "부호 있음", example = "-3000") long amount) {
    }

    @Schema(name = "AdminSettlementBrandAxis")
    public record BrandAxis(
            long grossOrderAmount,
            SettlementPartyDto.AmountCount cancel,
            @JsonProperty("return") @Schema(description = "반품 차감") SettlementPartyDto.AmountCount returned,
            SettlementPartyDto.AmountCount deliveryException,
            long confirmedSalesAmount,
            PgFee pgFee,
            PlatformFee platformFee,
            @Schema(description = "원래 리워드 — rewardAmount 와 다르면 합의로 바뀐 것") long originalRewardAmount,
            long rewardAmount,
            RateAmount rewardVat,
            ReshipFee reshipFee,
            long consumerDeliveryFee,
            @Schema(description = "+ 반품 시 차감한 배송비 — 무료배송 주문의 최초 배송비 + 반품 배송비(고정 금액) · 소비자 책임") SettlementPartyDto.AmountCount returnDeductionFee,
            @Schema(description = "± 운임 정산(1021 기-93) — 부호 있음") FreightAdjustment freightAdjustment,
            long payoutBeforeClawback,
            long clawbackAmount,
            @Schema(description = "브랜드 몫(차감 후)") long payoutAmount,
            @Schema(description = "원천세로 낼 돈 — 비사업자 인플루언서에게서 뗀 원천징수액. 브랜드가 신고 · 납부하므로 브랜드에게 함께 보낸다(AI-33 · 결정 7-40)")
            long withholdingAmount,
            @Schema(description = "브랜드에게 보낼 금액 = 브랜드 몫 + 원천세로 낼 돈 — 브랜드 지급 행 금액") long depositAmount) {
    }

    @Schema(name = "AdminSettlementCreatorAxis")
    public record CreatorAxis(
            CreatorBusinessType businessType,
            long rewardAmount,
            @Schema(description = "리워드 차감") long clawbackAmount,
            @Schema(description = "[비사업자] 원천징수 — 사업자는 null", nullable = true) Withholding withholding,
            @Schema(description = "[사업자] 부가세") long vatAmount,
            long payoutAmount,
            @Schema(description = "과세유형 스냅샷(12-10 2-1) — 사업자만", nullable = true) showroomz.domain.member.creator.type.CreatorTaxType taxType,
            @Schema(description = "증빙 유형(12-10 2-2) — 확정일 스냅샷. WITHHOLDING · TAX_INVOICE · CASH_RECEIPT(리워드 전액 · 부가세 구분 없음)")
            showroomz.domain.settlement.type.SettlementEvidenceType evidenceType) {
    }

    @Schema(name = "AdminSettlementWithholding")
    public record Withholding(long amount, BigDecimal incomeRate, BigDecimal localRate,
                              @Schema(description = "소득세 3% — 내림(12-10 2-2)") long incomeTaxAmount,
                              @Schema(description = "지방소득세 0.3% — 내림") long localTaxAmount,
                              @Schema(description = "원천징수의무자 — BRAND(소득세법 127조②) · SHOWROOMZ 가 위임받아 계산 · 공제") showroomz.domain.settlement.type.WithholdingAgent withholdingAgent) {
    }

    @Schema(name = "AdminSettlementRateAmount")
    public record RateAmount(BigDecimal rate, long amount) {
    }

    @Schema(name = "AdminSettlementPgFee")
    public record PgFee(BigDecimal rate, long amount,
                        @Schema(description = "요율이 잠정값인가(어-19) — PG 계약 요율 확정 전(settlement.pg-fee-rate-provisional). "
                                + "true 면 「잠정」 표시", example = "true") boolean provisional) {
    }

    @Schema(name = "AdminSettlementPlatformFee")
    public record PlatformFee(BigDecimal rate, long amount,
                              @Schema(description = "정상 요율(베타 종료 후) — 파트너 분해 「정상 2%」와 같은 값(어-19)", example = "0.02")
                              BigDecimal normalRate) {
    }

    @Schema(name = "AdminSettlementAppliedClawback")
    public record AppliedClawback(String clawbackNumber, String originSettlementNumber, String orderNumber,
                                  String productName, String reasonLabel, long brandAmount, long creatorAmount) {
    }

    @Schema(name = "AdminSettlementAdjustment", description = "조정 내역 — 이슈 설계서 AdjustmentSummary + 제안별 미리보기")
    public record Adjustment(
            Long adjustmentId,
            @Schema(description = "20b 이슈 — 어드민 스레드 이슈 탭으로 연다") Long threadId,
            @Schema(description = "OPEN · AGREED · EXPIRED · WITHDRAWN") String status,
            String statusLabel,
            @Schema(description = "SELLER · CREATOR") String requesterType,
            LocalDateTime openedAt,
            LocalDateTime deadlineAt,
            @Schema(nullable = true) Integer remainingBusinessDays,
            long originalRewardAmount,
            long maxRewardAmount,
            @Schema(nullable = true) Long agreedRewardAmount,
            @Schema(nullable = true) Long finalRewardAmount,
            @Schema(nullable = true) LocalDateTime closedAt,
            List<AdjustmentProposal> proposals) {
    }

    @Schema(name = "AdminSettlementAdjustmentProposal")
    public record AdjustmentProposal(
            Long proposalId,
            int seq,
            @Schema(description = "SELLER · CREATOR") String proposerType,
            String proposerName,
            LocalDateTime proposedAt,
            long rewardAmount,
            @Schema(nullable = true) String reason,
            @Schema(description = "PENDING · ACCEPTED · REJECTED · COUNTERED · CLOSED") String status,
            String statusLabel,
            @Schema(nullable = true) LocalDateTime respondedAt,
            @Schema(description = "이 금액으로 확정했다면") ProposalPreview preview) {
    }

    @Schema(name = "AdminSettlementProposalPreview")
    public record ProposalPreview(long creatorNetAmount, long brandPayoutAmount) {
    }

    @Schema(name = "AdminSettlementPayouts")
    public record Payouts(
            @Schema(description = "브랜드 · 인플루언서 · 플랫폼") List<Payout> rows,
            long pgFeeAmount,
            Check check) {
    }

    @Schema(name = "AdminSettlementPayout")
    public record Payout(
            Long payoutId,
            SettlementPayee payee,
            String payeeLabel,
            @Schema(example = "벨라코스") String payeeName,
            long amount,
            @Schema(nullable = true) String bankName,
            @Schema(description = "계좌 — 뒤 4자리만(AF-2) · [마스킹 해제] 중에는 전체. 스냅샷(브랜드는 확정 시점 · 인플루언서는 지시 시점)이 있으면 그것, 없으면 회원 정보의 현재 계좌", nullable = true)
            String accountNumber,
            @Schema(nullable = true) String accountHolder,
            @Schema(description = "SNAPSHOT(브랜드 확정 시점 · 인플루언서 지시 시점 스냅샷) · CURRENT_PROFILE(회원 정보 현재 값) · NONE", example = "SNAPSHOT")
            String accountSource,
            PayoutStatus status,
            String statusLabel,
            SettlementTone statusTone,
            @Schema(nullable = true) LocalDate dueDate,
            @Schema(nullable = true) LocalDateTime requestedAt,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(nullable = true) LocalDateTime failedAt,
            @Schema(nullable = true) String failCode,
            @Schema(nullable = true) String failReason,
            @Schema(nullable = true) String pgReference,
            @Schema(description = "재지급 횟수") int attempt,
            @Schema(description = "지시한 PG — TOSS · INICIS(시뮬레이터는 null · 60 이니시스 전환 계획서 D-12)", nullable = true, example = "INICIS")
            String pgProvider,
            @Schema(description = "PG 지급일 — 「{날짜} 지급 예정」(이니시스는 예정일 전 영업일에 지시하고 이 날 송금)", nullable = true)
            LocalDate pgPayoutDate,
            @Schema(description = "같은 지급 묶음으로 나간 정산 수(이 정산 포함) — 이니시스는 수취자 · 지급일마다 합계 1건으로 보낸다. 묶음 실패는 이 정산들을 "
                    + "함께 실패시킨다(60 이니시스 전환 계획서 6절). 묶음이 없으면 null", nullable = true, example = "2")
            Integer groupSettlementCount,
            @Schema(description = "회원 정보의 현재 계좌(어-21) — 재지급 모달 「현재 계좌로 다시 지급」의 대상. 스냅샷과 비교해 바뀌었는지 본다. "
                    + "플랫폼 행 · 등록 계좌 없음이면 null", nullable = true)
            ProfileAccount currentProfileAccount) {
    }

    @Schema(name = "AdminSettlementProfileAccount", description = "회원 정보의 현재 정산 계좌 — 계좌번호는 payouts 와 같은 규칙으로 가린다")
    public record ProfileAccount(String bankName, String accountNumber, String accountHolder) {
    }

    @Schema(name = "AdminSettlementPayoutCheck",
            description = "tfoot 검산 — 수취자 합(브랜드 행에 원천징수액 포함 · AI-31) + PG 수수료 = 확정 거래액 + 재발송비 + 소비자 배송비 + 반품 시 차감한 최초 배송비 ± 운임 정산")
    public record Check(long total, long inflowAmount, long confirmedSalesAmount, long withholdingAmount,
                        boolean balanced) {
    }

    @Schema(name = "AdminSettlementTaxDocument")
    public record TaxDocument(Long documentId, String type, String typeLabel, String direction, String counterpartyName,
                              long supplyAmount, long vatAmount, long totalAmount, String status, String statusLabel,
                              @Schema(description = "앞 8 · 뒤 4 마스킹") String approvalNumber, LocalDate issuedDate,
                              LocalDate dueDate, LocalDateTime submittedAt, LocalDateTime verifiedAt,
                              @Schema(description = "반려 사유 코드 — V240 이전 반려만(AMOUNT_MISMATCH · RECIPIENT_MISMATCH · NOT_FOUND) · "
                                      + "이후 반려는 null 이고 rejectReasonLabel 에 사유 텍스트", nullable = true) String rejectReason,
                              @Schema(description = "반려 사유 — 운영자가 입력한 텍스트(이전 반려는 3종 라벨)", nullable = true)
                              String rejectReasonLabel, String fileName, TaxDocumentActions actions,
                              @Schema(description = "공급받는자 — 인플루언서 세금계산서 · 현금영수증 = 공구 브랜드(2026-12-08) · 수수료 세금계산서 = 운영사"
                                      + "(company.*). 원천징수영수증은 null", nullable = true) Recipient recipient,
                              @Schema(description = "발행 방식(통합 요청 C10) — SYSTEM: 시스템이 만든다(원천징수영수증) · MANUAL: 사람이 발행하고 "
                                      + "승인번호 · 파일을 등록한다(인플루언서 세금계산서 = 인플루언서 · 수수료 세금계산서 = 운영자)",
                                      example = "MANUAL") String issueMethod,
                              @Schema(description = "확인 처리자 이름(어-23) — 확인 전 · 시스템 처리면 null", nullable = true)
                              String verifiedByName,
                              @Schema(description = "현금영수증 미제출(1222 S-4) — 제출 기한(dueDate)이 지나도록 한 번도 올리지 않았다. statusLabel 도 "
                                      + "「미제출」 · status 는 PENDING_INPUT 그대로") boolean submitOverdue,
                              @Schema(description = "운영자가 현금영수증을 마지막으로 요청한 시각(68 계획 · AI-27) — 없으면 null", nullable = true)
                              LocalDateTime receiptRequestedAt,
                              @Schema(description = "수정세금계산서만(68 계획 · AI-25) — 처음 세금계산서와 환불", nullable = true) CreditBasis creditBasis,
                              @Schema(description = "[현금영수증] 확인 주체 — BRAND(브랜드 확인) · AUTO(2영업일 지나 자동 확인). 확인 전 · 다른 문서는 null",
                                      example = "BRAND", nullable = true) String confirmedBy,
                              @Schema(description = "[현금영수증] 자동 확인 예정 시각 = 제출일 + 2영업일 끝 — 제출 전 · 다른 문서는 null", nullable = true)
                              LocalDateTime autoConfirmAt,
                              @Schema(description = "[인플루언서 세금계산서] 공급자(인플루언서) 사업자등록번호 — 홈택스 조회용. 다른 문서는 null",
                                      example = "123-45-67890", nullable = true) String supplierRegistrationNumber) {
    }

    @Schema(name = "AdminSettlementCreditBasis", description = "수정세금계산서를 홈택스에서 발행할 때 적는 값 — 사유 「공급가액 변동」 · 작성일자 = 환불한 날 · 비고 = 처음 작성일")
    public record CreditBasis(@Schema(description = "처음 세금계산서 승인번호 — 발행에 필요해 가리지 않는다", nullable = true) String originalApprovalNumber,
                              @Schema(description = "처음 세금계산서 작성일 — 아직 등록하지 않았으면 null", nullable = true) LocalDate originalIssuedDate,
                              @Schema(example = "CLW-0002") String clawbackNumber,
                              @Schema(description = "환불한 날 = 수정세금계산서 작성일자") LocalDate refundedOn,
                              @Schema(description = "환불 금액") long refundAmount) {
    }

    @Schema(name = "AdminSettlementTaxRecipient", description = "세금계산서 공급받는자 — 인플루언서 건은 공구 브랜드 가입 정보, 브랜드 건은 운영사(company.*)")
    public record Recipient(@Schema(example = "쇼룸즈", nullable = true) String name,
                            @Schema(nullable = true) String representative,
                            @Schema(nullable = true) String registrationNumber,
                            @Schema(nullable = true) String address,
                            @Schema(description = "세금계산서 수신 이메일 — 미설정이면 null", nullable = true) String taxEmail,
                            @Schema(description = "업태 — 인플루언서 건(브랜드)만 · 운영사는 null", nullable = true) String businessCondition,
                            @Schema(description = "품목 — 인플루언서 건만 「공동구매 리워드 (공동구매명)」", nullable = true) String itemName) {
    }

    @Schema(name = "AdminSettlementTaxDocumentActions")
    public record TaxDocumentActions(boolean canVerify, boolean canRegister,
                                     @Schema(description = "[현금영수증 요청] — 제출 기한이 지났는데 한 번도 올리지 않았다") boolean canRequestReceipt) {
    }

    @Schema(name = "AdminSettlementFixedFee")
    public record FixedFee(Long contractId, @Schema(nullable = true) Integer amount, @Schema(nullable = true) String trigger,
                           @Schema(nullable = true) String triggerLabel) {
    }

    @Schema(name = "AdminSettlementItems")
    public record Items(long total, int returnCount, @Schema(description = "교환 재발송 건수") int exchangeCount,
                        @Schema(description = "최근 5건 — 주문번호 내림차순. 전체는 GET …/items") List<Item> rows,
                        ItemsFooter footer) {
    }

    @Schema(name = "AdminSettlementItemsFooter")
    public record ItemsFooter(long paidAmount, long settledAmount,
                              @Schema(description = "항목 리워드 합") long itemRewardTotal,
                              @Schema(description = "정산 리워드 — 합의로 바뀌었으면 항목 합과 다르다") long rewardAmount) {
    }

    @Schema(name = "AdminSettlementItem")
    public record Item(
            Long itemId,
            Long orderId,
            Long deliveryGroupId,
            String orderNumber,
            @Schema(nullable = true) String subOrderNumber,
            @Schema(description = "소비자 이름 마스킹") String consumerNameMasked,
            String productName,
            @Schema(nullable = true) String optionName,
            int quantity,
            int returnedQuantity,
            int settledQuantity,
            long unitPrice,
            long paidAmount,
            SettlementItemStatus status,
            String statusLabel,
            long settledAmount,
            @Schema(description = "리워드율(%) — %로 서명한 계약만 · 1개당 금액으로 적은 계약이면 null", example = "10.0", nullable = true) BigDecimal rewardRate,
            @Schema(description = "1개당 리워드(원)", example = "2000") long unitReward,
            long rewardAmount) {
    }

    @Schema(name = "AdminSettlementRail", description = "우 레일 — 상태 · 금액 · 날짜 · 보류 사유 · 지급 실패")
    public record Rail(
            SettlementStatus status,
            String statusLabel,
            SettlementTone statusTone,
            long confirmedSalesAmount,
            long brandPayoutAmount,
            long creatorPayoutAmount,
            LocalDateTime reviewDueAt,
            @Schema(description = "조정 협의 합의 기한", nullable = true) LocalDateTime deadlineAt,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(nullable = true) SettlementConfirmReason confirmReason,
            @Schema(nullable = true) String confirmReasonLabel,
            @Schema(nullable = true) LocalDate payoutDueDate,
            @Schema(description = "지급 예정일 근거 — 「자동 확정 10.06 + 3영업일 · 10.09 한글날 제외」", nullable = true)
            String payoutBasis,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(description = "지급 보류 사유(인플루언서 행) — 확정 전 · 보류 없음이면 []") List<BlockReason> blockReasons,
            @Schema(description = "지급 실패 행 — PAYOUT_FAILED 일 때 첫 실패 행", nullable = true) FailedPayout failedPayout,
            @Schema(description = "이용 정지로 지급이 보류된 수취자(통합 요청 C9) — BRAND · CREATOR. 둘 다면 브랜드. 정지 보류가 없으면 null",
                    nullable = true, example = "BRAND") SettlementPayee suspensionPayee,
            @Schema(description = "그 정지의 사유 라벨 — 브랜드 상세 sanction.reasonLabel 과 같다", nullable = true, example = "정산 정보 불일치")
            String suspensionReasonLabel,
            @Schema(description = "정지 처리자 이름", nullable = true) String suspendedByName,
            @Schema(description = "정지 시각", nullable = true) LocalDateTime suspendedAt) {
    }

    @Schema(name = "AdminSettlementBlockReason")
    public record BlockReason(@Schema(example = "RESIDENT_NUMBER_MISSING") String code,
                              @Schema(example = "주민등록번호 미등록") String label) {
    }

    @Schema(name = "AdminSettlementFailedPayout")
    public record FailedPayout(Long payoutId, SettlementPayee payee, String payeeLabel, long amount,
                               LocalDateTime failedAt, @Schema(nullable = true) String failCode,
                               @Schema(nullable = true) String failReason, int attempt,
                               @Schema(description = "재지급 상한") int retryLimit) {
    }

    @Schema(name = "AdminSettlementActions", description = "버튼 — 판정은 서버 한 곳 · 커맨드가 다시 검사한다")
    public record Actions(
            @Schema(description = "PAYOUT_FAILED ∧ 실패 행 재지급 횟수 < 상한") boolean canRedistribute,
            @Schema(description = "인플루언서 세금계산서 확인 대기(SUBMITTED) — 증빙 단계 전까지 false") boolean canVerifyInvoice,
            @Schema(description = "수수료 세금계산서 발행 대기(PENDING_ISSUE) — 증빙 단계 전까지 false") boolean canRegisterBrandInvoice,
            @Schema(description = "확정 후(REVIEWING · ADJUSTING 아님)") boolean canDownloadStatement) {
    }

    @Schema(name = "AdminSettlementHistory")
    public record History(SettlementEventType eventType, String label, SettlementActorType actorType,
                          @Schema(description = "시스템 · PG · 운영자 이름 · 브랜드명 · 쇼룸명") String actorLabel,
                          @Schema(nullable = true) String detail, LocalDateTime occurredAt) {
    }

    // ------------------------------------------------------------------ 7-9 by-thread · 7-5 M3

    @Schema(name = "AdminSettlementByThread", description = "20b 이슈 패널의 「정산 영향 · 진행 단계」 보강 — 7-4 의 rail + adjustment")
    public record ByThread(Long settlementId, String settlementNumber, Rail rail, Adjustment adjustment) {
    }

    @Schema(name = "AdminSettlementVerifyRequest",
            description = "M4 사업자 세금계산서 확인 — 올라온 파일을 홈택스 「제3자 전자(세금)계산서 조회」로 확인하고 승인 / 반려한다(2026-12-09)")
    public record VerifyRequest(
            @NotNull @Schema(description = "APPROVE(승인 — 인플루언서 몫 지급 예정 = 승인일 + N영업일) · REJECT(반려)",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "APPROVE")
            AdminTaxInvoiceVerifyResult result,
            @Size(max = 500) @Schema(description = "반려 사유 — REJECT 면 필수(1 ~ 500자) · 스튜디오에 그대로 보인다", nullable = true,
                    example = "공급받는자 상호가 브랜드 사업자등록증과 다릅니다.")
            String rejectReason,
            @Schema(description = "파일에서 읽은 국세청 승인번호(선택 · APPROVE 일 때만 저장) — YYYYMMDD-NNNNNNNN-NNNNNNNN", nullable = true,
                    example = "20261210-41000000-12345678")
            String approvalNumber) {
    }

    // ------------------------------------------------------------------ 7-2 증빙 탭

    @Schema(name = "AdminSettlementEvidenceItem",
            description = "증빙 탭 행 = 문서 1건(정산 1건에 2건일 수 있다) · 처리 끝(확인 · 발행 · 생성 완료)은 뺀다. "
                    + "비사업자 주민번호 미등록은 문서가 아니라 보류 사유지만 type = RESIDENT_NUMBER_MISSING 가상 행으로 함께 내린다")
    public record EvidenceItem(
            @Schema(description = "문서 id — 가상 행(주민번호 미등록)은 null", nullable = true) Long documentId,
            Long settlementId,
            String settlementNumber,
            String groupBuyTitle,
            @Schema(description = "조치할 상대 — 인플루언서 건은 쇼룸명 · 브랜드 건은 브랜드명") String counterpartyName,
            CreatorBusinessType creatorBusinessType,
            @Schema(description = "CREATOR_TAX_INVOICE · CREATOR_CASH_RECEIPT · BRAND_TAX_INVOICE · BRAND_TAX_INVOICE_CREDIT · WITHHOLDING_RECEIPT · RESIDENT_NUMBER_MISSING")
            String type,
            String typeLabel,
            @Schema(example = "인플루언서 → 플랫폼") String direction,
            @Schema(description = "인플루언서 입력 시각", nullable = true) LocalDateTime inputAt,
            @Schema(description = "기한 — 수수료 세금계산서 발행 기한 · 인플루언서 현금영수증 제출 기한", nullable = true) LocalDate dueAt,
            @Schema(description = "문서 상태 · 가상 행은 WAITING_CREATOR") String status,
            String statusLabel,
            @Schema(description = "BLOCKING(인플루언서 몫 지급을 막는다) · NONE") String payoutImpact,
            @Schema(description = "현금영수증 미제출 — 기한이 지나도록 한 번도 올리지 않았다(statusLabel 「미제출」)") boolean submitOverdue,
            @Schema(description = "인플루언서 세금계산서 확인 기한 — 제출 + 3영업일 23:59:59. 확인 대기가 아니면 null", nullable = true)
            java.time.LocalDateTime verifyDueAt,
            @Schema(description = "확인 기한이 지났는가", example = "false") boolean verifyOverdue) {
    }

    @Schema(name = "AdminSettlementCashReceiptOverdueItem", description = "현금영수증 미제출 탭 행 = 미제출 1건(1222 S-4 ⑦) — 오래 지난 순. "
            + "인플루언서가 파일을 올리면 빠진다. 연락처는 인플루언서 상세(creatorId)에서 본다")
    public record CashReceiptOverdueItem(
            Long documentId,
            Long settlementId,
            @Schema(example = "STL-2610-004") String settlementNumber,
            Long groupBuyId,
            @Schema(example = "여름 수분 세럼 공구") String groupBuyTitle,
            Long marketId,
            @Schema(example = "벨라코스") String brandName,
            Long creatorId,
            @Schema(example = "소연 쇼룸") String showroomName,
            @Schema(description = "현금영수증 금액 = 리워드 전액", example = "200000") long amount,
            @Schema(description = "인플루언서 몫 입금일", example = "2026-10-14", nullable = true) LocalDate paidDate,
            @Schema(description = "제출 기한", example = "2026-10-19") LocalDate submitDueDate,
            @Schema(description = "지난 일수 — 기한 다음 날이 1", example = "1") long overdueDays) {
    }

    @Schema(name = "AdminSettlementClawbackItem",
            description = "차감 탭 행 = 차감 번호 1건(측별 행을 한 줄로 합친다 · 상태가 다르면 측별로 따로 내린다)")
    public record ClawbackItem(
            @Schema(example = "CLW-0003") String clawbackNumber,
            Long originSettlementId,
            @Schema(example = "STL-2609-002") String originSettlementNumber,
            @Schema(nullable = true) String orderNumber,
            @Schema(nullable = true) String productName,
            String brandName,
            String showroomName,
            @Schema(example = "구매확정 후 하자") String reasonLabel,
            @Schema(description = "환불 상품 금액분") long refundAmount,
            @Schema(description = "브랜드 측 차감(이월 포함 합)") long brandAmount,
            @Schema(description = "인플루언서 측 차감(이월 포함 합)") long creatorAmount,
            @Schema(description = "PENDING · APPLIED · UNRECOVERABLE(청구 전) · CLAIMED(입금 대기) · RECOVERED(입금 완료) — 이월 중이면 PENDING",
                    nullable = true) String brandStatus,
            @Schema(nullable = true) String brandStatusLabel,
            @Schema(nullable = true) String creatorStatus,
            @Schema(nullable = true) String creatorStatusLabel,
            @Schema(description = "반영된 정산(마지막)", nullable = true) String appliedSettlementNumber,
            @Schema(description = "미회수 사유 — 인플루언서 탈퇴 · 브랜드 탈퇴", nullable = true) String unrecoverableReasonLabel,
            LocalDateTime createdAt,
            @Schema(description = "브랜드에 청구한 날 — [청구 완료 처리]를 한 차감만", example = "2027-01-12", nullable = true)
            java.time.LocalDate claimedOn,
            @Schema(description = "청구한 방법", example = "운영팀 채널 · 메일로 입금 계좌 안내", nullable = true) String claimMethod,
            @Schema(description = "할 일로 다시 올라오는 날 — 청구한 날 + 14일이 지나도 입금 대기면 그다음 날부터 「다시 확인」 할 일이 된다. 차감에는 자동 알림이 "
                    + "없다. 입금 대기(`CLAIMED`)일 때만", example = "2027-01-27", nullable = true) java.time.LocalDate recheckOn) {
    }

    @Schema(name = "AdminSettlementManualPayoutRequest", description = "[지급 완료 처리](68 계획 · AI-4)")
    public record ManualPayoutRequest(
            @jakarta.validation.constraints.NotNull @Schema(description = "보낸 날 — 오늘이나 그 전", example = "2027-01-12")
            java.time.LocalDate remittedOn,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 100)
            @Schema(description = "참조번호 — PG 관리자 화면의 송금 번호 등", example = "INI-20270112-0042") String reference) {
    }

    @Schema(name = "AdminSettlementClawbackClaimRequest", description = "[청구 완료 처리](68 계획 · AI-5)")
    public record ClawbackClaimRequest(
            @jakarta.validation.constraints.NotNull @Schema(description = "청구한 날 — 오늘이나 그 전", example = "2027-01-12")
            java.time.LocalDate claimedOn,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 100)
            @Schema(description = "청구한 방법", example = "운영팀 채널 · 메일로 입금 계좌 안내") String method) {
    }

    @Schema(name = "AdminSettlementClawbackRecoveredRequest", description = "[입금 완료 처리](68 계획 · AI-5)")
    public record ClawbackRecoveredRequest(
            @jakarta.validation.constraints.NotNull @Schema(description = "입금된 날 — 오늘이나 그 전", example = "2027-01-20")
            java.time.LocalDate depositedOn) {
    }

    @Schema(name = "AdminSettlementRedistributeRequest")
    public record RedistributeRequest(
            @NotNull @Schema(description = "CURRENT_PROFILE(회원 정보의 현재 계좌로 다시 스냅샷) · PREVIOUS(지난 지시의 계좌 그대로) — 운영자는 계좌를 입력하지 않는다",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "CURRENT_PROFILE")
            AdminPayoutAccountSource accountSource) {
    }
}
