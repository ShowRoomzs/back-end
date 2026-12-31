package showroomz.domain.order.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.RefundTaskStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 환불 큐 — 주문 모듈은 INSERT 하고, 집행은 {@code RefundTransitions}(PG 자동 · 운영자 집행 공용)가 한다(1009 기획 수정본 2-4).
 */
public interface OrderRefundTaskRepository extends JpaRepository<OrderRefundTask, Long>, OrderRefundTaskRepositoryCustom {

    /**
     * 환불계좌 알림 대상(68 계획 · AH-32) — 송금 대기 ∧ 알림 3번 전 ∧ (아직 안 보냈거나 마지막 알림 + 7일 지남) ∧ 요청 뒤 계좌 문의가 없다.
     */
    @Query("SELECT t.id FROM OrderRefundTask t WHERE t.method = showroomz.domain.order.type.RefundMethod.BANK_TRANSFER "
            + "AND t.status = showroomz.domain.order.type.RefundTaskStatus.PENDING AND t.accountNoticeCount < :maxNotices "
            + "AND (t.accountLastNoticedAt IS NULL OR t.accountLastNoticedAt <= :cutoff) "
            + "AND NOT EXISTS (SELECT q.id FROM OneToOneInquiry q WHERE q.refundTaskId = t.id "
            + "    AND q.createdAt >= COALESCE(t.accountRequestedAt, t.createdAt)) ORDER BY t.id ASC")
    List<Long> findAccountNoticeDue(@Param("cutoff") java.time.LocalDateTime cutoff, @Param("maxNotices") int maxNotices,
                                    org.springframework.data.domain.Pageable page);

    /** 소비자 앱 「환불 처리 중」 판정(C10 설계서 1-2 · 2-4 #4) — 아직 돈이 나가지 않은 환불이 남은 배송 그룹. */
    @Query("SELECT DISTINCT t.deliveryGroup.id FROM OrderRefundTask t WHERE t.order.id IN :orderIds "
            + "AND t.status IN (showroomz.domain.order.type.RefundTaskStatus.PENDING, "
            + "showroomz.domain.order.type.RefundTaskStatus.EXECUTING, showroomz.domain.order.type.RefundTaskStatus.FAILED)")
    List<Long> findPendingGroupIdsByOrderIds(@Param("orderIds") Collection<Long> orderIds);

    /** 환불 집행이 같은 큐 행을 두 번 닫지 않게 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM OrderRefundTask t WHERE t.id = :id")
    Optional<OrderRefundTask> findForUpdate(@Param("id") Long id);

    /** 같은 결제에 집행 중인 환불이 있는가 — 부분 취소는 한 결제에 하나씩만 보낸다(결제 행 잠금 아래에서 본다). */
    boolean existsByPaymentIdAndStatus(String paymentId, RefundTaskStatus status);

    /** 자동 재시도 대상 — 커밋 뒤 집행을 놓친 대기 건 · 재시도 여유가 남은 실패 건. */
    @Query("SELECT t.id FROM OrderRefundTask t WHERE t.origin = :origin AND t.paymentId IS NOT NULL "
            + "AND ((t.status = showroomz.domain.order.type.RefundTaskStatus.PENDING AND t.createdAt <= :pendingBefore) "
            + "  OR (t.status = showroomz.domain.order.type.RefundTaskStatus.FAILED AND t.attempt < :maxAttempts "
            + "      AND t.modifiedAt <= :failedBefore)) ORDER BY t.id ASC")
    List<Long> findIdsToRetry(@Param("origin") RefundTaskOrigin origin,
                              @Param("pendingBefore") LocalDateTime pendingBefore,
                              @Param("failedBefore") LocalDateTime failedBefore,
                              @Param("maxAttempts") int maxAttempts, Pageable pageable);

    /** 결과를 모른 채 오래 머문 집행 중 건 — 포트원 조회로 결론을 낸다. */
    @Query("SELECT t.id FROM OrderRefundTask t WHERE t.status = showroomz.domain.order.type.RefundTaskStatus.EXECUTING "
            + "AND t.modifiedAt <= :before ORDER BY t.id ASC")
    List<Long> findStaleExecutingIds(@Param("before") LocalDateTime before, Pageable pageable);

    /** 같은 결제에 아직 돈이 나가지 않은 환불 합 — 운영자 사유 환불 편입이 취소 가능 잔액을 넘지 않게 한다. */
    @Query("SELECT COALESCE(SUM(t.refundAmount), 0) FROM OrderRefundTask t WHERE t.paymentId = :paymentId "
            + "AND t.status IN (showroomz.domain.order.type.RefundTaskStatus.PENDING, "
            + "showroomz.domain.order.type.RefundTaskStatus.EXECUTING, showroomz.domain.order.type.RefundTaskStatus.FAILED)")
    long sumOutstandingByPayment(@Param("paymentId") String paymentId);

    /** 어드민 환불 상세(06c) — 주문 · 하위주문을 함께 올린다. */
    @Query("SELECT t FROM OrderRefundTask t JOIN FETCH t.order JOIN FETCH t.deliveryGroup WHERE t.id = :id")
    java.util.Optional<OrderRefundTask> findWithOrder(@Param("id") Long id);

    List<OrderRefundTask> findByDeliveryGroupIdOrderByIdAsc(Long deliveryGroupId);

    /**
     * 끝나지 않은 환불 중 운영자가 볼 것(68 계획 · AH-30 ①) — 실패 · 결과 확인 중 · 운영자가 보낸 대기. 자동 환불의 대기는 커밋 직후 나가므로 뺀다.
     */
    @Query("SELECT t FROM OrderRefundTask t JOIN FETCH t.order JOIN FETCH t.deliveryGroup WHERE "
            + "t.status IN (showroomz.domain.order.type.RefundTaskStatus.FAILED, showroomz.domain.order.type.RefundTaskStatus.EXECUTING) "
            + "OR (t.status = showroomz.domain.order.type.RefundTaskStatus.PENDING "
            + "    AND t.origin = showroomz.domain.order.type.RefundTaskOrigin.OPERATOR) ORDER BY t.id ASC")
    List<OrderRefundTask> findUnfinishedForAdmin();

    /** 목록의 「환불 결과」(68 계획 · AH-21 ③). */
    @Query("SELECT t FROM OrderRefundTask t WHERE t.deliveryGroup.id IN :groupIds ORDER BY t.id ASC")
    List<OrderRefundTask> findByDeliveryGroupIds(@Param("groupIds") java.util.Collection<Long> groupIds);

    List<OrderRefundTask> findByOrderIdOrderByIdAsc(Long orderId);

    /**
     * 공구 하위주문의 집행 완료 환불 — 경로별(44 어드민 설계서 2-2 「정산 전 집행된 운영자 사유 환불」). 정산 생성이 배송 예외 차감에 더한다.
     */
    @Query("SELECT t FROM OrderRefundTask t JOIN FETCH t.deliveryGroup g "
            + "WHERE g.groupBuy.id = :groupBuyId AND t.source = :source "
            + "AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE ORDER BY t.id ASC")
    List<OrderRefundTask> findDoneByGroupBuyAndSource(@Param("groupBuyId") Long groupBuyId,
                                                      @Param("source") showroomz.domain.order.type.RefundTaskSource source);

    /** 송금 대기 건수(1021 설계서 4-5 · 06c 요약 · 어드민 홈 큐). */
    long countByMethodAndStatus(showroomz.domain.order.type.RefundMethod method, RefundTaskStatus status);

    /** 06c 요약 「계좌 송금 N건 · 금액」(58 계획 5-14). */
    @Query("SELECT COALESCE(SUM(t.refundAmount), 0) FROM OrderRefundTask t WHERE t.method = :method AND t.status = :status")
    long sumAmountByMethodAndStatus(@Param("method") showroomz.domain.order.type.RefundMethod method,
                                    @Param("status") RefundTaskStatus status);

    /** 같은 출처에서 나뉜 환불 행(PG 취소 + 계좌 송금 · 1021 설계서 4-5) — 06c M3 짝 행. */
    List<OrderRefundTask> findBySourceAndSourceIdOrderByIdAsc(showroomz.domain.order.type.RefundTaskSource source, Long sourceId);

    /** 소비자 탈퇴 차단(1021 기-31) — 아직 송금하지 않은 운임 환급(받을 돈이 남아 있다). */
    @Query("SELECT COUNT(t) FROM OrderRefundTask t WHERE t.order.user.id = :userId "
            + "AND t.method = showroomz.domain.order.type.RefundMethod.BANK_TRANSFER "
            + "AND t.status = showroomz.domain.order.type.RefundTaskStatus.PENDING")
    long countPendingTransfersByUser(@Param("userId") Long userId);
}
