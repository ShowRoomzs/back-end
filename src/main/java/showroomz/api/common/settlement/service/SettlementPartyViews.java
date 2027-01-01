package showroomz.api.common.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.settlement.dto.SettlementPartyDto;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader.AdjustmentSummary;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader.ProposalView;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader;
import showroomz.domain.settlement.adjustment.type.AdjustmentTurn;
import showroomz.domain.settlement.adjustment.type.SettlementParty;
import showroomz.domain.settlement.entity.SettlementHistory;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementHistoryRepository;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.service.SettlementSchedule;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.PayoutFailureReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementConfirmReason;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.utils.KstDates;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;
import showroomz.global.utils.PersonalDataCipher;
import showroomz.global.utils.SettlementAccountMasker;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 파트너 13 · 스튜디오 12 조회가 함께 쓰는 조각(44 파트너 · 스튜디오 설계서) — 수취자 행 묶음 · 리워드율 표기 · 확정 근거 문장 ·
 * 계좌 마스킹 · 상태 칩 숫자. 두 서피스가 같은 행을 같은 규칙으로 읽게 한 곳에 둔다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettlementPartyViews {

    private static final List<SettlementEventType> CONFIRM_EVENTS = List.of(SettlementEventType.AUTO_CONFIRMED,
            SettlementEventType.CONFIRMED_BY_AGREEMENT, SettlementEventType.CONFIRMED_BY_EXPIRY);

    private final SettlementPayoutRepository payoutRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementHistoryRepository historyRepository;
    private final PersonalDataCipher cipher;
    private final SettlementAdjustmentReader adjustmentReader;
    private final SettlementSchedule schedule;
    private final SettlementProperties properties;
    private final SettlementTaxDocumentRepository documentRepository;

    /** 정산 상태가 지급 단계(확정 뒤)인지 — 이때만 수취자 화면 상태를 내 몫 지급 행에서 읽는다. */
    private static final java.util.Set<SettlementStatus> PAYOUT_STAGE = java.util.EnumSet.of(
            SettlementStatus.PAYOUT_SCHEDULED, SettlementStatus.PAID, SettlementStatus.PAYOUT_FAILED);

    /**
     * 수취자 화면 상태 — 확정 뒤에는 <b>내 몫 지급 결과</b>로 읽는다(수정요청 Y-14 · Z-8 ③). 정산 저장 상태는 하나라도 실패면
     * PAYOUT_FAILED 라, 인플루언서 몫만 실패해도 이미 돈을 받은 브랜드에게 「지급 실패」로 보였다. 어드민은 저장 상태 그대로 본다.
     * <ul>
     *   <li>내 행 실패 → PAYOUT_FAILED</li>
     *   <li>내 행 지급 완료 · 지급 대상 아님 → PAID</li>
     *   <li>그 밖(예정 · 처리 중 · 보류) → PAYOUT_SCHEDULED</li>
     * </ul>
     * 확정 전 · 내 행이 없으면 저장 상태 그대로. 목록 필터 · 상태 칩 숫자도 같은 규칙이다({@code SettlementRepositoryImpl#partyStatusIn}).
     */
    public static SettlementStatus viewerStatus(SettlementStatus stored, PayoutStatus mine) {
        if (!PAYOUT_STAGE.contains(stored) || mine == null) {
            return stored;
        }
        if (mine == PayoutStatus.FAILED) {
            return SettlementStatus.PAYOUT_FAILED;
        }
        if (mine.isSettled() || stored == SettlementStatus.PAID) {
            return SettlementStatus.PAID;
        }
        return SettlementStatus.PAYOUT_SCHEDULED;
    }

    public static SettlementStatus viewerStatus(Settlement settlement, SettlementPayout mine) {
        return viewerStatus(settlement.getStatus(), mine == null ? null : mine.getStatus());
    }

    /**
     * 목록 행의 현금영수증(1222 S-4) — 정산 id 별. 대상이 아니면 키가 없다. 옛 규칙으로 확정 때 만들어져 아직 요청 전인 문서(기한 없는 입력 대기)도
     * 뺀다 — 인플루언서 몫이 지급되면 기한이 채워진다.
     */
    public Map<Long, SettlementPartyDto.CashReceiptSummary> cashReceiptsOf(Collection<Long> settlementIds) {
        if (settlementIds.isEmpty()) {
            return Map.of();
        }
        LocalDate today = KstDates.today();
        Map<Long, SettlementPartyDto.CashReceiptSummary> summaries = new HashMap<>();
        for (SettlementTaxDocument d : documentRepository.findBySettlementIdInAndType(settlementIds,
                TaxDocumentType.CREATOR_CASH_RECEIPT)) {
            if (d.getStatus() == TaxDocumentStatus.PENDING_INPUT && d.getDueDate() == null) {
                continue;
            }
            summaries.put(d.getSettlementId(), new SettlementPartyDto.CashReceiptSummary(d.getStatus().name(),
                    d.getDueDate(), d.isSubmitOverdue(today),
                    d.getStatus() == TaxDocumentStatus.SUBMITTED ? d.getAutoConfirmAt() : null));
        }
        return summaries;
    }

    /** 내 몫 지급 실패 블록 — 내 행이 실패일 때만. */
    public static SettlementPartyDto.PayoutFailure payoutFailure(SettlementPayout mine) {
        if (mine == null || mine.getStatus() != PayoutStatus.FAILED) {
            return null;
        }
        PayoutFailureReason reason = PayoutFailureReason.of(mine.getFailCode());
        return new SettlementPartyDto.PayoutFailure(mine.getFailedAt(), mine.getAmount(), reason.name(), reason.getLabel());
    }

    /**
     * 지급 예정일 + 기준 문장(수정요청 Z-11 · AA-10). 확인 중은 확인 마감 다음 날(자동 확정 배치가 마감 직후 돈다) + N영업일로 미리 계산한다.
     * 조정 협의 · 증빙 확인 전은 날짜를 모른다 — 문장만. 지급 완료 · 실패 · 0원이면 null.
     */
    public SettlementPartyDto.PayoutForecast payoutForecast(Settlement s, SettlementPayout mine) {
        int days = properties.getPayoutBusinessDays();
        // 세금계산서를 받는 인플루언서 몫은 확정일이 아니라 발행 확인일부터 센다 — 확인 전에는 날짜를 모른다(2027-01-01 요청 4-2 7번).
        boolean afterTaxInvoice = mine != null && mine.getPayee() == SettlementPayee.CREATOR && s.requiresTaxInvoice();
        if (afterTaxInvoice && !s.getStatus().isConfirmed()) {
            return taxInvoiceForecast(null, days);
        }
        if (s.getStatus() == SettlementStatus.REVIEWING) {
            LocalDate autoConfirmDate = s.getReviewDueAt() == null ? null : KstDates.toKstDate(s.getReviewDueAt()).plusDays(1);
            return new SettlementPartyDto.PayoutForecast(autoConfirmDate == null ? null : schedule.payoutDueDate(autoConfirmDate),
                    "AUTO_CONFIRMED", "자동 확정일 + %d영업일".formatted(days));
        }
        if (s.getStatus() == SettlementStatus.ADJUSTING) {
            return new SettlementPartyDto.PayoutForecast(null, "AGREED", "합의로 확정된 날 + %d영업일".formatted(days));
        }
        if (mine == null) {
            return null;
        }
        if (mine.getStatus() == PayoutStatus.BLOCKED) {
            if (PayoutBlockReason.TAX_INVOICE_UNVERIFIED.name().equals(mine.getFailCode())) {
                return taxInvoiceForecast(null, days);
            }
            if (PayoutBlockReason.CASH_RECEIPT_UNCONFIRMED.name().equals(mine.getFailCode())) {
                return new SettlementPartyDto.PayoutForecast(null, "CASH_RECEIPT_CONFIRMED", "현금영수증 확인일 + %d영업일".formatted(days));
            }
            return null;
        }
        if (mine.getStatus() != PayoutStatus.SCHEDULED && mine.getStatus() != PayoutStatus.REQUESTED) {
            return null;
        }
        if (afterTaxInvoice) {
            return taxInvoiceForecast(mine.getDueDate(), days);
        }
        SettlementConfirmReason reason = s.getConfirmReason();
        if (reason == SettlementConfirmReason.AUTO) {
            return new SettlementPartyDto.PayoutForecast(mine.getDueDate(), "AUTO_CONFIRMED", "자동 확정일 + %d영업일".formatted(days));
        }
        if (reason == SettlementConfirmReason.AGREED) {
            return new SettlementPartyDto.PayoutForecast(mine.getDueDate(), "AGREED", "합의로 확정된 날 + %d영업일".formatted(days));
        }
        return new SettlementPartyDto.PayoutForecast(mine.getDueDate(), "CONFIRMED", "확정된 날 + %d영업일".formatted(days));
    }

    private static SettlementPartyDto.PayoutForecast taxInvoiceForecast(LocalDate date, int days) {
        return new SettlementPartyDto.PayoutForecast(date, "TAX_INVOICE_VERIFIED", "발행 확인일 + %d영업일".formatted(days));
    }

    /** 상품별 리워드율 — 「상품별」 주석용. */
    public record RewardRate(String productName, BigDecimal rate) {
    }

    /** 정산 id → 수취자 → 행. */
    public Map<Long, Map<SettlementPayee, SettlementPayout>> payoutsOf(Collection<Long> settlementIds) {
        Map<Long, Map<SettlementPayee, SettlementPayout>> result = new HashMap<>();
        if (settlementIds.isEmpty()) {
            return result;
        }
        for (SettlementPayout payout : payoutRepository.findBySettlementIdIn(settlementIds)) {
            result.computeIfAbsent(payout.getSettlementId(), id -> new EnumMap<>(SettlementPayee.class))
                    .put(payout.getPayee(), payout);
        }
        return result;
    }

    public Map<SettlementPayee, SettlementPayout> payoutsOf(Long settlementId) {
        return payoutsOf(List.of(settlementId)).getOrDefault(settlementId, new EnumMap<>(SettlementPayee.class));
    }

    /** 정산 id → 상품별 리워드율(상품명 순서는 명세와 무관). */
    public Map<Long, List<RewardRate>> rewardRatesOf(Collection<Long> settlementIds) {
        Map<Long, List<RewardRate>> result = new HashMap<>();
        if (settlementIds.isEmpty()) {
            return result;
        }
        for (Object[] row : itemRepository.findRewardRates(settlementIds)) {
            result.computeIfAbsent((Long) row[0], id -> new ArrayList<>())
                    .add(new RewardRate((String) row[2], (BigDecimal) row[1]));
        }
        return result;
    }

    /** 1개당 금액으로 적은 계약의 옵션별 리워드 × 반영 수량 — %로 서명한 계약이면 빈 목록(리워드율 표기를 쓴다). */
    public List<SettlementPartyDto.UnitReward> unitRewardsOf(Long settlementId) {
        return itemRepository.findUnitRewards(settlementId).stream().map(row -> new SettlementPartyDto.UnitReward((String) row[0],
                (String) row[1], ((Number) row[2]).longValue(), ((Number) row[3]).longValue())).toList();
    }

    /** 「15%」 · 상품마다 다르면 「상품별」 · 명세가 없거나 1개당 금액으로 적은 계약이면 null. */
    public static String rewardRateLabel(List<RewardRate> rates) {
        if (rates == null || rates.isEmpty()) {
            return null;
        }
        List<BigDecimal> distinct = rates.stream().map(RewardRate::rate).map(BigDecimal::stripTrailingZeros)
                .distinct().toList();
        return distinct.size() > 1 ? "상품별" : percent(distinct.get(0));
    }

    /** 상품명별 율 하나씩 — 「상품별」일 때의 주석 목록. */
    public static List<RewardRate> distinctByProduct(List<RewardRate> rates) {
        Map<String, RewardRate> byProduct = new LinkedHashMap<>();
        if (rates != null) {
            rates.forEach(rate -> byProduct.putIfAbsent(rate.productName(), rate));
        }
        return List.copyOf(byProduct.values());
    }

    public static String percent(BigDecimal rate) {
        return rate.stripTrailingZeros().toPlainString() + "%";
    }

    /**
     * 확정 근거 — 「자동 확정 10.06 + 3영업일 · 10.09 한글날 제외」. 확정 이력 detail 의 문장이다(어드민 설계서 3-2 #4) — 공휴일
     * 테이블이 나중에 바뀌어도 확정 때 적힌 문장 그대로다. 확정 전이면 null.
     */
    public String payoutBasis(Long settlementId) {
        return historyRepository.findByTypesLatestFirst(settlementId, CONFIRM_EVENTS).stream()
                .findFirst().map(SettlementHistory::getDetail).orElse(null);
    }

    /** 스냅샷 계좌(브랜드 확정 시점 · 인플루언서 지시 시점) — 뒤 6자리 노출(공통 결정 #14). 풀 수 없으면 null. */
    public String maskedSnapshotAccount(SettlementPayout payout) {
        return payout == null || payout.getAccountNumberEnc() == null ? null
                : SettlementAccountMasker.mask(cipher.decryptOrNull(payout.getAccountNumberEnc()));
    }

    /** 조정 내역 블록(44 이슈 스레드 설계서 1-7) — 협의가 없으면 null. 차례 · 「내 · 상대 최신 제안」은 뷰어 기준이다. */
    public SettlementPartyDto.AdjustmentBlock adjustmentOf(Long settlementId, SettlementParty viewer) {
        return adjustmentReader.findBySettlementId(settlementId).map(a -> adjustmentBlock(a, viewer)).orElse(null);
    }

    private static SettlementPartyDto.AdjustmentBlock adjustmentBlock(AdjustmentSummary a, SettlementParty viewer) {
        AdjustmentTurn turn = SettlementAdjustmentReader.turnFor(a, viewer);
        Optional<ProposalView> mine = a.latestOf(viewer);
        Optional<ProposalView> theirs = a.latestOf(viewer.counterpart());
        return new SettlementPartyDto.AdjustmentBlock(a.adjustmentId(), a.threadId(), a.status().name(),
                a.status().getLabel(), a.requesterType().name(), a.openedAt(), a.deadlineAt(),
                a.remainingBusinessDays(), a.originalRewardAmount(), maxRewardFor(viewer, a.maxRewardAmount()),
                a.agreedRewardAmount(),
                a.finalRewardAmount(), mine.map(ProposalView::rewardAmount).orElse(null),
                theirs.map(ProposalView::rewardAmount).orElse(null), theirs.map(ProposalView::proposedAt).orElse(null),
                turn.name(), turn.getLabel(), turn.getTone().name(),
                a.proposals().stream().map(p -> new SettlementPartyDto.AdjustmentProposal(p.seq(),
                        p.proposerType().name(), p.proposerType() == viewer, p.rewardAmount(), p.reason(),
                        p.status().name(), p.proposedAt(), p.respondedAt())).toList());
    }

    /**
     * 조정 상한 — 브랜드 수취액에서 나오는 값이라 스튜디오(인플루언서)에는 내리지 않는다(개편정리 2026-12-09 2-2 · 상한 검증은 서버에서).
     * 브랜드는 그대로 본다.
     */
    public static Long maxRewardFor(SettlementParty viewer, long maxRewardAmount) {
        return viewer == SettlementParty.CREATOR ? null : maxRewardAmount;
    }

    /** 상태 칩 숫자 — 지급 실패도 따로 센다(2026-11-10). 내 몫 지급 결과 기준(Y-14 · Z-8). 0 인 상태도 키가 있다. */
    public static Map<SettlementStatus, Long> partyStatusCounts(List<Object[]> rows) {
        Map<SettlementStatus, Long> counts = new LinkedHashMap<>();
        for (SettlementStatus status : List.of(SettlementStatus.REVIEWING, SettlementStatus.ADJUSTING,
                SettlementStatus.PAYOUT_SCHEDULED, SettlementStatus.PAID, SettlementStatus.PAYOUT_FAILED)) {
            counts.put(status, 0L);
        }
        for (Object[] row : rows) {
            // [정산 상태, 내 몫 지급 상태(없으면 null), 건수] — 화면 상태는 내 몫 결과로 센다(viewerStatus).
            SettlementStatus status = viewerStatus((SettlementStatus) row[0], (PayoutStatus) row[1]);
            counts.merge(status, ((Number) row[2]).longValue(), Long::sum);
        }
        return counts;
    }
}
