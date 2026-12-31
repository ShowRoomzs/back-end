package showroomz.domain.settlement.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.type.OperatorRefundReason;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementClawback;
import showroomz.domain.settlement.entity.SettlementItem;
import showroomz.domain.settlement.repository.SettlementClawbackRepository;
import showroomz.domain.settlement.repository.SettlementItemRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.type.ClawbackSide;
import showroomz.domain.settlement.type.ClawbackStatus;
import showroomz.domain.settlement.type.ClawbackUnrecoverableReason;
import showroomz.domain.settlement.type.SettlementEventType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 차감(클로백 · 44 어드민 설계서 6절) — 발생(6-1) · 반영(2-5 · 6-2) · 미회수(3-6).
 *
 * <p><b>브랜드 측만 만든다</b>(12-03_1 수정요청 G · 2026-12-04 대표 결정) — 지급 후 환불이 생겨도 인플루언서 리워드는 차감하지 않고,
 * 리워드 몫까지 같은 마켓의 다음 정산에서 뺀다(파트너센터 약관 제23조⑦ · 쇼룸 스튜디오 약관 제21조⑥ · 계약서 제6조⑤ v1.2).
 * 회수된 돈은 플랫폼 몫으로 간다(환불은 플랫폼이 먼저 집행했다). 이미 생성된 정산의 금액은 고치지 않는다(스냅샷).
 *
 * <p>결정 전에 만들어진 인플루언서 측 {@code PENDING} 행은 처리 방법이 따로 정해질 때까지 그대로 둔다 — 다음 정산에 반영하지 않는다
 * ({@link #pendingFor}). 이미 반영된 옛 행의 합의 이월({@link #carryOverAfterAgreement}) · 미회수 표시는 그대로 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementClawbackService implements SettlementClawbackLedger {

    /** 차감을 만드는 환불 — 운영자 사유 환불 · 운영자 개설 반품 통과(정산 생성 뒤에도 일어날 수 있는 환불). */
    private static final Set<RefundTaskSource> SOURCES = EnumSet.of(RefundTaskSource.OPERATOR_REASON,
            RefundTaskSource.CLAIM_RETURN_PASSED);
    private static final String CLAIM_RETURN_PASSED_LABEL = "반품 통과(운영자 개설)";
    /** 예정액을 보일 환불 — 아직 돈이 나가지 않은 것(대기 · 집행 중 · 실패). */
    private static final Set<RefundTaskStatus> PREVIEWABLE = EnumSet.of(RefundTaskStatus.PENDING,
            RefundTaskStatus.EXECUTING, RefundTaskStatus.FAILED);

    private final SettlementClawbackRepository clawbackRepository;
    private final SettlementItemRepository itemRepository;
    private final SettlementRepository settlementRepository;
    private final OrderRefundTaskRepository refundTaskRepository;
    private final OrderClaimRepository claimRepository;
    private final SettlementNumberGenerator numberGenerator;
    private final SettlementHistoryRecorder historyRecorder;
    private final SettlementNotifier notifier;
    private final SettlementTaxDocumentService taxDocumentService;
    private final SettlementRecalculationPolicy recalculationPolicy;

    public static boolean isClawbackSource(RefundTaskSource source) {
        return SOURCES.contains(source);
    }

    public static String reasonLabel(String reason) {
        if (reason == null) {
            return CLAIM_RETURN_PASSED_LABEL;
        }
        try {
            return OperatorRefundReason.valueOf(reason).getLabel();
        } catch (IllegalArgumentException e) {
            return reason;
        }
    }

    // ------------------------------------------------------------------ 6-1 발생

    /**
     * 환불 집행 완료 뒤(별도 트랜잭션) — 이미 생성된 정산의 항목이면 브랜드 측 1행 · {@code CLW-NNNN}. 정산이 아직 없으면 아무것도 하지
     * 않는다(생성 시 배송 예외 · 반품 차감으로 잡힌다). 같은 큐 행으로 두 번 불려도 한 번만 만든다.
     *
     * <pre>
     * BRAND 행 = 환불 상품 금액분 − floor(× PG 수수료율) − floor(× 플랫폼 수수료율)   ← 리워드를 빼지 않는다(G-2)
     * </pre>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<SettlementClawback> register(Long refundTaskId, LocalDateTime now) {
        if (clawbackRepository.existsByRefundTaskId(refundTaskId)) {
            return List.of();
        }
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId).orElse(null);
        if (task == null || task.getStatus() != RefundTaskStatus.DONE || !isClawbackSource(task.getSource())) {
            return List.of();
        }
        Split split = split(task);
        if (split == null || split.brandAmount() <= 0) {
            return List.of();
        }
        Target target = split.target();
        Settlement origin = split.origin();
        long brandAmount = split.brandAmount();
        String number = numberGenerator.nextClawbackNumber();
        String reason = task.getReasonCode() == null || task.getSource() == RefundTaskSource.CLAIM_RETURN_PASSED
                ? null : task.getReasonCode().name();
        SettlementClawback created = clawbackRepository.save(SettlementClawback.builder()
                .clawbackNumber(number).seq(1).side(ClawbackSide.BRAND).originSettlementId(origin.getId())
                .orderId(target.orderId()).deliveryGroupId(target.deliveryGroupId())
                .orderProductId(target.orderProductId()).refundTaskId(refundTaskId).reason(reason)
                .refundAmount(target.refundAmount()).amount(brandAmount).marketId(origin.getMarketId())
                .creatorId(origin.getCreatorId()).createdAt(now)
                .build());
        // 돌려준 수수료(결제 + 플랫폼)만큼 빼는 수정세금계산서를 한 장 발행해야 한다(68 AI-25).
        taxDocumentService.createCreditInvoice(origin.getId(), created.getId(), target.refundAmount() - brandAmount, now);
        historyRecorder.recordBySystem(origin.getId(), SettlementEventType.CLAWBACK_REGISTERED,
                "차감 발생 · %s · %s · 브랜드 −%,d".formatted(number, reasonLabel(reason), brandAmount), now);
        Long originId = origin.getId();
        long refundAmount = created.getRefundAmount();
        AfterCommit.run(() -> notifier.clawbackRegistered(originId, number, refundAmount));
        log.info("정산 차감 발생 - {} · refundTaskId: {} · 브랜드 {}", number, refundTaskId, brandAmount);
        return List.of(created);
    }

    /**
     * 06c M1 「클로백(다음 정산 차감)」 예정액(46 수정계획 5-1) — 집행 전에 {@link #register}와 <b>같은 식</b>으로 계산만 한다. 차감 대상
     * 출처가 아니거나 · 이미 끝난 환불(완료 · 철회)이거나 · 이미 차감 행이 있거나 · 정산 항목이 없으면 null. 인플루언서 측은 항상 0이다.
     */
    @Override
    @Transactional(readOnly = true)
    public ClawbackAmounts preview(Long refundTaskId) {
        if (clawbackRepository.existsByRefundTaskId(refundTaskId)) {
            return null;
        }
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId).orElse(null);
        if (task == null || !PREVIEWABLE.contains(task.getStatus()) || !isClawbackSource(task.getSource())) {
            return null;
        }
        Split split = split(task);
        // 확인 기간 중이면 집행 때 클로백이 아니라 재계산이다(1021 설계서 6-3) — 차감 예정액이 없다.
        if (split == null || recalculationPolicy.isRecalculable(split.origin())) {
            return null;
        }
        return new ClawbackAmounts(split.brandAmount(), 0);
    }

    /**
     * 브랜드 측 차감액 = 환불 상품 금액분 − PG 수수료 − 플랫폼 수수료(그 정산의 요율 스냅샷 · 12-03_1 G-2). 회사가 환급받는 결제 ·
     * 플랫폼 수수료만 빼고, 인플루언서에게 이미 지급된 리워드 몫은 브랜드가 부담한다. 정산 항목이 없거나 환불분이 0이면 null.
     */
    private Split split(OrderRefundTask task) {
        Target target = task.getSourceId() != null ? claimTarget(task) : groupTarget(task);
        if (target == null || target.refundAmount() <= 0) {
            return null;
        }
        Settlement origin = settlementRepository.findById(target.settlementId())
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
        long refund = target.refundAmount();
        long brandAmount = Math.max(0, refund - floor(refund, origin.getPgFeeRate())
                - floor(refund, origin.getPlatformFeeRate()));
        return new Split(target, origin, brandAmount);
    }

    private record Split(Target target, Settlement origin, long brandAmount) {
    }

    private static long floor(long amount, BigDecimal rate) {
        return rate == null ? 0 : BigDecimal.valueOf(amount).multiply(rate).setScale(0, RoundingMode.DOWN).longValue();
    }

    /**
     * 환불이 걸린 정산 — 재계산 대상인지 보려고 클로백 훅이 먼저 묻는다(1021 설계서 6-3). 차감 대상 출처가 아니거나 정산 항목이 없으면 null.
     */
    @Transactional(readOnly = true)
    public Long originSettlementIdOf(Long refundTaskId) {
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId).orElse(null);
        if (task == null || !isClawbackSource(task.getSource())) {
            return null;
        }
        Target target = task.getSourceId() != null ? claimTarget(task) : groupTarget(task);
        return target == null ? null : target.settlementId();
    }

    private record Target(Long settlementId, Long orderId, Long deliveryGroupId, Long orderProductId,
                          long refundAmount) {
    }

    /** 클레임에 묶인 환불 — 큐 행 → 클레임 → 주문 항목. */
    private Target claimTarget(OrderRefundTask task) {
        OrderClaim claim = claimRepository.findById(task.getSourceId()).orElse(null);
        if (claim == null || claim.getOrderProduct() == null) {
            return null;
        }
        SettlementItem item = itemRepository.findByOrderProductId(claim.getOrderProduct().getId()).orElse(null);
        if (item == null) {
            return null;
        }
        int quantity = claim.getQuantity() == null ? 0 : claim.getQuantity();
        long refund = Math.min(task.getRefundAmount() == null ? 0 : task.getRefundAmount(),
                item.getUnitPrice() * quantity);
        return new Target(item.getSettlementId(), item.getOrderId(), item.getDeliveryGroupId(),
                item.getOrderProductId(), refund);
    }

    /**
     * 클레임 없는 운영자 사유 환불(06a B5) — 금액을 하위주문 항목에 정산 반영액 순서대로 나눈다(생성의 배송 예외 처리와 같은 규칙).
     * 항목 반영액을 넘는 금액은 배송비분이라 뺀다.
     */
    private Target groupTarget(OrderRefundTask task) {
        List<SettlementItem> items = itemRepository.findByDeliveryGroupId(task.getDeliveryGroup().getId()).stream()
                .sorted(Comparator.comparing(SettlementItem::getId)).toList();
        if (items.isEmpty()) {
            return null;
        }
        long remaining = task.getRefundAmount() == null ? 0 : task.getRefundAmount();
        long refund = 0;
        SettlementItem first = null;
        for (SettlementItem item : items) {
            if (remaining <= 0) {
                break;
            }
            if (item.getSettledAmount() <= 0) {
                continue;
            }
            long allocated = Math.min(remaining, item.getSettledAmount());
            refund += allocated;
            remaining -= allocated;
            first = first == null ? item : first;
        }
        if (first == null) {
            return null;
        }
        return new Target(first.getSettlementId(), first.getOrderId(), first.getDeliveryGroupId(),
                first.getOrderProductId(), refund);
    }

    // ------------------------------------------------------------------ 2-5 · 6-2 반영

    @Override
    @Transactional(readOnly = true)
    public Pending pendingFor(Long marketId, Long creatorId) {
        // 리워드 차감은 항상 0이다(12-03_1 G-1) — 결정 전에 생긴 인플루언서 측 PENDING 행도 반영하지 않는다(처리 방법 별도 결정 · G-4).
        long brand = clawbackRepository.findPendingBrand(marketId).stream().mapToLong(SettlementClawback::getAmount).sum();
        return brand == 0 ? Pending.NONE : new Pending(brand, 0);
    }

    /**
     * 생성 트랜잭션 안에서 — 브랜드 측 행을 오래된 것부터 반영 금액만큼 {@code APPLIED}. 다 못 뺀 행은 반영분으로 줄이고 남은 금액을 같은
     * 번호 seq + 1 행으로 넘긴다. 손대지 못한 행은 PENDING 그대로다.
     *
     * <p>리워드를 돌려받지 않으므로 리워드분 수정세금계산서(마이너스 발행)도 만들지 않는다(12-03_1 G-3) — 플랫폼 → 브랜드 리워드 청구는
     * 그대로 선다.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyTo(Settlement settlement, SettlementAmounts amounts, LocalDateTime now) {
        List<Applied> applied = applySide(clawbackRepository.findPendingBrand(settlement.getMarketId()),
                amounts.brandClawbackAmount(), settlement.getId(), now);
        if (applied.isEmpty()) {
            return;
        }
        Map<String, List<Applied>> byNumber = applied.stream()
                .collect(Collectors.groupingBy(a -> a.row().getClawbackNumber(), LinkedHashMap::new, Collectors.toList()));
        List<String> details = new ArrayList<>();
        byNumber.forEach((number, rows) -> details.add("%s · %s · −%,d".formatted(number,
                reasonLabel(rows.get(0).row().getReason()), rows.stream().mapToLong(Applied::amount).sum())));
        historyRecorder.recordBySystem(settlement.getId(), SettlementEventType.CLAWBACK_APPLIED,
                String.join(" / ", details), now);
    }

    /** 반영한 차감 행과 반영 금액 — 조건부 UPDATE 뒤의 엔티티는 영속성 컨텍스트에서 옛 값이라 반영 금액을 따로 든다. */
    private record Applied(SettlementClawback row, long amount) {
    }

    private List<Applied> applySide(List<SettlementClawback> pending, long appliedTotal, Long settlementId,
                                    LocalDateTime now) {
        List<Applied> applied = new ArrayList<>();
        long remaining = appliedTotal;
        for (SettlementClawback row : pending) {
            if (remaining <= 0) {
                break;
            }
            long take = Math.min(remaining, row.getAmount());
            if (clawbackRepository.apply(row.getId(), take, settlementId, now) != 1) {
                throw new BusinessException(ErrorCode.SETTLEMENT_STATE_CHANGED);
            }
            if (take < row.getAmount()) {
                clawbackRepository.save(row.carryOver(row.getAmount() - take, nextSeq(row), now));
            }
            remaining -= take;
            applied.add(new Applied(row, take));
        }
        return applied;
    }

    /**
     * 합의로 리워드가 이미 반영된 인플루언서 측 차감보다 작아졌다(4-3) — 넘친 만큼을 이 정산에 반영된 행에서 줄이고(최근 행부터) 같은 번호
     * seq + 1 PENDING 행으로 넘긴다. 12-03_1 G 이후에는 인플루언서 측 반영이 없어, 결정 전에 반영된 정산에서만 일어난다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void carryOverAfterAgreement(Long settlementId, long carryover, LocalDateTime now) {
        long remaining = carryover;
        List<SettlementClawback> applied = new ArrayList<>(clawbackRepository.findByAppliedSettlementIdOrderByIdAsc(
                settlementId).stream().filter(c -> c.getSide() == ClawbackSide.CREATOR).toList());
        applied.sort(Comparator.comparing(SettlementClawback::getId).reversed());
        for (SettlementClawback row : applied) {
            if (remaining <= 0) {
                break;
            }
            long back = Math.min(remaining, row.getAmount());
            clawbackRepository.reduceApplied(row.getId(), row.getAmount() - back);
            clawbackRepository.save(row.carryOver(back, nextSeq(row), now));
            remaining -= back;
        }
    }

    /** 이월 행의 seq — 같은 번호 · 측의 마지막 seq + 1(이미 이월 중인 행이 있어도 겹치지 않는다). */
    private int nextSeq(SettlementClawback row) {
        return clawbackRepository.maxSeq(row.getClawbackNumber(), row.getSide()) + 1;
    }

    // ------------------------------------------------------------------ 3-6 미회수

    /** 대상 측이 다음 정산을 가질 수 없다 — 인플루언서 탈퇴 · 마켓 탈퇴. 표시만 한다(회수 방법은 [자문대기-법률 J]). */
    @Transactional
    public int markUnrecoverable(LocalDateTime now) {
        int marked = 0;
        for (SettlementClawback row : clawbackRepository.findPendingOfWithdrawnCreators()) {
            marked += mark(row, ClawbackUnrecoverableReason.CREATOR_WITHDRAWN, now);
        }
        for (SettlementClawback row : clawbackRepository.findPendingOfWithdrawnMarkets()) {
            marked += mark(row, ClawbackUnrecoverableReason.MARKET_WITHDRAWN, now);
        }
        return marked;
    }

    private int mark(SettlementClawback row, ClawbackUnrecoverableReason reason, LocalDateTime now) {
        if (clawbackRepository.markUnrecoverable(row.getId(), reason, now) != 1) {
            return 0;
        }
        historyRecorder.recordBySystem(row.getOriginSettlementId(), SettlementEventType.CLAWBACK_UNRECOVERABLE,
                "%s · %s 측 −%,d · %s".formatted(row.getClawbackNumber(), row.getSide().getLabel(), row.getAmount(),
                        reason.getLabel()), now);
        return 1;
    }

    // ------------------------------------------------------------------ 06a ④ · 06c

    @Override
    @Transactional(readOnly = true)
    public List<ClawbackView> findByDeliveryGroup(Long deliveryGroupId) {
        return clawbackRepository.findByDeliveryGroupIdOrderByIdAsc(deliveryGroupId).stream()
                .map(SettlementClawbackService::view).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClawbackView> findByRefundTask(Long refundTaskId) {
        return clawbackRepository.findByRefundTaskIdOrderByIdAsc(refundTaskId).stream()
                .map(SettlementClawbackService::view).toList();
    }

    private static ClawbackView view(SettlementClawback c) {
        ClawbackStatus status = c.getStatus();
        return new ClawbackView(c.getClawbackNumber(), c.getSide().name(), status.name(), status.getLabel(),
                c.getAmount());
    }
}
