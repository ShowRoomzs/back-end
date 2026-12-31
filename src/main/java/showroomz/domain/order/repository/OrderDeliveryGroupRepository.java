package showroomz.domain.order.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.TrackingAlert;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 하위주문(배송 그룹) 전이는 전부 <b>조건부 UPDATE</b>다(34 설계서 2절) — 현재 상태를 WHERE 에 넣은 UPDATE 1행
 * 확인이 경합의 최종 방어선이고, JPA 더티 체킹으로 전이하지 않는다. 역방향 전이 메서드가 하나도 없다.
 *
 * <p>준비 시작·송장 등록의 WHERE 에는 「취소 요청 PENDING 없음」과 「살아 있는 결제 취소 선점 없음」이 들어간다 —
 * 엑셀 업로드·다건 선택과 취소 요청·소비자 취소의 레이스를 검사-후-UPDATE 가 아니라 UPDATE WHERE 로 막는다.
 */
public interface OrderDeliveryGroupRepository extends JpaRepository<OrderDeliveryGroup, Long>,
        OrderDeliveryGroupRepositoryCustom {

    @Query("SELECT g FROM OrderDeliveryGroup g LEFT JOIN FETCH g.groupBuy WHERE g.order.id = :orderId ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findByOrderId(@Param("orderId") Long orderId);

    /** 결제 완료 귀속의 재료 — [하위주문 id, 그 공구 인플루언서 id](49 스튜디오 성과 설계서 1-5). 공구 없는 백필 행은 빠진다. */
    @Query("SELECT g.id, gb.creator.id FROM OrderDeliveryGroup g JOIN g.groupBuy gb WHERE g.order.id = :orderId")
    List<Object[]> findCreatorIdsByOrderId(@Param("orderId") Long orderId);

    /** 게시물 귀속 — 한 번만 채운다(이미 있으면 0행). 귀속은 결제 시점의 사실이라 나중에 바꾸지 않는다. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.attributedPostId = :postId WHERE g.id = :id AND g.attributedPostId IS NULL")
    int attributePost(@Param("id") Long id, @Param("postId") Long postId);

    /**
     * 주문 배송지 변경의 잠금(C10 설계서 3-6) — 그 주문의 하위주문 전부를 id 오름차순으로. 준비 시작(#2)과 같은 행을
     * 다투므로, 잠근 뒤 본 상태가 커밋까지 유지된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM OrderDeliveryGroup g WHERE g.order.id = :orderId ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findByOrderIdForUpdate(@Param("orderId") Long orderId);

    /**
     * 발주서 행의 원본(34 설계서 3-1 ③) — 준비 시작 전이 뒤에 하위주문과 주문(배송지)을 잠금 읽기로 다시 읽는다.
     * 일반 SELECT 는 트랜잭션 시작 시점의 스냅숏을 보므로, 그사이 커밋된 배송지 변경을 놓친다.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.id IN :ids ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findAllWithOrderForShare(@Param("ids") Collection<Long> ids);

    /**
     * 클레임 신청의 잠금(35 설계서 3-6) — 하위주문 행만 잠근다(주문·마켓은 잠그지 않는다). 구매확정 배치의 조건부
     * UPDATE 와 같은 행을 다투므로, 배치가 먼저면 신청이 지고 신청이 먼저면 배치의 NOT EXISTS 가 건너뛴다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT g FROM OrderDeliveryGroup g WHERE g.id = :id")
    Optional<OrderDeliveryGroup> findForUpdate(@Param("id") Long id);

    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.id = :id AND g.market.id = :marketId")
    Optional<OrderDeliveryGroup> findOwned(@Param("id") Long id, @Param("marketId") Long marketId);

    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.id IN :ids AND g.market.id = :marketId")
    List<OrderDeliveryGroup> findAllOwned(@Param("ids") Collection<Long> ids, @Param("marketId") Long marketId);

    /** 사용자 취소 게이트(설계서 5-2) — 준비 시작 이후 그룹이 하나라도 있으면 바로 취소 불가. */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.order.id = :orderId "
            + "AND g.fulfillmentStatus NOT IN (showroomz.domain.order.type.FulfillmentStatus.PENDING, "
            + "showroomz.domain.order.type.FulfillmentStatus.NEW)")
    long countPreparedByOrder(@Param("orderId") Long orderId);

    /** 전역 송장 중복(§34-5 ③) — 종결 전 상태만. 택배사는 송장번호를 재사용하므로 UNIQUE 가 아니라 서비스 검사다. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.carrier = :carrier "
            + "AND g.trackingNumber = :trackingNumber AND g.fulfillmentStatus IN :statuses")
    List<OrderDeliveryGroup> findActiveByInvoice(@Param("carrier") DeliveryCarrier carrier,
                                                 @Param("trackingNumber") String trackingNumber,
                                                 @Param("statuses") Collection<FulfillmentStatus> statuses);

    /** 엑셀 업로드 매칭(§34-5 E3) — 주문번호는 한 주문이 하위주문 여러 건일 수 있어 하위주문번호와 함께 받는다. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order o WHERE g.market.id = :marketId "
            + "AND o.orderNumber IN :orderNumbers")
    List<OrderDeliveryGroup> findByOrderNumbers(@Param("marketId") Long marketId,
                                                @Param("orderNumbers") Collection<String> orderNumbers);

    /** 테스트 API 의 주문번호 조회 — 마켓 구분 없이 그 주문의 하위주문 전부. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order o WHERE o.orderNumber = :orderNumber ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findByOrderNumber(@Param("orderNumber") String orderNumber);

    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.market.id = :marketId "
            + "AND g.subOrderNumber IN :subOrderNumbers")
    List<OrderDeliveryGroup> findBySubOrderNumbers(@Param("marketId") Long marketId,
                                                   @Param("subOrderNumbers") Collection<String> subOrderNumbers);

    /** 업로드 검증의 전역 중복 — 행마다 조회하면 1,000행에 1,000쿼리다. 번호 IN 으로 모아 메모리에서 택배사까지 맞춘다. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.trackingNumber IN :trackingNumbers "
            + "AND g.fulfillmentStatus IN :statuses")
    List<OrderDeliveryGroup> findActiveByTrackingNumbers(@Param("trackingNumbers") Collection<String> trackingNumbers,
                                                         @Param("statuses") Collection<FulfillmentStatus> statuses);

    // ------------------------------------------------------------------ 전이(설계서 2절)

    /**
     * #1 PENDING → NEW — PAID 전이와 같은 트랜잭션(설계서 5-1). 하위주문번호를 확정한다. 발송기한은 공구가 이미 종결됐을 때만
     * 들어온다 — 종결 훅이 먼저 채운 값이 있으면 덮지 않는다({@code COALESCE}).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "g.subOrderNumber = :subOrderNumber, g.shipDueAt = COALESCE(g.shipDueAt, :shipDueAt) "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PENDING")
    int activate(@Param("id") Long id, @Param("subOrderNumber") String subOrderNumber,
                 @Param("shipDueAt") LocalDateTime shipDueAt);

    /**
     * 발송 기한 경과 자동 알림 대상 — 기한이 지났고 아직 발송 전 · 검토 중 취소 요청 없음(요청 건은 처리 지연
     * 「취소 요청 미응답」이 따로 본다) · 오늘 아직 알리지 않음(1009 기획 수정본 8-4).
     */
    @Query("SELECT g.id FROM OrderDeliveryGroup g WHERE g.shipDueAt IS NOT NULL AND g.shipDueAt < :now "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND (g.lastOverdueNoticeAt IS NULL OR g.lastOverdueNoticeAt < :todayStart) "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) ORDER BY g.id ASC")
    List<Long> findShipOverdueToNotify(@Param("now") LocalDateTime now, @Param("todayStart") LocalDateTime todayStart,
                                       Pageable pageable);

    /** 자동 알림 1회 기록 — 같은 날 두 번 세지 않는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.overdueNoticeCount = g.overdueNoticeCount + 1, g.lastOverdueNoticeAt = :now "
            + "WHERE g.id = :id AND (g.lastOverdueNoticeAt IS NULL OR g.lastOverdueNoticeAt < :todayStart)")
    int recordOverdueNotice(@Param("id") Long id, @Param("now") LocalDateTime now,
                            @Param("todayStart") LocalDateTime todayStart);

    /** 배송완료일 정정(어드민 06a B3) — 소비자 수령일 이의. 구매확정 기산점도 같은 날로 되돌린다(교환 재시작이 없을 때). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.deliveredAt = :deliveredAt, "
            + "g.deliveredSource = showroomz.domain.order.type.DeliveredSource.ADMIN, g.deliveredBy = :adminId "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED")
    int correctDeliveredAt(@Param("id") Long id, @Param("deliveredAt") LocalDateTime deliveredAt,
                           @Param("adminId") Long adminId);

    /** 어드민 예외 관리 — 발송 기한 경과(06d 처리 지연). 검토 중 취소 요청 건은 「취소 요청 미응답」이 따로 보므로 뺀다. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.shipDueAt IS NOT NULL AND g.shipDueAt < :now "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) ORDER BY g.shipDueAt ASC")
    List<OrderDeliveryGroup> findShipOverdueForAdmin(@Param("now") LocalDateTime now, Pageable limit);

    /**
     * 어드민 예외 관리 — 배송 이상(집화 확인 필요 · 추적 정지 · 반송 중 · 06d 배송 예외). 반송은 완료 감지 뒤에도 상태가
     * {@code RETURNING}에 머무르므로(환불로 종결) 완료가 감지된 건은 뺀다 — 결과는 환불 관리의 몫이다.
     */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE "
            + "(g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING AND g.trackingAlert IS NOT NULL) "
            + "OR (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING "
            + "AND g.returnCompletedAt IS NULL) "
            + "OR (g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.SHIPPING) AND EXISTS (SELECT s FROM OrderShipment s, OrderProduct p WHERE s.deliveryGroupId = g.id "
            + "    AND p.shipmentId = s.id AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID "
            + "    AND s.deliveredAt IS NULL AND s.returnCompletedAt IS NULL "
            + "    AND (s.trackingAlert IS NOT NULL OR s.returnDetectedAt IS NOT NULL))) ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findDeliveryExceptionsForAdmin(Pageable limit);

    /** 구매확정 기산점 직접 설정 — 배송완료일 정정이 기산점을 같은 만큼 옮길 때(어드민 06a B3). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.confirmRestartAt = :at WHERE g.id = :id")
    int setConfirmRestartAt(@Param("id") Long id, @Param("at") LocalDateTime at);

    /** 운영자 대행 송장 등록(어드민 06a B4) — 브랜드 송장 등록과 같은 조건 · 마켓 조건 없음. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "g.carrier = :carrier, g.trackingNumber = :trackingNumber, g.shippedAt = :now "
            + "WHERE g.id = :id "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int registerInvoiceByAdmin(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                               @Param("trackingNumber") String trackingNumber, @Param("now") LocalDateTime now);

    /** 운영자 대행 직권 취소(어드민 06a B4 · B5 미발송분) — 브랜드 직권 취소와 같은 조건 · 마켓 조건 없음. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, "
            + "g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = showroomz.domain.order.type.OrderCancelType.SELLER_DIRECT, "
            + "g.cancelActorType = showroomz.domain.order.type.FulfillmentActorType.ADMIN, "
            + "g.cancelReasonCode = :reasonCode, g.cancelReasonDetail = :reasonDetail "
            + "WHERE g.id = :id "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int cancelByAdmin(@Param("id") Long id,
                      @Param("reasonCode") showroomz.domain.order.type.SellerCancelReason reasonCode,
                      @Param("reasonDetail") String reasonDetail, @Param("now") LocalDateTime now);

    /** 공구 종결 훅의 대상 N 값들 — 아직 기한이 없는 결제 대기 · 신규 · 상품준비중(1009 기획 수정본 1-2). */
    @Query("SELECT DISTINCT g.shipDueBusinessDays FROM OrderDeliveryGroup g WHERE g.groupBuy.id = :groupBuyId "
            + "AND g.shipDueAt IS NULL AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PENDING, "
            + "showroomz.domain.order.type.FulfillmentStatus.NEW, showroomz.domain.order.type.FulfillmentStatus.PREPARING)")
    List<Integer> findShipDueBusinessDaysAwaitingDue(@Param("groupBuyId") Long groupBuyId);

    /**
     * 공구 종결 시 발송기한 확정 — 같은 N 의 그룹을 한 번에. 공구 종결 트랜잭션 안이라 영속성 컨텍스트를 비우지 않는다
     * (종결 경로가 이어서 공구 엔티티를 고친다). 취소 요청으로 멈춰 있으면 멈춘 시각을 공구 종료 시각으로 옮긴다 — 기한은 그때부터 센다.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.shipDueAt = :shipDueAt, "
            + "g.shipDuePausedAt = CASE WHEN g.shipDuePausedAt < :endedAt THEN :endedAt ELSE g.shipDuePausedAt END "
            + "WHERE g.groupBuy.id = :groupBuyId "
            + "AND g.shipDueBusinessDays = :businessDays AND g.shipDueAt IS NULL "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PENDING, "
            + "showroomz.domain.order.type.FulfillmentStatus.NEW, showroomz.domain.order.type.FulfillmentStatus.PREPARING)")
    int assignShipDue(@Param("groupBuyId") Long groupBuyId, @Param("businessDays") Integer businessDays,
                      @Param("shipDueAt") LocalDateTime shipDueAt, @Param("endedAt") LocalDateTime endedAt);

    /** #2 NEW → PREPARING — 소비자 단순 취소권 종료(약관 제17조②). 되돌리기 없음. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "g.prepareStartedAt = :now, g.prepareStartedBy = :sellerId "
            + "WHERE g.id = :id AND g.market.id = :marketId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.NEW "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int startPreparation(@Param("id") Long id, @Param("marketId") Long marketId, @Param("sellerId") Long sellerId,
                         @Param("now") LocalDateTime now);

    /**
     * 일부 항목만 보낼 수 있는가(68 계획 3-6 · AH-15) — 송장 등록과 같은 조건(상품준비중 · 취소 요청 · 결제 취소 요청 없음).
     * {@code marketId} 가 null 이면 운영자 대행이다.
     */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.id = :id AND (:marketId IS NULL OR g.market.id = :marketId) "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    long countShippable(@Param("id") Long id, @Param("marketId") Long marketId);

    /** 대표 송장 바꾸기(AH-15 · 송장 수정이 항목을 옮길 때) — 배송중만. 추적 값을 지워 새 대표 송장 기준으로 다시 판정한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.carrier = :carrier, g.trackingNumber = :trackingNumber, "
            + "g.trackingAlert = NULL, g.lastTrackingAt = NULL, g.pickedUpAt = NULL "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int updateRepresentativeInvoice(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                                    @Param("trackingNumber") String trackingNumber);

    /** 남은 항목이 취소 · 반품돼 보낼 것이 없어진 하위주문 → 배송중(AH-15 6번). 발송 시각은 마지막 송장 등록 시각이다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "g.carrier = :carrier, g.trackingNumber = :trackingNumber, g.shippedAt = :shippedAt "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING")
    int startShippingByProgress(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                                @Param("trackingNumber") String trackingNumber, @Param("shippedAt") LocalDateTime shippedAt);

    /** 송장이 한 장인 하위주문으로 넘어갈 때 송장에 쌓인 추적 값을 옮긴다(AH-15). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.pickedUpAt = :pickedUpAt, g.lastTrackingAt = :lastTrackingAt, "
            + "g.trackingAlert = :alert, g.stallChoice = :stallChoice, g.stallChoiceAt = :stallChoiceAt, "
            + "g.stallChoiceOpenAt = :stallChoiceOpenAt WHERE g.id = :id")
    int copyTracking(@Param("id") Long id, @Param("pickedUpAt") LocalDateTime pickedUpAt,
                     @Param("lastTrackingAt") LocalDateTime lastTrackingAt, @Param("alert") TrackingAlert alert,
                     @Param("stallChoice") showroomz.domain.order.type.StallChoice stallChoice,
                     @Param("stallChoiceAt") LocalDateTime stallChoiceAt,
                     @Param("stallChoiceOpenAt") LocalDateTime stallChoiceOpenAt);

    /** 남은 송장이 모두 도착 → 배송완료(AH-15 3 · 5번). {@code restartAt}은 마지막 도착보다 늦은 구매확정 기산점 — 없으면 null. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED, "
            + "g.deliveredAt = :deliveredAt, g.deliveredSource = showroomz.domain.order.type.DeliveredSource.TRACKER, "
            + "g.confirmRestartAt = :restartAt, g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int markDeliveredByProgress(@Param("id") Long id, @Param("deliveredAt") LocalDateTime deliveredAt,
                                @Param("restartAt") LocalDateTime restartAt);

    /** 항목의 송장을 지워 상품준비중으로(AH-15 8번) — 배송중만. 발송 기한은 원래대로다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "g.carrier = NULL, g.trackingNumber = NULL, g.shippedAt = NULL, g.pickedUpAt = NULL, g.lastTrackingAt = NULL, "
            + "g.trackingAlert = NULL, g.stallChoice = NULL, g.stallChoiceAt = NULL, g.stallChoiceOpenAt = NULL "
            + "WHERE g.id = :id AND g.market.id = :marketId AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int backToPreparing(@Param("id") Long id, @Param("marketId") Long marketId);

    /** 남은 항목만 판매 취소한 하위주문 — 소비자 취소 상세가 읽는 사유를 남긴다. 상태는 바꾸지 않는다(AH-15 6번). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.cancelActorType = :actor, g.cancelReasonCode = :reasonCode, "
            + "g.cancelReasonDetail = :reasonDetail WHERE g.id = :id")
    int recordPartialSellerCancel(@Param("id") Long id,
                                  @Param("actor") showroomz.domain.order.type.FulfillmentActorType actor,
                                  @Param("reasonCode") showroomz.domain.order.type.SellerCancelReason reasonCode,
                                  @Param("reasonDetail") String reasonDetail);

    /** 송장 단위 환불로 남은 항목이 없어진 하위주문의 종결(AH-15 13번). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = :cancelType, g.cancelReasonDetail = :reason, g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PREPARING, showroomz.domain.order.type.FulfillmentStatus.SHIPPING)")
    int cancelByShipmentRefund(@Param("id") Long id,
                               @Param("cancelType") showroomz.domain.order.type.OrderCancelType cancelType,
                               @Param("reason") String reason, @Param("now") LocalDateTime now);

    /** 송장 입력 양식의 대상(AH-16 ①) — 상품준비중 · 취소 요청 없음 · 발송 기한 빠른 순. */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.market.id = :marketId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "ORDER BY g.shipDueAt ASC NULLS LAST, g.id ASC")
    List<OrderDeliveryGroup> findShippableForTemplate(@Param("marketId") Long marketId);

    /** #3 PREPARING → SHIPPING — 송장 등록 확정. {@code shipped_at}이 발송기한 판정값이다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "g.carrier = :carrier, g.trackingNumber = :trackingNumber, g.shippedAt = :now "
            + "WHERE g.id = :id AND g.market.id = :marketId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.PREPARING "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int registerInvoice(@Param("id") Long id, @Param("marketId") Long marketId,
                        @Param("carrier") DeliveryCarrier carrier, @Param("trackingNumber") String trackingNumber,
                        @Param("now") LocalDateTime now);

    /**
     * 송장 수정(§34-6) — 배송중만 · 반송중 불가. {@code shipped_at}은 유지한다(수정으로 기한 위반이 세탁되면 안 된다).
     * 알림·최종 갱신·집화 시각을 리셋해 감시 배치가 새 송장 기준으로 다시 판정한다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.carrier = :carrier, g.trackingNumber = :trackingNumber, "
            + "g.trackingAlert = NULL, g.lastTrackingAt = NULL, g.pickedUpAt = NULL, "
            + "g.stallChoiceOpenAt = CASE WHEN g.stallChoice IS NULL THEN NULL ELSE g.stallChoiceOpenAt END "
            + "WHERE g.id = :id AND g.market.id = :marketId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int updateInvoice(@Param("id") Long id, @Param("marketId") Long marketId,
                      @Param("carrier") DeliveryCarrier carrier, @Param("trackingNumber") String trackingNumber);

    /**
     * #7 직권 취소(E5) — NEW·PREPARING 허용(설계서 0-7) · 취소 요청 PENDING 이 걸려 있으면 선처리 요구로 0행.
     * 소비자 취소가 PG 응답 대기(CANCEL_REQUESTED)인 주문도 0행이다 — 그 취소가 수렴하면서 재고·환불을 처리하므로,
     * 여기서 겹치면 재고가 두 번 돌아가고 PG 환불과 별개로 운영자 환불 큐까지 쌓인다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, "
            + "g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = showroomz.domain.order.type.OrderCancelType.SELLER_DIRECT, "
            + "g.cancelActorType = showroomz.domain.order.type.FulfillmentActorType.SELLER, "
            + "g.cancelReasonCode = :reasonCode, g.cancelReasonDetail = :reasonDetail "
            + "WHERE g.id = :id AND g.market.id = :marketId "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND NOT EXISTS (SELECT r FROM OrderCancelRequest r WHERE r.deliveryGroup = g "
            + "    AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING) "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int cancelDirect(@Param("id") Long id, @Param("marketId") Long marketId,
                     @Param("reasonCode") showroomz.domain.order.type.SellerCancelReason reasonCode,
                     @Param("reasonDetail") String reasonDetail, @Param("now") LocalDateTime now);

    /** #7 취소 요청 전 항목 승인 — 전 항목 승인일 때만 취소 탭(§34-8). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, "
            + "g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = showroomz.domain.order.type.OrderCancelType.REQUEST_APPROVED "
            + "WHERE g.id = :id AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING)")
    int cancelByRequestApproval(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * 공구별 발송 현황(68 계획 · AH-19) — [공구 id, 공구명, 브랜드, 남은 하위주문의 가장 이른 발송 기한, 보낸 수, 남은 수]. 보낸 = 배송중 · 반송중 ·
     * 배송완료 · 구매확정, 남은 = 신규 · 상품준비중. 취소는 세지 않는다. 남은 하위주문이 있는 공구만.
     */
    @Query("SELECT gb.id, c.title, MAX(g.marketName), "
            + "MIN(CASE WHEN g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) THEN g.shipDueAt ELSE NULL END), "
            + "SUM(CASE WHEN g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.RETURNING, showroomz.domain.order.type.FulfillmentStatus.DELIVERED, "
            + "    showroomz.domain.order.type.FulfillmentStatus.CONFIRMED) THEN 1 ELSE 0 END), "
            + "SUM(CASE WHEN g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) THEN 1 ELSE 0 END) "
            + "FROM OrderDeliveryGroup g JOIN g.groupBuy gb JOIN gb.contract c "
            + "GROUP BY gb.id, c.title "
            + "HAVING SUM(CASE WHEN g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) THEN 1 ELSE 0 END) > 0")
    List<Object[]> groupBuyShippingProgress();

    /** 일부 취소의 최초 배송비 차감(AH-23) — 하위주문당 한 번. 이미 뺐으면 0. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.shippingFeeDeductedAmount = :amount, g.shippingFeeDeductedBy = 'CANCEL' "
            + "WHERE g.id = :id AND g.shippingFeeDeductedBy IS NULL")
    int markCancelShippingFeeDeducted(@Param("id") Long id, @Param("amount") int amount);

    /** 남은 상품까지 모두 취소 — 뺐던 배송비를 돌려준다(AH-23). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.shippingFeeDeductedAmount = 0 WHERE g.id = :id")
    int clearCancelShippingFeeDeducted(@Param("id") Long id);

    /** 정산 — 공구의 일부 취소 배송비 차감 [건수, 합계](AH-23 · 반품 차감과 같은 브랜드 가산). */
    @Query("SELECT COUNT(g), COALESCE(SUM(g.shippingFeeDeductedAmount), 0) FROM OrderDeliveryGroup g "
            + "WHERE g.groupBuy.id = :groupBuyId AND g.shippingFeeDeductedAmount > 0")
    List<Object[]> sumCancelShippingFeeDeductedByGroupBuy(@Param("groupBuyId") Long groupBuyId);

    /** #7 소비자 전액 취소 — PG 취소 확인 뒤 주문 전이와 같은 트랜잭션에서(설계서 5-2). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, "
            + "g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = showroomz.domain.order.type.OrderCancelType.CONSUMER "
            + "WHERE g.order.id = :orderId AND g.fulfillmentStatus IN "
            + "(showroomz.domain.order.type.FulfillmentStatus.NEW, showroomz.domain.order.type.FulfillmentStatus.PREPARING)")
    int cancelByConsumer(@Param("orderId") Long orderId, @Param("now") LocalDateTime now);

    // ------------------------------------------------------------------ 감시 배치(설계서 3-3 · 3-4)
    //
    // 추적 반영 전이는 전부 「폴링 당시의 송장(carrier · tracking_number)」을 WHERE 에 넣는다 — 폴링과 반영 사이에
    // 셀러가 송장을 고치면 구 송장의 결과(배송완료·반송·이벤트 시각)가 새 송장에 덮이면 안 된다(N11).

    /** 첫 이벤트가 곧 집화다(집화 전에는 추적 데이터가 없다) — {@code picked_up_at}은 비어 있을 때 1회만 적는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.lastTrackingAt = :at, g.pickedUpAt = COALESCE(g.pickedUpAt, :at) "
            + "WHERE g.id = :id "
            + "AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.RETURNING)")
    int touchTracking(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                      @Param("trackingNumber") String trackingNumber, @Param("at") LocalDateTime at);

    /**
     * 택배사별 실제 소요일 표본 — [carrier, picked_up_at, delivered_at]. 추적이 확인한 배송완료만(직권 처리는 실제 도착 시각이 아니다).
     * 집계는 {@code DeliveryArrivalEstimator}가 한다.
     */
    @Query("SELECT g.carrier, g.pickedUpAt, g.deliveredAt FROM OrderDeliveryGroup g "
            + "WHERE g.deliveredAt >= :since AND g.pickedUpAt IS NOT NULL AND g.carrier IS NOT NULL "
            + "AND g.deliveredSource = showroomz.domain.order.type.DeliveredSource.TRACKER")
    List<Object[]> findTransitSamples(@Param("since") LocalDateTime since);

    /** 운영자 분실 판정(어드민 06a · 41 보고 3번) — 추적 정지 배지가 있는 배송중 하위주문만. 재고 원복 없음(상품이 없다). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.statusAtCancel = g.fulfillmentStatus, "
            + "g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CANCELLED, "
            + "g.cancelledAt = :now, g.cancelType = showroomz.domain.order.type.OrderCancelType.LOST, "
            + "g.cancelReasonDetail = :reason, g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND NOT EXISTS (SELECT p FROM Payment p WHERE p.order = g.order "
            + "    AND p.status = showroomz.domain.payment.type.PaymentStatus.CANCEL_REQUESTED)")
    int markLostByAdmin(@Param("id") Long id, @Param("reason") String reason, @Param("now") LocalDateTime now);

    /** 운영자 배송완료 판정(어드민 06a · 41 보고 3번) — 추적 정지 배지가 있는 배송중 하위주문만. 구매확정 타이머가 여기서 시작한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED, "
            + "g.deliveredAt = :deliveredAt, g.deliveredSource = showroomz.domain.order.type.DeliveredSource.ADMIN_STALLED, "
            + "g.deliveredBy = :adminId, g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED")
    int markDeliveredByAdmin(@Param("id") Long id, @Param("deliveredAt") LocalDateTime deliveredAt,
                             @Param("adminId") Long adminId);

    /** #5 SHIPPING → DELIVERED — 자동 확인. 운영자 직권은 어드민 모듈이 별도 메서드로 간다(범위 밖). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED, "
            + "g.deliveredAt = :deliveredAt, g.deliveredSource = showroomz.domain.order.type.DeliveredSource.TRACKER, "
            + "g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int markDeliveredByTracker(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                               @Param("trackingNumber") String trackingNumber,
                               @Param("deliveredAt") LocalDateTime deliveredAt);

    /** #4 SHIPPING → RETURNING — 반송 코드 감지. 구매확정 타이머 취소는 구조적이다(DELIVERED 가 아니므로). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING, "
            + "g.returnDetectedAt = :at, g.trackingAlert = NULL "
            + "WHERE g.id = :id AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING")
    int markReturning(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                      @Param("trackingNumber") String trackingNumber, @Param("at") LocalDateTime at);

    /** 반송 완료 입고 — 1회만(환불 큐 중복 편입 방지). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.returnCompletedAt = :at WHERE g.id = :id "
            + "AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING "
            + "AND g.returnCompletedAt IS NULL")
    int markReturnCompleted(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                            @Param("trackingNumber") String trackingNumber, @Param("at") LocalDateTime at);

    /**
     * 소비자가 재발송 · 환불을 골랐는데 아직 처리되지 않은 하위주문(68 계획 · AH-18 ②) — 새 송장을 등록하면 배지가 지워지고, 환불하면
     * 취소로 바뀐다.
     */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order WHERE g.stallChoiceAt IS NOT NULL "
            + "AND g.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "ORDER BY g.stallChoiceAt ASC, g.id ASC")
    List<OrderDeliveryGroup> findStallChoicesUnhandled(Pageable limit);

    /** 배지 설정 — 같은 값이면 0행(이력 1회 규칙). STALLED 는 PICKUP_UNCONFIRMED 를 덮어쓸 수 있다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.trackingAlert = :alert WHERE g.id = :id "
            + "AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND (g.trackingAlert IS NULL OR g.trackingAlert <> :alert)")
    int setTrackingAlert(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                         @Param("trackingNumber") String trackingNumber, @Param("alert") TrackingAlert alert);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.trackingAlert = NULL, "
            + "g.stallChoiceOpenAt = CASE WHEN g.stallChoice IS NULL THEN NULL ELSE g.stallChoiceOpenAt END "
            + "WHERE g.id = :id "
            + "AND g.carrier = :carrier AND g.trackingNumber = :trackingNumber AND g.trackingAlert IS NOT NULL")
    int clearTrackingAlert(@Param("id") Long id, @Param("carrier") DeliveryCarrier carrier,
                           @Param("trackingNumber") String trackingNumber);

    /** 추적 정지 판정 — 소비자 선택 개방 시각을 정한다(1021 기-15). 이미 골랐거나 열려 있으면 그대로. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.stallChoiceOpenAt = :openAt WHERE g.id = :id "
            + "AND g.stallChoice IS NULL AND g.stallChoiceOpenAt IS NULL")
    int openStallChoice(@Param("id") Long id, @Param("openAt") LocalDateTime openAt);

    /**
     * 소비자 선택 개방 알림 대상(통합 요청 C5) — 배송중 ∧ 추적 정지 ∧ 미선택 ∧ 개방 시각이 (since, now]. 알림은 dedupKey 로 한 번만
     * 쓰이므로 회차마다 같은 행을 다시 집어도 된다 — 창(since)은 스캔 범위만 줄인다.
     */
    @Query("SELECT g FROM OrderDeliveryGroup g JOIN FETCH g.order o JOIN FETCH o.user "
            + "WHERE g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND g.stallChoice IS NULL AND g.stallChoiceOpenAt > :since AND g.stallChoiceOpenAt <= :now "
            + "ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findStallChoicesOpened(@Param("since") LocalDateTime since, @Param("now") LocalDateTime now,
                                                    Pageable pageable);

    /** 소비자 선택(1021 기-15) — 배송중 ∧ 추적 정지 ∧ 개방 ∧ 미선택. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.stallChoice = :choice, g.stallChoiceAt = :now WHERE g.id = :id "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.trackingAlert = showroomz.domain.order.type.TrackingAlert.STALLED "
            + "AND g.stallChoice IS NULL AND g.stallChoiceOpenAt IS NOT NULL AND g.stallChoiceOpenAt <= :now")
    int chooseStall(@Param("id") Long id, @Param("choice") showroomz.domain.order.type.StallChoice choice,
                    @Param("now") LocalDateTime now);

    /**
     * #6 DELIVERED → CONFIRMED — 배송완료 + 7일(약관 제19조①). 기준 시각은 교환 재발송이 도착했으면 그 시각이다
     * ({@code confirm_restart_at} · 35 설계서 3-6). <b>보류 클레임</b>(진행 중이고 거절되지 않은 반품·교환)이 있으면
     * 확정하지 않는다 — 거절 보류·거절 반송만 남은 하위주문은 확정된다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CONFIRMED, "
            + "g.confirmedAt = :now "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED "
            + "AND g.confirmPausedAt IS NULL "
            + "AND COALESCE(g.confirmRestartAt, g.deliveredAt) <= :threshold "
            + "AND NOT EXISTS (SELECT c FROM OrderClaim c WHERE c.deliveryGroup = g "
            + "    AND c.status <> showroomz.domain.order.type.ClaimStatus.COMPLETED AND c.rejectedAt IS NULL)")
    int confirmPurchase(@Param("id") Long id, @Param("now") LocalDateTime now,
                        @Param("threshold") LocalDateTime threshold);

    /**
     * #6' SHIPPING → CONFIRMED — <b>배송완료 미확인</b> 자동 구매확정(대표 결정 2026-11-10). 송장 등록(발송 확정 {@code shipped_at})
     * + N일(기본 28)이 지나도 배송완료가 확인되지 않은 배송중 하위주문이다. 소비자가 추적 정지 선택(재발송 · 환불)을 했거나 보류
     * 클레임이 있으면 확정하지 않는다. {@code delivered_at} 은 채우지 않는다 — 배송완료는 사실로 확인되지 않았다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CONFIRMED, "
            + "g.confirmedAt = :now "
            + "WHERE g.id = :id AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.deliveredAt IS NULL AND g.shippedAt IS NOT NULL AND g.shippedAt <= :shippedBefore "
            + "AND g.stallChoice IS NULL "
            + "AND NOT EXISTS (SELECT s FROM OrderShipment s, OrderProduct p WHERE s.deliveryGroupId = g.id "
            + "    AND p.shipmentId = s.id AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID "
            + "    AND (s.stallChoice IS NOT NULL OR s.returnDetectedAt IS NOT NULL)) "
            + "AND NOT EXISTS (SELECT c FROM OrderClaim c WHERE c.deliveryGroup = g "
            + "    AND c.status <> showroomz.domain.order.type.ClaimStatus.COMPLETED AND c.rejectedAt IS NULL)")
    int confirmUndelivered(@Param("id") Long id, @Param("now") LocalDateTime now,
                           @Param("shippedBefore") LocalDateTime shippedBefore);

    /**
     * 교환 재발송 도착 — 구매확정 N일을 그 시각부터 다시 센다(35 설계서 3-4 · §35-7). 최초 배송완료 시각은 덮지 않는다.
     * 같은 하위주문에 교환이 여럿이면 가장 늦은 도착이 기준이다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.confirmRestartAt = :at "
            + "WHERE g.id = :id AND (g.confirmRestartAt IS NULL OR g.confirmRestartAt < :at)")
    int restartConfirmTimer(@Param("id") Long id, @Param("at") LocalDateTime at);

    /** 구매확정 타이머 정지 — 배송완료이고 아직 멈추지 않았을 때만(먼저 멈춘 시각을 유지한다 · 1009 기획 수정본 4-2). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.confirmPausedAt = :now WHERE g.id = :id "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED "
            + "AND g.confirmPausedAt IS NULL")
    int pauseConfirmTimer(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * 구매확정 타이머 재개 — 정지한 시간만큼 민 기산점을 적고 정지를 푼다. 읽은 정지 시각을 WHERE 에 넣어 두 재개가 겹치면
     * 하나만 통과한다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE OrderDeliveryGroup g SET g.confirmRestartAt = :base, g.confirmPausedAt = :pausedAt2 "
            + "WHERE g.id = :id AND g.confirmPausedAt = :pausedAt")
    int resumeConfirmTimer(@Param("id") Long id, @Param("pausedAt") LocalDateTime pausedAt,
                           @Param("base") LocalDateTime base, @Param("pausedAt2") LocalDateTime nextPausedAt);

    /**
     * 타이머를 멈춰 두는 진행 중 클레임이 있는가 — 반려되지 않았고 종결 전 · 결제 대기(아직 접수 전) 제외.
     * 확정 조건의 NOT EXISTS 와 같은 기준이다(결제 대기만 다르다 — 확정은 안전하게 막고, 정지는 접수된 것만 센다).
     */
    @Query("SELECT COUNT(c) > 0 FROM OrderClaim c WHERE c.deliveryGroup.id = :id "
            + "AND c.status <> showroomz.domain.order.type.ClaimStatus.COMPLETED "
            + "AND c.status <> showroomz.domain.order.type.ClaimStatus.PAYMENT_PENDING AND c.rejectedAt IS NULL")
    boolean existsTimerHoldingClaim(@Param("id") Long id);

    // ------------------------------------------------------------------ 배치 대상

    /** 추적 대상 — id 커서({@code afterId} 초과)로 이어 읽는다. 첫 페이지는 0. */
    @Query("SELECT g FROM OrderDeliveryGroup g WHERE g.fulfillmentStatus IN :statuses "
            + "AND g.carrier IS NOT NULL AND g.trackingNumber IS NOT NULL AND g.id > :afterId "
            // 송장이 여러 장이면 송장 추적이 전부 본다(AH-15 7번).
            + "AND (SELECT COUNT(s) FROM OrderShipment s WHERE s.deliveryGroupId = g.id) <= 1 ORDER BY g.id ASC")
    List<OrderDeliveryGroup> findTrackingTargets(@Param("statuses") Collection<FulfillmentStatus> statuses,
                                                 @Param("afterId") Long afterId, Pageable pageable);

    /** 구매확정 대상 — {@link #confirmPurchase}와 같은 조건(보류 클레임이 있는 하위주문은 회차마다 다시 집히지 않는다). */
    @Query("SELECT g.id FROM OrderDeliveryGroup g "
            + "WHERE g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED "
            + "AND g.confirmPausedAt IS NULL "
            + "AND COALESCE(g.confirmRestartAt, g.deliveredAt) <= :threshold "
            + "AND NOT EXISTS (SELECT c FROM OrderClaim c WHERE c.deliveryGroup = g "
            + "    AND c.status <> showroomz.domain.order.type.ClaimStatus.COMPLETED AND c.rejectedAt IS NULL) "
            + "ORDER BY COALESCE(g.confirmRestartAt, g.deliveredAt) ASC, g.id ASC")
    List<Long> findIdsToConfirm(@Param("threshold") LocalDateTime threshold, Pageable pageable);

    /** 배송완료 미확인 자동 구매확정 대상 — {@link #confirmUndelivered}와 같은 조건. */
    @Query("SELECT g.id FROM OrderDeliveryGroup g "
            + "WHERE g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.SHIPPING "
            + "AND g.deliveredAt IS NULL AND g.shippedAt IS NOT NULL AND g.shippedAt <= :shippedBefore "
            + "AND g.stallChoice IS NULL "
            + "AND NOT EXISTS (SELECT s FROM OrderShipment s, OrderProduct p WHERE s.deliveryGroupId = g.id "
            + "    AND p.shipmentId = s.id AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID "
            + "    AND (s.stallChoice IS NOT NULL OR s.returnDetectedAt IS NOT NULL)) "
            + "AND NOT EXISTS (SELECT c FROM OrderClaim c WHERE c.deliveryGroup = g "
            + "    AND c.status <> showroomz.domain.order.type.ClaimStatus.COMPLETED AND c.rejectedAt IS NULL) "
            + "ORDER BY g.shippedAt ASC, g.id ASC")
    List<Long> findIdsToConfirmUndelivered(@Param("shippedBefore") LocalDateTime shippedBefore, Pageable pageable);

    // ------------------------------------------------------------------ 카운트(요약 바 · 탭)

    /**
     * 상태별 건수 — 결제된 적 있는 주문만({@code paid_at}). 결제 후 소비자가 취소한 주문은 {@code orders.status}가
     * CANCELLED 지만 취소 탭에 있어야 한다. 탭 카운트·요약 바는 같은 응답에서 같은 데이터를 읽는다(동시 갱신).
     */
    @Query("SELECT g.fulfillmentStatus, COUNT(g) FROM OrderDeliveryGroup g WHERE g.market.id = :marketId "
            + "AND g.order.paidAt IS NOT NULL GROUP BY g.fulfillmentStatus")
    List<Object[]> countByStatus(@Param("marketId") Long marketId);

    /**
     * 검토 중 취소 요청이 걸린 그룹 수 — 이행 상태별. NEW·PREPARING 탭에서 빼고 취소 요청 탭에 더한다.
     * 취소 요청 탭 목록과 같은 기준(작업 큐 상태 · 결제된 주문)만 센다 — 작업 큐 밖에 남은 요청을 세면 카운트와 목록이 어긋난다.
     */
    @Query("SELECT g.fulfillmentStatus, COUNT(r) FROM OrderCancelRequest r JOIN r.deliveryGroup g "
            + "WHERE g.market.id = :marketId AND r.status = showroomz.domain.order.type.CancelRequestStatus.PENDING "
            + "AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "GROUP BY g.fulfillmentStatus")
    List<Object[]> countPendingCancelByStatus(@Param("marketId") Long marketId);

    /**
     * 공구별 남은 하위 주문 수 — [공구 id, 수]. 판매 포트 {@code readClosure}의 미종결과 같은 식이다(구매 확정 · 취소 · 환불이 끝난 반송은
     * 종결 · 68 계획 AG-27).
     */
    @Query("SELECT g.groupBuy.id, COUNT(g) FROM OrderDeliveryGroup g WHERE g.groupBuy.id IN :groupBuyIds "
            + "AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus NOT IN (showroomz.domain.order.type.FulfillmentStatus.PENDING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.CONFIRMED, "
            + "    showroomz.domain.order.type.FulfillmentStatus.CANCELLED) "
            + "AND NOT (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING "
            + "    AND g.returnCompletedAt IS NOT NULL "
            + "    AND EXISTS (SELECT t.id FROM OrderRefundTask t WHERE t.deliveryGroup = g "
            + "        AND t.source = showroomz.domain.order.type.RefundTaskSource.RETURN_COMPLETED "
            + "        AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE)) "
            + "GROUP BY g.groupBuy.id")
    List<Object[]> countUnclosedByGroupBuys(@Param("groupBuyIds") Collection<Long> groupBuyIds);

    /** 공구별 이행 상태 분포 — 판매 포트 {@code readClosure}(공구 정산 게이트)의 원천(설계서 5-3). */
    @Query("SELECT g.fulfillmentStatus, COUNT(g) FROM OrderDeliveryGroup g WHERE g.groupBuy.id = :groupBuyId "
            + "AND g.order.paidAt IS NOT NULL GROUP BY g.fulfillmentStatus")
    List<Object[]> countByStatusForGroupBuy(@Param("groupBuyId") Long groupBuyId);

    /**
     * 반송 완료 환불이 집행된 반송중 하위주문 수 — 반송은 환불로 종결된다({@code FulfillmentStatus#isSettlementOpen} · 「RETURNING 은
     * 환불 집행 전까지 미종결」). 이행 상태는 RETURNING 에 머무르므로 상태 분포만으로는 종결을 알 수 없다 — 정산 게이트가 이 수를 뺀다.
     */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.groupBuy.id = :groupBuyId "
            + "AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING "
            + "AND g.returnCompletedAt IS NOT NULL "
            + "AND EXISTS (SELECT t.id FROM OrderRefundTask t WHERE t.deliveryGroup = g "
            + "    AND t.source = showroomz.domain.order.type.RefundTaskSource.RETURN_COMPLETED "
            + "    AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE)")
    long countReturnRefundedForGroupBuy(@Param("groupBuyId") Long groupBuyId);

    /** 배송 이상 중 배지 분 — 요약 바 「배송 이상」 = 이 값 + RETURNING 카운트 합산(§34-2). */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.market.id = :marketId "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "    showroomz.domain.order.type.FulfillmentStatus.SHIPPING) "
            + "AND (g.trackingAlert IS NOT NULL OR EXISTS (SELECT s FROM OrderShipment s, OrderProduct p WHERE s.deliveryGroupId = g.id "
            + "    AND p.shipmentId = s.id AND p.status = showroomz.domain.order.type.OrderProductStatus.PAID "
            + "    AND s.deliveredAt IS NULL AND s.returnCompletedAt IS NULL "
            + "    AND (s.trackingAlert IS NOT NULL OR s.returnDetectedAt IS NOT NULL)))")
    long countTrackingAlerts(@Param("marketId") Long marketId);

    /**
     * 성과 재구매 — 브랜드 범위(48 파트너 설계서 2-5 · 미정 ② 잠정) — 주어진 소비자 중 <b>이 마켓의 다른 공구</b>에서 기준 시각 전에
     * 결제해 구매확정된 하위주문이 있는 사람.
     */
    @Query("SELECT DISTINCT o.user.id FROM OrderDeliveryGroup g JOIN g.order o "
            + "WHERE g.market.id = :marketId AND g.groupBuy.id <> :groupBuyId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CONFIRMED "
            + "AND o.paidAt < :before AND o.user.id IN :userIds")
    List<Long> findRepeatBuyersInMarket(@Param("marketId") Long marketId, @Param("groupBuyId") Long groupBuyId,
                                        @Param("before") LocalDateTime before,
                                        @Param("userIds") Collection<Long> userIds);

    /**
     * 성과 재구매 — 인플루언서 범위(49 스튜디오 설계서 0-11 「이전 내 공구에서도 구매」) — 주어진 소비자 중 <b>같은 인플루언서의 다른
     * 공구</b>에서 기준 시각 전에 결제해 구매확정된 하위주문이 있는 사람.
     */
    @Query("SELECT DISTINCT o.user.id FROM OrderDeliveryGroup g JOIN g.order o JOIN g.groupBuy gb "
            + "WHERE gb.creator.id = :creatorId AND gb.id <> :groupBuyId "
            + "AND g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.CONFIRMED "
            + "AND o.paidAt < :before AND o.user.id IN :userIds")
    List<Long> findRepeatBuyersWithCreator(@Param("creatorId") Long creatorId, @Param("groupBuyId") Long groupBuyId,
                                           @Param("before") LocalDateTime before,
                                           @Param("userIds") Collection<Long> userIds);

    /** 성과 모집단(48 파트너 설계서 0-3) — 결제 완료 하위주문이 1건 이상인 공구인가. */
    @Query("SELECT COUNT(g) > 0 FROM OrderDeliveryGroup g WHERE g.groupBuy.id = :groupBuyId "
            + "AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus <> showroomz.domain.order.type.FulfillmentStatus.PENDING")
    boolean existsPaidForGroupBuy(@Param("groupBuyId") Long groupBuyId);

    // ------------------------------------------------------------------ 어드민 브랜드 상세(52 설계서 2-5 · 4-1)

    /** 발송 기한 경과 — 작업 큐(신규 · 준비중) 중 기한이 지난 결제 하위주문. 취소 요청 검토로 기한이 멈춘 건은 뺀다. 레일 「진행 중」 칩. */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.market.id = :marketId AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND g.shipDueAt IS NOT NULL AND g.shipDueAt < :now AND g.shipDuePausedAt IS NULL")
    long countShipOverdue(@Param("marketId") Long marketId, @Param("now") LocalDateTime now);

    /** 파트너 홈 「급한 일」 기한 지난 송장(1226 AK-28) — [공구 id(없으면 null), 공구명, 발송 기한, 건수]. {@link #countShipOverdue} 와 같은 조건. */
    @Query("SELECT gb.id, c.title, g.shipDueAt, COUNT(g) FROM OrderDeliveryGroup g LEFT JOIN g.groupBuy gb "
            + "LEFT JOIN gb.contract c WHERE g.market.id = :marketId AND g.order.paidAt IS NOT NULL "
            + "AND g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "    showroomz.domain.order.type.FulfillmentStatus.PREPARING) "
            + "AND g.shipDueAt IS NOT NULL AND g.shipDueAt < :now AND g.shipDuePausedAt IS NULL "
            + "GROUP BY gb.id, c.title, g.shipDueAt ORDER BY g.shipDueAt ASC")
    List<Object[]> findShipOverdueByGroupBuy(@Param("marketId") Long marketId, @Param("now") LocalDateTime now,
                                             org.springframework.data.domain.Pageable pageable);

    /**
     * 미종결 하위주문 — 탈퇴 조건 ③(§51-5). 정의는 공구 정산 게이트와 같다({@code FulfillmentStatus#isSettlementOpen}) — 반송중은
     * 반송 완료 환불이 집행돼야 종결이다.
     */
    @Query("SELECT COUNT(g) FROM OrderDeliveryGroup g WHERE g.market.id = :marketId AND g.order.paidAt IS NOT NULL "
            + "AND (g.fulfillmentStatus IN (showroomz.domain.order.type.FulfillmentStatus.NEW, "
            + "        showroomz.domain.order.type.FulfillmentStatus.PREPARING, "
            + "        showroomz.domain.order.type.FulfillmentStatus.SHIPPING, "
            + "        showroomz.domain.order.type.FulfillmentStatus.DELIVERED) "
            + "  OR (g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.RETURNING "
            + "      AND NOT (g.returnCompletedAt IS NOT NULL AND EXISTS (SELECT t.id FROM OrderRefundTask t "
            + "          WHERE t.deliveryGroup = g "
            + "          AND t.source = showroomz.domain.order.type.RefundTaskSource.RETURN_COMPLETED "
            + "          AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE))))")
    long countUnclosedByMarket(@Param("marketId") Long marketId);

    /**
     * 파트너 홈 달력 「발송 기한」(1017 설계서 4-3) — [공구 id, 발송기한]. 기한은 공구 종료 사건에서 일괄 계산되므로 공구당 1~2개다.
     * 결제된 하위주문 중 취소되지 않은 것만 본다. 취소 요청 검토로 멈춘 기한은 정해진 날짜가 아니라 뺀다.
     */
    @Query("SELECT DISTINCT g.groupBuy.id, g.shipDueAt FROM OrderDeliveryGroup g WHERE g.market.id = :marketId "
            + "AND g.order.paidAt IS NOT NULL AND g.groupBuy IS NOT NULL "
            + "AND g.fulfillmentStatus <> showroomz.domain.order.type.FulfillmentStatus.CANCELLED "
            + "AND g.shipDuePausedAt IS NULL AND g.shipDueAt >= :from AND g.shipDueAt < :to")
    List<Object[]> findShipDueForMarket(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to);

    // ------------------------------------------------------------------ 부가세 신고 자료(68 계획 3-4 · AI-38)

    /**
     * 기간에 구매확정된 하위주문 — [하위주문 id, 주문번호, 결제 시각, 배송 완료 시각, 구매확정 시각, 결제수단, 배송비, 상품 금액 합(전 상품)].
     * 자동 구매확정도 같은 {@code confirmedAt} 이다.
     */
    @Query("SELECT g.id, o.orderNumber, o.paidAt, g.deliveredAt, g.confirmedAt, pay.method, g.deliveryFee, "
            + "(SELECT COALESCE(SUM(op.price * op.quantity), 0) FROM OrderProduct op WHERE op.deliveryGroup = g) "
            + "FROM OrderDeliveryGroup g JOIN g.order o, showroomz.domain.payment.entity.Payment pay "
            + "WHERE pay.paymentId = o.paidPaymentId AND g.market.id = :marketId "
            + "AND g.confirmedAt >= :from AND g.confirmedAt < :to ORDER BY g.confirmedAt ASC, g.id ASC")
    List<Object[]> findConfirmedForVat(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                       @Param("to") LocalDateTime to);

    /**
     * 하위주문들의 완료된 환불 — [하위주문 id, 환불 금액, 환불 시각]. 환불 시각 = PG 취소 집행 또는 계좌 송금 시각.
     */
    @Query("SELECT t.deliveryGroup.id, t.refundAmount, COALESCE(t.executedAt, t.transferredAt) "
            + "FROM OrderRefundTask t WHERE t.deliveryGroup.id IN :groupIds "
            + "AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE")
    List<Object[]> findDoneRefundsForGroups(@Param("groupIds") java.util.Collection<Long> groupIds);

    /**
     * 기간에 끝난 <b>구매확정 뒤</b> 환불 — [하위주문 id, 주문번호, 결제 시각, 배송 완료 시각, 구매확정 시각, 결제수단, 환불 금액, 환불 시각].
     * 환불은 환불한 날의 기간에 넣는다(구매확정이 앞 기간이어도).
     */
    @Query("SELECT g.id, o.orderNumber, o.paidAt, g.deliveredAt, g.confirmedAt, pay.method, t.refundAmount, "
            + "COALESCE(t.executedAt, t.transferredAt) "
            + "FROM OrderRefundTask t JOIN t.deliveryGroup g JOIN g.order o, showroomz.domain.payment.entity.Payment pay "
            + "WHERE pay.paymentId = o.paidPaymentId AND g.market.id = :marketId AND g.confirmedAt IS NOT NULL "
            + "AND t.status = showroomz.domain.order.type.RefundTaskStatus.DONE "
            + "AND COALESCE(t.executedAt, t.transferredAt) > g.confirmedAt "
            + "AND COALESCE(t.executedAt, t.transferredAt) >= :from AND COALESCE(t.executedAt, t.transferredAt) < :to "
            + "ORDER BY COALESCE(t.executedAt, t.transferredAt) ASC")
    List<Object[]> findRefundsAfterConfirmForVat(@Param("marketId") Long marketId, @Param("from") LocalDateTime from,
                                                 @Param("to") LocalDateTime to);

    /** 판매한 내역이 하나라도 있는가 — 부가세 자료의 고를 수 있는 기간 시작. 가장 이른 구매확정 시각. */
    @Query("SELECT MIN(g.confirmedAt) FROM OrderDeliveryGroup g WHERE g.market.id = :marketId AND g.confirmedAt IS NOT NULL")
    LocalDateTime findFirstConfirmedAt(@Param("marketId") Long marketId);
}
