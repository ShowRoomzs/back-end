package showroomz.domain.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.CreatorTaxType;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.SettlementEvidenceType;
import showroomz.domain.settlement.type.SettlementPayee;

import java.time.LocalDateTime;

/**
 * 확정 시점 세무 스냅샷(개편정리 업데이트 2026-12-10 2-2 · 2-3 「적용 기준 = 정산 확정일에 승인된 값 · 소급 없음」).
 *
 * <p>생성 때 적은 사업자 여부 · 과세유형은 잠정값이다. 확정할 때 인플루언서의 지금 값(사업자 여부 · 과세유형은 승인으로만 바뀐다 — 온보딩 과세유형은
 * 확인 전에도 신고값을 쓴다)으로 다시 적고, 증빙 유형이 달라졌으면 리워드 이하(원천징수 · 인플루언서 부가세 · 실지급)를 다시 계산한다. 리워드 ·
 * 수수료 · 차감은 그대로라 브랜드 수취액은 바뀌지 않는다. 확정 뒤에 바뀐 값은 다음 정산부터다.
 *
 * <p>계좌는 따로 스냅샷하지 않는다 — 지급 예정 정산이 있으면 계좌 변경을 받지 않으므로(2-3 계좌 잠금) 확정 시점 계좌가 그대로 지급 계좌다.
 */
@Component
@RequiredArgsConstructor
public class SettlementTaxProfileSnapshot {

    private final SettlementCalculator calculator;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementHistoryRecorder historyRecorder;
    private final WithholdingRateSchedule withholdingRates;

    /**
     * 확정 트랜잭션 안에서 상태 전이 <b>전</b>에 부른다. 금액이 바뀌면 수취자 행 금액도 맞춘다 — 그 UPDATE 가 영속성 컨텍스트를 비우므로
     * 호출자는 {@code true} 를 받으면 정산을 다시 읽는다.
     *
     * @return 금액을 다시 계산했으면 true
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean apply(Settlement settlement, LocalDateTime at) {
        return apply(settlement, at, null);
    }

    /**
     * {@code payDate} 가 있으면 원천징수 세율도 그날 기준으로 다시 본다(AI-29) — 확정으로 정해진 지급 예정일의 세율이 생성 때와 다르면
     * 리워드 이하를 다시 계산한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean apply(Settlement settlement, LocalDateTime at, java.time.LocalDate payDate) {
        Creator creator = settlement.getCreator();
        CreatorBusinessType businessType = creator.getBusinessType() == null
                ? CreatorBusinessType.INDIVIDUAL : creator.getBusinessType();
        CreatorTaxType taxType = businessType == CreatorBusinessType.BUSINESS ? creator.getTaxType() : null;
        SettlementEvidenceType evidenceType = SettlementEvidenceType.of(businessType, taxType);

        SettlementEvidenceType before = settlement.getEvidenceTypeOrDefault();
        boolean rateChanged = false;
        if (payDate != null && businessType != CreatorBusinessType.BUSINESS) {
            WithholdingRateSchedule.Rate rate = withholdingRates.rateOn(payDate);
            if (!rate.sameAs(settlement.getWithholdingIncomeRate(), settlement.getWithholdingLocalRate())) {
                settlement.applyWithholdingRates(rate.income(), rate.local());
                rateChanged = true;
            }
        }
        boolean recalculate = businessType != settlement.getCreatorBusinessType() || evidenceType != before
                || rateChanged;
        long payoutBefore = settlement.getCreatorPayoutAmount();
        SettlementAmounts amounts = null;
        if (recalculate) {
            amounts = calculator.recalculateForTaxProfile(settlement, businessType, evidenceType);
            settlement.applyAmounts(amounts);
        }
        settlement.applyTaxProfile(businessType, taxType, evidenceType, at);
        if (!recalculate) {
            return false;
        }
        Long settlementId = settlement.getId();
        historyRecorder.recordBySystem(settlementId, SettlementEventType.TAX_PROFILE_APPLIED,
                (rateChanged ? "지급 예정일 %s 기준 원천징수 %s · ".formatted(payDate,
                        WithholdingRateSchedule.label(settlement.getWithholdingIncomeRate()
                                .add(settlement.getWithholdingLocalRate()))) : "")
                        + "확정일 기준 증빙 %s → %s · 인플루언서 실지급 %,d → %,d".formatted(before.getLabel(),
                        evidenceType.getLabel(), payoutBefore, amounts.creatorPayoutAmount()), at);
        // 수취자 행 UPDATE 가 정산 엔티티 변경을 먼저 flush 한다(합의 재계산과 같은 순서).
        payoutRepository.updateAmountBeforeConfirm(settlementId, SettlementPayee.BRAND, amounts.brandDepositAmount());
        payoutRepository.updateAmountBeforeConfirm(settlementId, SettlementPayee.CREATOR, amounts.creatorPayoutAmount());
        payoutRepository.updateAmountBeforeConfirm(settlementId, SettlementPayee.PLATFORM, amounts.platformShareAmount());
        return true;
    }
}
