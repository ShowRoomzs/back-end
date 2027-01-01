package showroomz.domain.order.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.DateTimeExpression;
import com.querydsl.core.types.dsl.DateTimePath;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.entity.QOrder;
import showroomz.domain.order.entity.QOrderClaim;
import showroomz.domain.order.entity.QOrderDeliveryGroup;
import showroomz.domain.order.entity.QOrderRefundTask;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.payment.entity.QPayment;
import showroomz.domain.payment.entity.QPaymentCancel;

import java.time.LocalDateTime;
import java.util.List;

@RequiredArgsConstructor
public class OrderRefundTaskRepositoryImpl implements OrderRefundTaskRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<OrderRefundTask> searchForAdmin(AdminRefundSearchCondition condition, Pageable pageable) {
        if (condition.noMatch() || (condition.sources() != null && condition.sources().isEmpty())) {
            return new PageImpl<>(List.of(), pageable, 0);
        }
        QOrderRefundTask t = QOrderRefundTask.orderRefundTask;
        QOrder o = QOrder.order;
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        BooleanBuilder where = where(condition, t, o);

        List<OrderRefundTask> content = queryFactory.selectFrom(t)
                .join(t.order, o).fetchJoin()
                .join(t.deliveryGroup, g).fetchJoin()
                .where(where)
                .orderBy(order(condition, t))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        Long total = queryFactory.select(t.count()).from(t).join(t.order, o).where(where).fetchOne();
        return new PageImpl<>(content, pageable, total == null ? 0 : total);
    }

    @Override
    public Page<OrderRefundTask> searchByView(AdminRefundViewCondition condition, Pageable pageable) {
        QOrderRefundTask t = QOrderRefundTask.orderRefundTask;
        QOrder o = QOrder.order;
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        List<OrderRefundTask> content = queryFactory.selectFrom(t)
                .join(t.order, o).fetchJoin()
                .join(t.deliveryGroup, g).fetchJoin()
                .where(viewWhere(condition, t, o, g))
                .orderBy(viewOrder(condition, t))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();
        return new PageImpl<>(content, pageable, countByView(condition));
    }

    @Override
    public long countByView(AdminRefundViewCondition condition) {
        QOrderRefundTask t = QOrderRefundTask.orderRefundTask;
        QOrder o = QOrder.order;
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        Long total = queryFactory.select(t.count()).from(t).join(t.order, o).join(t.deliveryGroup, g)
                .where(viewWhere(condition, t, o, g)).fetchOne();
        return total == null ? 0 : total;
    }

    /** 처리한 시각 — 완료는 환불한 시각, 거절은 거절한 시각(그 뒤로 바뀌지 않는다). */
    private static DateTimeExpression<LocalDateTime> processedAt(QOrderRefundTask t) {
        return new CaseBuilder().when(t.executedAt.isNotNull()).then(t.executedAt).otherwise(t.modifiedAt);
    }

    private static BooleanBuilder viewWhere(AdminRefundViewCondition condition, QOrderRefundTask t, QOrder o,
                                            QOrderDeliveryGroup g) {
        BooleanBuilder where = new BooleanBuilder().and(t.status.in(condition.statuses()));
        if (condition.oneBox() != null) {
            return where.and(oneBox(condition.oneBox(), t, o));
        }
        BooleanExpression unfinished = t.status.notIn(RefundTaskStatus.DONE, RefundTaskStatus.VOID);
        if (condition.processedFrom() != null) {
            where.and(unfinished.or(processedAt(t).goe(condition.processedFrom())));
        }
        if (condition.processedTo() != null) {
            where.and(unfinished.or(processedAt(t).loe(condition.processedTo())));
        }
        if (condition.sources() != null) {
            where.and(t.source.in(condition.sources()));
        }
        if (condition.marketId() != null) {
            where.and(g.market.id.eq(condition.marketId()));
        }
        if (condition.userId() != null) {
            where.and(o.user.id.eq(condition.userId()));
        }
        return where;
    }

    /**
     * 한 칸 검색(AH-30 ③) — 환불번호 · 주문번호 · 접수번호 · 소비자 이름 · 연락처 뒤 4자리 · PG 거래번호와 취소 번호. 한 글자면 0건.
     */
    private static BooleanExpression oneBox(AdminKeywordQuery query, QOrderRefundTask t, QOrder o) {
        if (query.tooShort()) {
            return Expressions.FALSE.isTrue();
        }
        String text = query.text();
        QPayment p = QPayment.payment;
        QPaymentCancel pc = QPaymentCancel.paymentCancel;
        BooleanExpression match = o.orderNumber.contains(text)
                .or(o.recipientName.contains(text))
                .or(t.paymentId.eq(text))
                .or(t.paymentId.in(JPAExpressions.select(p.paymentId).from(p).where(p.pgTxId.eq(text))))
                .or(t.paymentCancelId.in(JPAExpressions.select(pc.id).from(pc).where(pc.pgCancellationId.eq(text))));
        Long refundTaskId = query.idOf("RFD");
        if (refundTaskId != null) {
            match = match.or(t.id.eq(refundTaskId));
        }
        Long claimId = query.idOf("CLM");
        if (claimId != null) {
            QOrderClaim c = QOrderClaim.orderClaim;
            // 근거가 접수 건인 환불(운영자)과 회수 박스인 환불(검수 통과 · 배송비 · 재발송비 취소) 모두 그 접수번호로 찾는다.
            match = match.or(t.source.eq(RefundTaskSource.OPERATOR_REASON).and(t.sourceId.eq(claimId)))
                    .or(t.source.in(RefundTaskSource.CLAIM_RETURN_PASSED, RefundTaskSource.CLAIM_PAYMENT_CANCELLED,
                                    RefundTaskSource.FREIGHT_REFUND)
                            .and(t.sourceId.in(JPAExpressions.select(c.collection.id).from(c).where(c.id.eq(claimId)))));
        }
        return query.phoneTail() == null ? match : match.or(o.recipientPhone.endsWith(query.phoneTail()));
    }

    /** 할 일이 먼저, 그다음 최근 처리한 순. 금액 많은 순이면 금액만 본다. */
    private static OrderSpecifier<?>[] viewOrder(AdminRefundViewCondition condition, QOrderRefundTask t) {
        if (condition.amountDesc()) {
            return new OrderSpecifier<?>[]{t.refundAmount.desc(), t.id.desc()};
        }
        BooleanExpression finished = t.status.in(RefundTaskStatus.DONE, RefundTaskStatus.VOID);
        return new OrderSpecifier<?>[]{new CaseBuilder().when(finished).then(1).otherwise(0).asc(),
                processedAt(t).desc(), t.id.desc()};
    }

    @Override
    public List<Stat> summarizeForAdmin(LocalDateTime doneFrom) {
        QOrderRefundTask t = QOrderRefundTask.orderRefundTask;
        List<Tuple> rows = queryFactory.select(t.status, t.origin, t.count(), t.refundAmount.sum())
                .from(t)
                .where(t.status.ne(RefundTaskStatus.DONE).or(t.executedAt.goe(doneFrom)))
                .groupBy(t.status, t.origin)
                .fetch();
        // SUM(int) 의 실행 타입은 구현마다 다르다(Long · Integer) — Number 로 받는다.
        return rows.stream().map(row -> new Stat(row.get(t.status), row.get(t.origin),
                number(row.get(2, Number.class)), number(row.get(3, Number.class)))).toList();
    }

    @Override
    public LocalDateTime oldestFailedCreatedAt() {
        QOrderRefundTask t = QOrderRefundTask.orderRefundTask;
        return queryFactory.select(t.createdAt.min()).from(t).where(t.status.eq(RefundTaskStatus.FAILED)).fetchOne();
    }

    private static BooleanBuilder where(AdminRefundSearchCondition condition, QOrderRefundTask t, QOrder o) {
        BooleanBuilder where = new BooleanBuilder().and(t.status.in(condition.statuses()));
        if (condition.origin() != null) {
            where.and(t.origin.eq(condition.origin()));
        }
        if (condition.executedFrom() != null) {
            where.and(t.executedAt.goe(condition.executedFrom()));
        }
        if (condition.sources() != null) {
            where.and(t.source.in(condition.sources()));
        }
        if (condition.userId() != null) {
            where.and(o.user.id.eq(condition.userId()));
        }
        BooleanBuilder keyword = new BooleanBuilder();
        if (condition.refundTaskId() != null) {
            keyword.or(t.id.eq(condition.refundTaskId()));
        }
        String text = condition.keyword();
        if (text != null) {
            QPayment p = QPayment.payment;
            keyword.or(o.orderNumber.eq(text))
                    .or(t.paymentId.eq(text))
                    .or(t.paymentId.in(JPAExpressions.select(p.paymentId).from(p).where(p.pgTxId.eq(text))));
        }
        if (keyword.hasValue()) {
            where.and(keyword);
        }
        return where;
    }

    private static OrderSpecifier<?>[] order(AdminRefundSearchCondition condition, QOrderRefundTask t) {
        if (condition.amountDesc()) {
            return new OrderSpecifier<?>[]{t.refundAmount.desc(), t.id.desc()};
        }
        DateTimePath<LocalDateTime> column = switch (condition.dateColumn()) {
            case CREATED -> t.createdAt;
            case MODIFIED -> t.modifiedAt;
            case EXECUTED -> t.executedAt;
        };
        return new OrderSpecifier<?>[]{column.desc().nullsLast(), t.id.desc()};
    }

    private static long number(Number value) {
        return value == null ? 0 : value.longValue();
    }
}
