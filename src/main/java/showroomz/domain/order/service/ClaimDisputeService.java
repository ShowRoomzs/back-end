package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderClaimCollection;
import showroomz.domain.order.entity.OrderClaimHistory;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.repository.OrderClaimCollectionRepository;
import showroomz.domain.order.repository.OrderClaimHistoryRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.type.ClaimEventType;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 반려 이의의 접수 · 취소와 그동안의 기한 멈춤(1220 수정계획 4-2 · 기준서 8-6 · 소비자 약관 제24조④) — 이의를 처리하는 동안 재발송비 결제
 * 기한 · 미결제 고지 · 보관 기한이 흐르지 않는다.
 *
 * <ul>
 *   <li>재발송비 청구가 박스(요청) 단위라 <b>멈춤도 박스 단위</b>다 — 한 건에 이의가 걸리면 같은 박스의 반려 보류 건이 함께 멈춘다.</li>
 *   <li>박스에 이의가 하나도 남지 않으면 멈췄던 날수만큼 기한을 뒤로 민다. 멈추기 전에 이미 지난 결제 기한은 그대로다.</li>
 *   <li>이의가 끝나는 길은 문의 삭제와 운영자 인용뿐이다 — [이의 기각]은 기획 결정 대기(수정계획 D16). 문의에 답변만 하면 계속 멈춰 있다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ClaimDisputeService {

    private final OrderClaimRepository claimRepository;
    private final OrderClaimCollectionRepository collectionRepository;
    private final OrderClaimChargeRepository chargeRepository;
    private final OrderClaimHistoryRepository historyRepository;
    private final showroomz.domain.order.repository.OrderClaimFreightAdjustmentRepository freightAdjustmentRepository;

    /** 이의의 대상 — 반려(원래 상품을 돌려보내기 전) · 사유 번복(뺀 배송비 · 결제하라고 한 교환 배송비). */
    public enum DisputeTarget {
        REJECTION, OVERTURN
    }

    /**
     * 지금 이의를 낼 수 있는(또는 받아들일 수 있는) 대상(68 계획 · AH-26 ① · AH-4). 없으면 null.
     *
     * <ul>
     *   <li>반려 — 반려 보류, 또는 원래 상품을 아직 보내지 않은 재발송 대기</li>
     *   <li>사유 번복 — 반품은 판정이 끝나 배송비를 뺀 뒤(환불 전 · 후), 교환은 새 상품을 보내기 전</li>
     * </ul>
     */
    @Transactional(readOnly = true)
    public DisputeTarget targetOf(OrderClaim claim) {
        ClaimStatus status = claim.getStatus();
        boolean beforeReship = status == ClaimStatus.REJECT_HOLD || status == ClaimStatus.RESHIP_READY;
        if (claim.getRejectedAt() != null) {
            return beforeReship ? DisputeTarget.REJECTION : null;
        }
        if (claim.getCollection().getFeeBearer() != showroomz.domain.order.type.ClaimFeeBearer.CONSUMER
                || !freightAdjustmentRepository.existsByClaimIdAndTrigger(claim.getId(),
                showroomz.domain.order.type.FreightAdjustmentTrigger.REASON_OVERTURNED)) {
            return null;
        }
        boolean open = claim.getType() == showroomz.domain.order.type.ClaimType.EXCHANGE ? beforeReship
                : claim.getCollection().isFinalized() && (status == ClaimStatus.REFUND_PENDING
                || (status == ClaimStatus.COMPLETED
                && claim.getResult() == showroomz.domain.order.type.ClaimResult.REFUNDED));
        return open ? DisputeTarget.OVERTURN : null;
    }

    /** 이의 접수 — 접수할 수 있는지(본인 · 반려 보류 · 중복)는 문의 등록이 이미 봤다. */
    @Transactional
    public void file(OrderClaim claim, Long inquiryId, LocalDateTime now) {
        OrderClaimCollection collection = lock(claim.getCollection().getId());
        claim.markDisputed(inquiryId, now);
        // 멈출 것은 결제 · 보관 기한이다 — 반려 보류(교환 사유 번복의 결제 대기 포함)일 때만.
        if (claim.getStatus() == ClaimStatus.REJECT_HOLD) {
            collection.pauseForDispute(now);
        }
        record(claim, ClaimEventType.DISPUTE_FILED, now);
    }

    /** 이의 문의가 지워졌다 — 지금 걸린 이의일 때만 푼다. */
    @Transactional
    public void withdraw(OrderClaim claim, Long inquiryId, LocalDateTime now) {
        Long collectionId = claim.getCollection().getId();
        lock(collectionId);
        if (!claim.clearDispute(inquiryId)) {
            return;
        }
        record(claim, ClaimEventType.DISPUTE_WITHDRAWN, now);
        resumeIfNoDispute(collectionId, now);
    }

    /** 박스에 이의가 걸린 반려 보류 건이 남지 않았으면 기한을 이어서 센다. 멈춤이 아니면 아무 일도 없다. */
    @Transactional
    public void resumeIfNoDispute(Long collectionId, LocalDateTime now) {
        OrderClaimCollection collection = lock(collectionId);
        LocalDateTime pausedAt = collection.getDisputePausedAt();
        if (pausedAt == null) {
            return;
        }
        List<OrderClaim> held = claimRepository.findByCollectionId(collectionId).stream()
                .filter(claim -> claim.getStatus() == ClaimStatus.REJECT_HOLD).toList();
        if (held.stream().anyMatch(OrderClaim::isDisputeOpen)) {
            return;
        }
        int days = (int) Math.max(0, ChronoUnit.DAYS.between(KstDates.toKstDate(pausedAt), KstDates.toKstDate(now)));
        held.forEach(claim -> claim.extendByDispute(days));
        chargeRepository.findByCollectionId(collectionId).stream()
                .filter(charge -> charge.isPending() && charge.getDueAt() != null && !charge.getDueAt().isBefore(pausedAt))
                .forEach(charge -> charge.postponeDue(days));
        collection.resumeFromDispute();
    }

    /**
     * 반려 유지 판정(68 계획 · AH-25) — 판정 전 이의만(먼저 한 판정만 받는다 · 조건부 UPDATE). 멈췄던 기한은 남은 날부터 다시 흐른다.
     *
     * @return 판정했으면 true — 이미 판정됐거나 이의가 없으면 false
     */
    @Transactional
    public boolean keepRejection(OrderClaim claim, Long adminId, String reason, LocalDateTime now) {
        Long collectionId = claim.getCollection().getId();
        lock(collectionId);
        if (claimRepository.decideDispute(claim.getId(), "REJECT_KEPT", reason, adminId, now) != 1) {
            return false;
        }
        historyRepository.save(OrderClaimHistory.builder()
                .claim(claim).eventType(ClaimEventType.DISPUTE_REJECT_KEPT).actorType(FulfillmentActorType.ADMIN)
                .actorId(adminId).detail(reason).occurredAt(now).build());
        resumeIfNoDispute(collectionId, now);
        return true;
    }

    private OrderClaimCollection lock(Long collectionId) {
        return collectionRepository.findForUpdate(collectionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLAIM_NOT_FOUND));
    }

    /** 문의 원문은 남기지 않는다 — 이력은 브랜드 화면에도 보인다. */
    private void record(OrderClaim claim, ClaimEventType eventType, LocalDateTime now) {
        historyRepository.save(OrderClaimHistory.builder()
                .claim(claim).eventType(eventType).actorType(FulfillmentActorType.CONSUMER).actorId(claim.getUserId())
                .occurredAt(now).build());
    }
}
