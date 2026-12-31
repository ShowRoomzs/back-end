package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.order.entity.OrderClaimCollection;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.RefundAccountRequestService;
import showroomz.domain.order.type.RefundTaskSource;

import java.time.LocalDateTime;

/**
 * 환불 기한 한 곳(68 계획 · AH-30 · AH-31 · AH-5) — 할 일 · 목록 · 상세가 같은 값을 쓴다. 기준일 + 3영업일.
 *
 * <ul>
 *   <li>계좌 송금 = 환불계좌를 받은 날. 아직 못 받았으면 기한이 없다(기다리는 중)</li>
 *   <li>반품 = 상품을 돌려받은 날(추적 도착 · 없으면 입고 확인)</li>
 *   <li>나머지 = 환불을 만든 날. 취소한 날 · 반송 완료한 날 · 운영자가 보낸 날 · 교환을 환불로 바꾼 날과 같다 — 그때 환불 행이 생긴다</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class AdminRefundDue {

    private final RefundAccountRequestService accountRequestService;
    private final OrderClaimRepository claimRepository;
    private final AdminDuePolicy duePolicy;

    public LocalDateTime dueAt(OrderRefundTask task) {
        if (task.isBankTransfer()) {
            return accountRequestService.transferDueAt(task);
        }
        if (task.getSource() == RefundTaskSource.CLAIM_RETURN_PASSED && task.getSourceId() != null) {
            LocalDateTime returnedAt = returnedAt(task.getSourceId());
            if (returnedAt != null) {
                return duePolicy.refundDueAt(returnedAt);
            }
        }
        return duePolicy.refundDueAt(task.getCreatedAt());
    }

    private LocalDateTime returnedAt(Long collectionId) {
        return claimRepository.findByCollectionId(collectionId).stream().findFirst().map(claim -> {
            OrderClaimCollection collection = claim.getCollection();
            return collection.getArrivedAt() != null ? collection.getArrivedAt() : claim.getReceivedAt();
        }).orElse(null);
    }
}
