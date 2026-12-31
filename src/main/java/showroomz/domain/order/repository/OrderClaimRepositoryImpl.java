package showroomz.domain.order.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.QOrder;
import showroomz.domain.order.entity.QOrderClaim;
import showroomz.domain.order.entity.QOrderClaimCollection;
import showroomz.domain.order.entity.QOrderDeliveryGroup;
import showroomz.domain.order.entity.QOrderProduct;
import showroomz.domain.order.type.ClaimStatus;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 파트너센터 반품·교환 목록(35 설계서 4-1). 탭 · 유형 · 사유 · 기간 · 키워드가 동적이라 QueryDSL 로 간다.
 *
 * <p>행은 클레임이고 묶음(박스)은 FE 가 그린다 — 같은 묶음이 인접하도록 정렬의 2차 키가 요청 id, 3차 키가 클레임 id 다.
 */
@RequiredArgsConstructor
public class OrderClaimRepositoryImpl implements OrderClaimRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<OrderClaim> searchForSeller(SellerClaimSearchCondition condition, Pageable pageable) {
        QOrderClaim c = QOrderClaim.orderClaim;
        QOrderClaimCollection k = QOrderClaimCollection.orderClaimCollection;
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        QOrderProduct p = QOrderProduct.orderProduct;
        BooleanBuilder where = where(condition, c, k, g, o);

        List<OrderClaim> content = queryFactory.selectFrom(c)
                .join(c.collection, k).fetchJoin()
                .join(c.deliveryGroup, g).fetchJoin()
                .join(g.order, o).fetchJoin()
                .join(c.orderProduct, p).fetchJoin()
                .where(where)
                .orderBy(orderSpecifiers(condition, c, k))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = queryFactory.select(c.count()).from(c)
                .join(c.collection, k).join(c.deliveryGroup, g).join(g.order, o)
                .where(where).fetchOne();
        return new PageImpl<>(content, pageable, total == null ? 0L : total);
    }

    @Override
    public Map<ClaimStatus, Long> countByStatus(SellerClaimSearchCondition condition) {
        QOrderClaim c = QOrderClaim.orderClaim;
        QOrderClaimCollection k = QOrderClaimCollection.orderClaimCollection;
        QOrderDeliveryGroup g = QOrderDeliveryGroup.orderDeliveryGroup;
        QOrder o = QOrder.order;
        Map<ClaimStatus, Long> counts = new EnumMap<>(ClaimStatus.class);
        queryFactory.select(c.status, c.count()).from(c)
                .join(c.collection, k).join(c.deliveryGroup, g).join(g.order, o)
                .where(where(condition, c, k, g, o)).groupBy(c.status).fetch()
                .forEach(row -> counts.put(row.get(c.status), row.get(c.count())));
        return counts;
    }

    private static BooleanBuilder where(SellerClaimSearchCondition condition, QOrderClaim c, QOrderClaimCollection k,
                                        QOrderDeliveryGroup g, QOrder o) {
        if (condition.oneBox() != null) {
            return new BooleanBuilder().and(c.status.ne(ClaimStatus.PAYMENT_PENDING)).and(oneBox(condition.oneBox(), c, k, o));
        }
        // marketId 가 null 이면 어드민 거래 관리(06b) — 전 브랜드 조회다.
        BooleanBuilder where = new BooleanBuilder()
                .and(condition.marketId() == null ? null : c.marketId.eq(condition.marketId()))
                .and(c.status.in(condition.tab().getStatuses()))
                .and(condition.from() == null ? null : c.requestedAt.goe(condition.from()))
                .and(condition.to() == null ? null : c.requestedAt.loe(condition.to()));
        if (condition.userId() != null) {
            where.and(o.user.id.eq(condition.userId()));
        }
        if (condition.openOnly()) {
            where.and(c.status.ne(ClaimStatus.COMPLETED));
        }
        if (condition.types() != null && !condition.types().isEmpty()) {
            where.and(c.type.in(condition.types()));
        }
        if (condition.reason() != null) {
            where.and(c.reasonCode.eq(condition.reason()));
        }
        if (condition.claimId() != null) {
            where.and(c.id.eq(condition.claimId()));
        }
        if (condition.orderNumber() != null) {
            where.and(o.orderNumber.eq(condition.orderNumber()));
        }
        if (condition.marketName() != null && !condition.marketName().isBlank()) {
            where.and(g.marketName.contains(condition.marketName().trim()));
        }
        if (condition.consumerName() != null && !condition.consumerName().isBlank()) {
            where.and(o.recipientName.contains(condition.consumerName().trim()));
        }
        return where;
    }

    /** 한 칸 검색(AH-28 ⑤) — 접수번호 · 주문번호 · 소비자 이름 · 연락처 뒤 4자리 · 회수와 재발송 송장번호. 한 글자면 0건. */
    private static BooleanExpression oneBox(AdminKeywordQuery query, QOrderClaim c, QOrderClaimCollection k, QOrder o) {
        if (query.tooShort()) {
            return Expressions.FALSE.isTrue();
        }
        BooleanExpression match = o.orderNumber.contains(query.text()).or(o.recipientName.contains(query.text()));
        Long claimId = query.idOf("CLM");
        if (claimId != null) {
            match = match.or(c.id.eq(claimId));
        }
        if (query.phoneTail() != null) {
            match = match.or(o.recipientPhone.endsWith(query.phoneTail()));
        }
        if (query.invoiceDigits() != null) {
            match = match.or(k.trackingNumber.contains(query.invoiceDigits()))
                    .or(c.reshipTrackingNumber.contains(query.invoiceDigits()));
        }
        return match;
    }

    /** 검수 지연 상단 고정(선택) → 정렬 셀렉트 또는 탭 기본 정렬 → 같은 묶음 인접(요청 id · 클레임 id). */
    private OrderSpecifier<?>[] orderSpecifiers(SellerClaimSearchCondition condition, QOrderClaim c,
                                                QOrderClaimCollection k) {
        List<OrderSpecifier<?>> specifiers = new ArrayList<>();
        if (condition.overdueFirst()) {
            specifiers.add(new CaseBuilder()
                    .when(c.status.eq(ClaimStatus.RECEIVED).and(c.inspectDueAt.lt(condition.now()))).then(0)
                    .otherwise(1).asc());
        }
        if (condition.sort() == null) {
            specifiers.add(primaryOrder(condition, c, k));
        } else {
            switch (condition.sort()) {
                case REQUESTED_DESC -> specifiers.add(c.requestedAt.desc());
                case REQUESTED_ASC -> specifiers.add(c.requestedAt.asc());
                case ELAPSED_ASC -> specifiers.add(c.stageEnteredAt.asc());
                case DUE_ASC -> specifiers.addAll(dueOrder(condition, c, k));
            }
        }
        specifiers.add(k.id.asc());
        specifiers.add(c.id.asc());
        return specifiers.toArray(new OrderSpecifier<?>[0]);
    }

    /**
     * 단계의 기한 순(AH-28 ②) — 재발송 기한은 단계 진입 + N영업일이라 진입 순과 같다. 이의로 보낼 수 없거나 기한이 멈춘 건은 맨 아래.
     * 반려 보류의 기한은 고지 횟수에 따라 갈려(결제 기한 · 보관 기한) 서비스가 다시 줄 세운다.
     */
    private List<OrderSpecifier<?>> dueOrder(SellerClaimSearchCondition condition, QOrderClaim c, QOrderClaimCollection k) {
        return switch (condition.tab()) {
            case COLLECT_WAIT -> List.of(k.invoiceDueAt.asc());
            case INSPECTION -> List.of(c.inspectDueAt.asc().nullsLast());
            case RESHIP -> List.of(new CaseBuilder().when(c.rejectedAt.isNotNull().and(c.disputeInquiryId.isNotNull())
                    .and(c.disputeDecidedAt.isNull())).then(1).otherwise(0).asc(), c.stageEnteredAt.asc());
            case REJECT_HOLD -> List.of(new CaseBuilder().when(k.disputePausedAt.isNotNull()).then(1).otherwise(0).asc(),
                    c.rejectedAt.coalesce(c.stageEnteredAt).asc());
            case COLLECTING -> List.of(c.stageEnteredAt.asc());
            case ALL, DONE -> List.of(c.requestedAt.desc());
        };
    }

    /** 탭의 기본 정렬 — 작업 탭은 오래된 것부터, 조회 탭은 최신부터. */
    private OrderSpecifier<?> primaryOrder(SellerClaimSearchCondition condition, QOrderClaim c,
                                           QOrderClaimCollection k) {
        return switch (condition.tab()) {
            case ALL -> c.requestedAt.desc();
            case COLLECT_WAIT -> c.requestedAt.asc();
            case COLLECTING, RESHIP -> c.stageEnteredAt.asc();
            // 도착 순 — 입고 확인을 눌러도 순서가 뒤로 밀리지 않는다. 추적이 꺼진 기간에는 도착 시각이 없어 입고 확인 시각.
            case INSPECTION -> k.arrivedAt.coalesce(c.receivedAt, c.stageEnteredAt).asc();
            // 교환 사유 번복 보류는 반려 시각이 없다 — 보류에 들어온 시각(번복 시각)으로 같이 줄 세운다(58 계획 5-6)
            case REJECT_HOLD -> c.rejectedAt.coalesce(c.stageEnteredAt).asc();
            case DONE -> c.completedAt.coalesce(c.stageEnteredAt).desc();
        };
    }
}
