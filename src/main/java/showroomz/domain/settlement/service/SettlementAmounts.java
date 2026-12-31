package showroomz.domain.settlement.service;

import showroomz.domain.member.creator.type.CreatorBusinessType;

/**
 * 산식 결과(44 어드민 설계서 2-4) — 정산 행의 금액 컬럼과 1:1. {@link SettlementCalculator#verify}가 2-6 검산을 본다.
 *
 * @param brandClawbackAmount     이번 정산에 실제 반영한 브랜드 측 차감(0 바닥 · 남은 금액은 {@link #brandClawbackCarryover})
 * @param rewardClawbackAmount    이번 정산에 실제 반영한 인플루언서 측 차감(리워드 한도 · 남은 금액은 {@link #rewardClawbackCarryover})
 * @param creatorBaseAmount       차감 후 리워드 = 원천징수 · 인플루언서 부가세의 기준
 * @param brandClawbackCarryover  다음 정산으로 넘길 브랜드 측 차감(6-2 이월)
 * @param rewardClawbackCarryover 다음 정산으로 넘길 인플루언서 측 차감(6-2 이월)
 */
public record SettlementAmounts(SettlementRates rates, CreatorBusinessType businessType,
                                long confirmedSalesAmount, long pgFeeAmount, long platformFeeAmount,
                                long rewardAmount, long rewardVatAmount, long reshipFeeAmount,
                                long consumerDeliveryFeeAmount, long brandClawbackAmount, long brandPayoutAmount,
                                long rewardClawbackAmount, long creatorBaseAmount, long withholdingIncomeAmount,
                                long withholdingLocalAmount, long withholdingAmount, long creatorVatAmount,
                                long creatorPayoutAmount, long platformShareAmount,
                                long brandClawbackCarryover, long rewardClawbackCarryover,
                                long returnDeductionFeeAmount, long freightAdjustmentAmount) {

    /** 1021 이전 모양 — 최초 배송비 · 운임 정산 0(테스트 · 저장 행 재구성용). */
    public SettlementAmounts(SettlementRates rates, CreatorBusinessType businessType,
                             long confirmedSalesAmount, long pgFeeAmount, long platformFeeAmount,
                             long rewardAmount, long rewardVatAmount, long reshipFeeAmount,
                             long consumerDeliveryFeeAmount, long brandClawbackAmount, long brandPayoutAmount,
                             long rewardClawbackAmount, long creatorBaseAmount, long withholdingIncomeAmount,
                             long withholdingLocalAmount, long withholdingAmount, long creatorVatAmount,
                             long creatorPayoutAmount, long platformShareAmount,
                             long brandClawbackCarryover, long rewardClawbackCarryover) {
        this(rates, businessType, confirmedSalesAmount, pgFeeAmount, platformFeeAmount, rewardAmount, rewardVatAmount,
                reshipFeeAmount, consumerDeliveryFeeAmount, brandClawbackAmount, brandPayoutAmount, rewardClawbackAmount,
                creatorBaseAmount, withholdingIncomeAmount, withholdingLocalAmount, withholdingAmount, creatorVatAmount,
                creatorPayoutAmount, platformShareAmount, brandClawbackCarryover, rewardClawbackCarryover, 0, 0);
    }

    /**
     * 브랜드 입금 금액(AI-31 · 결정 7-40) = 브랜드 몫 + 원천징수액. 원천세는 브랜드가 신고 · 납부하므로 뗀 세금을 브랜드 정산금과 함께 한 번에
     * 보낸다. 브랜드 지급 행 금액이 이 값이다. 사업자 인플루언서는 원천징수액이 0이라 브랜드 몫과 같다.
     */
    public long brandDepositAmount() {
        return brandPayoutAmount + withholdingAmount;
    }

    /** 「차감 전 브랜드 수취액」 — 07b D3-b · 파트너 분해. */
    public long brandPayoutBeforeClawback() {
        return brandPayoutAmount + brandClawbackAmount;
    }
}
