package showroomz.domain.settlement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.domain.settlement.type.SettlementPayee;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 지급 직전 원천징수 재계산(AI-29 ② · 68 계획 3-1) — 다시 보내기 · 보류 해제 등으로 실제 지급일이 세율 경계를 넘으면, 인플루언서 · 브랜드 행을
 * 지시하기 전에 그날 세율로 다시 계산한다.
 *
 * <p>원천징수의 기준은 인플루언서에게 리워드를 <b>지급하는 날</b>이다. 그래서 인플루언서 행이 아직 지시 전일 때만 바꾸고, 원천징수액을 실어 보내는
 * 브랜드 행이 이미 지시 · 지급됐으면 금액이 어긋나므로 바꾸지 않고 이력만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithholdingRateRefresher {

    private static final Set<PayoutStatus> NOT_REQUESTED = EnumSet.of(PayoutStatus.WAITING, PayoutStatus.HELD,
            PayoutStatus.BLOCKED, PayoutStatus.SCHEDULED, PayoutStatus.FAILED);

    private final WithholdingRateSchedule withholdingRates;
    private final SettlementCalculator calculator;
    private final SettlementPayoutRepository payoutRepository;
    private final SettlementHistoryRecorder historyRecorder;

    /**
     * @return 금액을 다시 계산했으면 true — 행 UPDATE 가 영속성 컨텍스트를 비우므로 호출자는 정산을 다시 읽는다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean refreshBeforePayout(Settlement settlement, LocalDate payDate, LocalDateTime now) {
        if (settlement.getCreatorBusinessType() == CreatorBusinessType.BUSINESS || settlement.getRewardAmount() <= 0) {
            return false;
        }
        WithholdingRateSchedule.Rate rate = withholdingRates.rateOn(payDate);
        if (rate.sameAs(settlement.getWithholdingIncomeRate(), settlement.getWithholdingLocalRate())) {
            return false;
        }
        Long settlementId = settlement.getId();
        List<SettlementPayout> rows = payoutRepository.findBySettlementId(settlementId);
        boolean creatorOpen = rows.stream().anyMatch(p -> p.getPayee() == SettlementPayee.CREATOR
                && NOT_REQUESTED.contains(p.getStatus()));
        boolean brandOpen = rows.stream().filter(p -> p.getPayee() == SettlementPayee.BRAND)
                .allMatch(p -> NOT_REQUESTED.contains(p.getStatus()) || p.getStatus() == PayoutStatus.NOT_APPLICABLE);
        String label = WithholdingRateSchedule.label(rate.total());
        if (!creatorOpen) {
            return false;
        }
        if (!brandOpen) {
            log.warn("원천징수 세율 경계 — 브랜드 행이 이미 지시돼 다시 계산하지 않는다 - settlementId: {}, payDate: {}", settlementId, payDate);
            historyRecorder.recordBySystem(settlementId, SettlementEventType.TAX_PROFILE_APPLIED,
                    "지급일 %s 세율 %s · 브랜드 지급이 먼저 나가 생성 때 세율로 지급".formatted(payDate, label), now);
            return false;
        }
        long withholdingBefore = settlement.getWithholdingAmount();
        settlement.applyWithholdingRates(rate.income(), rate.local());
        SettlementAmounts amounts = calculator.recalculateForTaxProfile(settlement, settlement.getCreatorBusinessType(),
                settlement.getEvidenceTypeOrDefault());
        settlement.applyAmounts(amounts);
        historyRecorder.recordBySystem(settlementId, SettlementEventType.TAX_PROFILE_APPLIED,
                "지급일 %s 기준 원천징수 %s · %,d → %,d원 · 인플루언서 %,d원 · 브랜드 입금 %,d원".formatted(payDate, label,
                        withholdingBefore, amounts.withholdingAmount(), amounts.creatorPayoutAmount(),
                        amounts.brandDepositAmount()), now);
        payoutRepository.updateAmountBeforeRequest(settlementId, SettlementPayee.CREATOR, amounts.creatorPayoutAmount());
        payoutRepository.updateAmountBeforeRequest(settlementId, SettlementPayee.BRAND, amounts.brandDepositAmount());
        payoutRepository.updateAmountBeforeRequest(settlementId, SettlementPayee.PLATFORM, amounts.platformShareAmount());
        return true;
    }
}
