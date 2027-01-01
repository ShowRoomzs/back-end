package showroomz.domain.order.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.DateTimeExpression;
import com.querydsl.core.types.dsl.DateTimePath;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.contract.entity.QContract;
import showroomz.domain.groupbuy.entity.QGroupBuy;
import showroomz.domain.order.entity.QOrder;
import showroomz.domain.order.entity.QOrderCancelRequest;
import showroomz.domain.order.entity.QOrderDeliveryGroup;
import showroomz.domain.order.entity.QOrderProduct;
import showroomz.domain.order.entity.QOrderShipment;
import showroomz.domain.order.type.CancelRequestStatus;
import showroomz.domain.order.type.AdminOrderSearchType;
import showroomz.domain.order.type.AdminOrderSort;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.domain.payment.entity.QPayment;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 파트너센터 주문 목록(34 설계서 4-1). 탭·조회 기준 5종·검색 4타입·정렬이 전부 동적이라 QueryDSL 로 간다.
 *
 * <p>취소 요청 오버레이는 상태가 아니라 PENDING 행의 존재다(설계서 0-2) — NEW·PREPARING 탭은 NOT EXISTS,
 * 취소 요청 탭은 EXISTS 가 상태 필터에 더해진다.
 */
@RequiredArgsConstructor
public class OrderDeliveryGroupRepositoryImpl implements OrderDeliveryGroupRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<SellerOrderRow> searchForSeller(SellerOrderSearchCondition condition, Pageable pageable) {
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        QGroupBuy gb = QGroupBuy.groupBuy;
        QContract c = QContract.contract;

        BooleanBuilder where = new BooleanBuilder()
                .and(g.market.id.eq(condition.marketId()))
                // 결제된 적 있는 주문 — 결제 후 소비자 취소(orders.status = CANCELLED)도 취소 탭에 나와야 한다.
                .and(o.paidAt.isNotNull())
                .and(g.fulfillmentStatus.in(condition.tab().getStatuses()));
        applyPendingCancelFilter(where, condition, g);
        applyDateRange(where, condition, g, o);
        applySearch(where, condition, g, o);
        if (condition.shipOverdueOnly()) {
            // 판정은 목록 오버레이 shipOverdue · 홈 숫자(countShipOverdue)와 같다.
            where.and(g.fulfillmentStatus.in(FulfillmentStatus.WORKABLE))
                    .and(g.shipDueAt.isNotNull())
                    .and(g.shipDueAt.lt(condition.now()))
                    .and(g.shipDuePausedAt.isNull());
        }
        if (condition.deliveryIssueOnly()) {
            // 판정은 요약 바 「배송 이상」(countTrackingAlerts + RETURNING)과 같다 — 기간은 목록 조건을 따른다.
            where.and(g.fulfillmentStatus.eq(FulfillmentStatus.RETURNING)
                    .or(g.fulfillmentStatus.in(FulfillmentStatus.PREPARING, FulfillmentStatus.SHIPPING)
                            .and(g.trackingAlert.isNotNull().or(liveShipment(g,
                                    s -> s.trackingAlert.isNotNull().or(s.returnDetectedAt.isNotNull()))))));
        }

        List<SellerOrderRow> content = queryFactory
                .select(Projections.constructor(SellerOrderRow.class, g, o.orderNumber, o.paidAt, o.recipientName, c.title))
                .from(g)
                .join(g.order, o)
                .leftJoin(g.groupBuy, gb)
                .leftJoin(gb.contract, c)
                .where(where)
                .orderBy(orderSpecifiers(condition, g, o))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = queryFactory.select(g.count()).from(g).join(g.order, o).where(where).fetchOne();
        return new PageImpl<>(content, pageable, total == null ? 0L : total);
    }

    @Override
    public Page<Long> searchOrderIdsForAdmin(AdminOrderSearchCondition condition, Pageable pageable) {
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        BooleanBuilder where = adminWhere(condition, g, o);
        List<Long> ids = queryFactory
                .select(o.id)
                .from(g)
                .join(g.order, o)
                .where(where)
                .groupBy(o.id, o.paidAt, o.totalAmount)
                .orderBy(adminOrder(condition, g, o))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        return new PageImpl<>(ids, pageable, countOrdersForAdmin(condition));
    }

    /** 정렬(37 설계서 8절 #2) — 기본은 결제일시 최신순. 이상 지속은 주문 안 하위주문 중 가장 오래된 추적 · 반송 감지 시각. */
    private static OrderSpecifier<?>[] adminOrder(AdminOrderSearchCondition condition, QOrderDeliveryGroup g, QOrder o) {
        AdminOrderSort sort = condition.sort() == null ? AdminOrderSort.PAID_DESC : condition.sort();
        return switch (sort) {
            case PAID_DESC -> new OrderSpecifier<?>[]{o.paidAt.desc(), o.id.desc()};
            case PAID_ASC -> new OrderSpecifier<?>[]{o.paidAt.asc(), o.id.asc()};
            case AMOUNT_DESC -> new OrderSpecifier<?>[]{o.totalAmount.desc(), o.paidAt.desc(), o.id.desc()};
            case ISSUE_OLDEST -> {
                DateTimeExpression<LocalDateTime> issueAt = Expressions.dateTimeTemplate(LocalDateTime.class,
                        "coalesce({0}, {1})", g.lastTrackingAt, g.returnDetectedAt);
                yield new OrderSpecifier<?>[]{issueAt.min().asc().nullsLast(), o.paidAt.desc(), o.id.desc()};
            }
        };
    }

    @Override
    public long countOrdersForAdmin(AdminOrderSearchCondition condition) {
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        Long total = queryFactory.select(o.id.countDistinct()).from(g).join(g.order, o)
                .where(adminWhere(condition, g, o)).fetchOne();
        return total == null ? 0L : total;
    }

    @Override
    public Map<FulfillmentStatus, Long> countOrdersByStatusForAdmin(AdminOrderSearchCondition condition) {
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        NumberExpression<Long> orders = o.id.countDistinct();
        Map<FulfillmentStatus, Long> counts = new EnumMap<>(FulfillmentStatus.class);
        queryFactory.select(g.fulfillmentStatus, orders).from(g).join(g.order, o)
                .where(adminWhere(condition, g, o)).groupBy(g.fulfillmentStatus).fetch()
                .forEach(row -> counts.put(row.get(g.fulfillmentStatus), row.get(orders)));
        return counts;
    }

    @Override
    public Map<TrackingAlert, Long> countOrdersByTrackingAlertForAdmin(AdminOrderSearchCondition condition) {
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        NumberExpression<Long> orders = o.id.countDistinct();
        Map<TrackingAlert, Long> counts = new EnumMap<>(TrackingAlert.class);
        // 하위주문 칸과 송장 칸(AH-15 7번) 어느 쪽이든 — 목록 필터와 같은 조건이라 유형마다 한 번씩 센다.
        for (TrackingAlert alert : TrackingAlert.values()) {
            Long count = queryFactory.select(orders).from(g).join(g.order, o)
                    .where(adminWhere(condition, g, o), alertIs(g, alert)).fetchOne();
            if (count != null && count > 0) {
                counts.put(alert, count);
            }
        }
        return counts;
    }

    private BooleanBuilder adminWhere(AdminOrderSearchCondition condition, QOrderDeliveryGroup g, QOrder o) {
        QOrderCancelRequest r = QOrderCancelRequest.orderCancelRequest;
        BooleanBuilder where = new BooleanBuilder().and(o.paidAt.isNotNull());
        if (condition.oneBox() != null) {
            // 한 칸 검색 — 기간 · 탭 · 조건을 무시하고 전체에서 찾는다(68 계획 · AH-21 ①).
            return where.and(oneBox(condition.oneBox(), g, o));
        }
        if (condition.cancelType() != null) {
            where.and(cancelledBy(g, condition.cancelType()));
        }
        if (condition.marketId() != null) {
            where.and(g.market.id.eq(condition.marketId()));
        }
        if (condition.groupBuyId() != null) {
            where.and(g.groupBuy.id.eq(condition.groupBuyId()));
        }
        if (condition.creatorId() != null) {
            where.and(g.groupBuy.creator.id.eq(condition.creatorId()));
        }
        if (condition.userId() != null) {
            where.and(o.user.id.eq(condition.userId()));
        }
        if (condition.paymentMethod() != null) {
            QPayment p = QPayment.payment;
            where.and(JPAExpressions.selectOne().from(p)
                    .where(p.paymentId.eq(o.paidPaymentId).and(p.method.eq(condition.paymentMethod()))).exists());
        }
        if (condition.trackingAlert() != null) {
            where.and(alertIs(g, condition.trackingAlert()));
        }
        if (condition.status() != null) {
            where.and(g.fulfillmentStatus.eq(condition.status()));
        }
        if (condition.cancelRequested()) {
            where.and(JPAExpressions.selectOne().from(r)
                    .where(r.deliveryGroup.eq(g).and(r.status.eq(CancelRequestStatus.PENDING))).exists());
        }
        if (condition.shipOverdue()) {
            where.and(g.fulfillmentStatus.in(FulfillmentStatus.NEW, FulfillmentStatus.PREPARING))
                    .and(g.shipDueAt.lt(LocalDateTime.now())).and(g.shipDuePausedAt.isNull());
        }
        if (condition.from() != null) {
            where.and(o.paidAt.goe(condition.from()));
        }
        if (condition.to() != null) {
            where.and(o.paidAt.loe(condition.to()));
        }
        switch (condition.tab()) {
            // 반송 완료가 감지된 건은 상태가 RETURNING 에 머물러도 이상이 아니다 — 환불로 종결된다(06d 와 같은 조건).
            case DELIVERY_ISSUE -> {
                where.and(g.trackingAlert.isNotNull()
                        .or(g.fulfillmentStatus.eq(FulfillmentStatus.RETURNING).and(g.returnCompletedAt.isNull()))
                        .or(liveShipment(g, s -> s.trackingAlert.isNotNull().or(s.returnDetectedAt.isNotNull()))));
                if (!condition.movedGroupIds().isEmpty()) {
                    where.and(g.id.notIn(condition.movedGroupIds()));
                }
            }
            case CANCEL -> where.and(g.fulfillmentStatus.eq(FulfillmentStatus.CANCELLED)
                    .or(JPAExpressions.selectOne().from(r)
                            .where(r.deliveryGroup.eq(g).and(r.status.eq(CancelRequestStatus.PENDING))).exists()));
            case ALL -> { /* 조건 없음 */ }
        }
        String keyword = condition.keyword() == null ? null : condition.keyword().trim();
        if (keyword != null && !keyword.isEmpty()) {
            where.and(adminKeyword(condition.searchType(), keyword, g, o));
        }
        return where;
    }

    /** 그 경로로 취소된 하위주문 — 전부 취소는 하위주문의 값, 일부만 취소된 것은 항목의 값이다. */
    private static BooleanExpression cancelledBy(QOrderDeliveryGroup g, OrderCancelType type) {
        QOrderProduct p = new QOrderProduct("cancelledItem");
        return g.cancelType.eq(type).or(JPAExpressions.selectOne().from(p)
                .where(p.deliveryGroup.eq(g), p.cancelType.eq(type)).exists());
    }

    /** 한 칸 검색(AH-21 ①) — 주문번호 · 하위주문번호 · 받는 사람 · 연락처 뒤 4자리 · 송장번호 · PG 거래번호. 한 글자면 0건. */
    private static BooleanExpression oneBox(AdminKeywordQuery query, QOrderDeliveryGroup g, QOrder o) {
        if (query.tooShort()) {
            return Expressions.FALSE.isTrue();
        }
        String text = query.text();
        QPayment p = QPayment.payment;
        BooleanExpression match = o.orderNumber.contains(text)
                .or(g.subOrderNumber.contains(text))
                .or(o.recipientName.contains(text))
                .or(JPAExpressions.selectOne().from(p)
                        .where(p.paymentId.eq(o.paidPaymentId).and(p.pgTxId.eq(text).or(p.paymentId.eq(text)))).exists());
        if (query.phoneTail() != null) {
            match = match.or(o.recipientPhone.endsWith(query.phoneTail()));
        }
        return query.invoiceDigits() == null ? match : match.or(invoiceContains(g, query.invoiceDigits()));
    }

    /** 검색 대상(37 설계서 8절 #1) — 전체는 OR 매치, 송장은 숫자만, PG 거래번호는 정확 일치. */
    private static BooleanExpression adminKeyword(AdminOrderSearchType type, String keyword, QOrderDeliveryGroup g,
                                                  QOrder o) {
        String digits = keyword.replaceAll("[^0-9]", "");
        AdminOrderSearchType resolved = type == null ? AdminOrderSearchType.ALL : type;
        return switch (resolved) {
            case ORDER_NUMBER -> o.orderNumber.contains(keyword);
            case SUB_ORDER_NUMBER -> g.subOrderNumber.contains(keyword);
            case RECIPIENT -> o.recipientName.contains(keyword);
            case BRAND -> g.marketName.contains(keyword);
            case TRACKING_NUMBER -> digits.isEmpty() ? Expressions.FALSE.isTrue() : invoiceContains(g, digits);
            case PG_TX_ID -> {
                QPayment p = QPayment.payment;
                yield JPAExpressions.selectOne().from(p)
                        .where(p.paymentId.eq(o.paidPaymentId).and(p.pgTxId.eq(keyword).or(p.paymentId.eq(keyword))))
                        .exists();
            }
            case ALL -> {
                BooleanExpression match = o.orderNumber.contains(keyword)
                        .or(g.subOrderNumber.contains(keyword))
                        .or(o.recipientName.contains(keyword))
                        .or(g.marketName.contains(keyword));
                yield digits.isEmpty() ? match : match.or(invoiceContains(g, digits));
            }
        };
    }

    /** 어느 송장으로 찾아도 그 주문이 나온다(68 계획 · AH-15 11번) — 하위주문의 칸에는 대표 송장만 있다. */
    private static BooleanExpression invoiceContains(QOrderDeliveryGroup g, String digits) {
        QOrderShipment s = QOrderShipment.orderShipment;
        return g.trackingNumber.contains(digits).or(JPAExpressions.selectOne().from(s)
                .where(s.deliveryGroupId.eq(g.id), s.trackingNumber.contains(digits)).exists());
    }

    /** 배송 이상 배지 — 하위주문의 것이거나, 가고 있는 송장 하나의 것(AH-15 7번). */
    private static BooleanExpression alertIs(QOrderDeliveryGroup g, TrackingAlert alert) {
        return g.trackingAlert.eq(alert).or(liveShipment(g, s -> s.trackingAlert.eq(alert)));
    }

    /** 아직 가고 있는 송장 중에 조건에 맞는 것 — 도착 · 반송 완료 · 상품이 모두 취소된 송장은 뺀다. */
    private static BooleanExpression liveShipment(QOrderDeliveryGroup g,
                                                  java.util.function.Function<QOrderShipment, BooleanExpression> match) {
        QOrderShipment s = QOrderShipment.orderShipment;
        QOrderProduct p = new QOrderProduct("shipmentItem");
        return g.fulfillmentStatus.in(FulfillmentStatus.PREPARING, FulfillmentStatus.SHIPPING)
                .and(JPAExpressions.selectOne().from(s)
                        .where(s.deliveryGroupId.eq(g.id), s.deliveredAt.isNull(), s.returnCompletedAt.isNull(),
                                match.apply(s),
                                JPAExpressions.selectOne().from(p)
                                        .where(p.shipmentId.eq(s.id), p.status.eq(OrderProductStatus.PAID)).exists())
                        .exists());
    }

    private void applyPendingCancelFilter(BooleanBuilder where, SellerOrderSearchCondition condition,
                                          QOrderDeliveryGroup g) {
        QOrderCancelRequest r = QOrderCancelRequest.orderCancelRequest;
        BooleanExpression pendingExists = JPAExpressions.selectOne().from(r)
                .where(r.deliveryGroup.eq(g).and(r.status.eq(CancelRequestStatus.PENDING)))
                .exists();
        switch (condition.tab().getPendingCancelFilter()) {
            case NONE -> where.and(pendingExists.not());
            case EXISTS -> where.and(pendingExists);
            case ANY -> { /* 전체·조회 탭 — 오버레이 무관 */ }
        }
    }

    private void applyDateRange(BooleanBuilder where, SellerOrderSearchCondition condition,
                                QOrderDeliveryGroup g, QOrder o) {
        DateTimePath<LocalDateTime> basis = switch (condition.dateBasis()) {
            case PAID -> o.paidAt;
            case PREPARE_STARTED -> g.prepareStartedAt;
            case SHIPPED -> g.shippedAt;
            case DELIVERED -> g.deliveredAt;
            case CONFIRMED -> g.confirmedAt;
        };
        if (condition.from() != null) {
            where.and(basis.goe(condition.from()));
        }
        if (condition.to() != null) {
            where.and(basis.loe(condition.to()));
        }
    }

    private void applySearch(BooleanBuilder where, SellerOrderSearchCondition condition,
                             QOrderDeliveryGroup g, QOrder o) {
        String keyword = condition.keyword() == null ? null : condition.keyword().trim();
        if (condition.searchType() == null || keyword == null || keyword.isEmpty()) {
            return;
        }
        switch (condition.searchType()) {
            case ORDER_NUMBER -> where.and(o.orderNumber.contains(keyword).or(g.subOrderNumber.contains(keyword)));
            case RECIPIENT_NAME -> where.and(o.recipientName.contains(keyword));
            case TRACKING_NUMBER -> where.and(invoiceContains(g, keyword.replaceAll("[^0-9]", "")));
            case PRODUCT_NAME -> {
                QOrderProduct op = QOrderProduct.orderProduct;
                where.and(JPAExpressions.selectOne().from(op)
                        .where(op.deliveryGroup.eq(g).and(op.productName.contains(keyword)))
                        .exists());
            }
        }
    }

    private OrderSpecifier<?>[] orderSpecifiers(SellerOrderSearchCondition condition,
                                                QOrderDeliveryGroup g, QOrder o) {
        return switch (condition.sort()) {
            case OLDEST_FIRST -> new OrderSpecifier<?>[]{o.paidAt.asc(), g.id.asc()};
            case LATEST_FIRST -> new OrderSpecifier<?>[]{o.paidAt.desc(), g.id.desc()};
            case SHIP_DUE_ASC -> new OrderSpecifier<?>[]{g.shipDueAt.asc().nullsLast(), g.id.asc()};
        };
    }
}
