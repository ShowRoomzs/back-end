package showroomz.api.admin.productinquiry.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import showroomz.api.admin.productinquiry.type.AdminProductInquiryStatusFilter;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.entity.QProductInquiry;
import showroomz.domain.inquiry.type.InquiryExposureStatus;
import showroomz.domain.inquiry.service.ProductInquiryDuePolicy;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.inquiry.type.ProductInquiryType;
import showroomz.domain.product.entity.QProduct;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 어드민 상품 문의 모니터링 목록 조회 (§18-2). */
@Repository
@RequiredArgsConstructor
public class AdminProductInquiryQueryRepository {

    private final JPAQueryFactory queryFactory;
    private final ProductInquiryDuePolicy duePolicy;

    private static final QProductInquiry inquiry = QProductInquiry.productInquiry;
    private static final QProduct product = QProduct.product;

    /**
     * @param userId   작성한 소비자 — 소비자 상세 · 진행 중 칩 「열린 문의」 진입(56 C1). null 이면 전체
     * @param marketId 상품의 브랜드 — 브랜드 상세에서 들어온 진입(58 계획 5-31). null 이면 전체
     */
    public Page<ProductInquiry> search(AdminProductInquiryStatusFilter statusFilter, ProductInquiryType type,
                                       String keyword, Long userId, Long marketId, Pageable pageable) {
        BooleanBuilder where = createWhere(statusFilter, type, keyword, userId, marketId);

        List<ProductInquiry> content = queryFactory
                .selectFrom(inquiry)
                .join(inquiry.product, product).fetchJoin()
                .join(product.market).fetchJoin()
                .where(where)
                .orderBy(order())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        Long total = queryFactory
                .select(inquiry.count())
                .from(inquiry)
                .join(inquiry.product, product)
                .where(where)
                .fetchOne();

        return new PageImpl<>(content, pageable, total != null ? total : 0L);
    }

    /** 상세의 ‹ 이전 · 다음 › — 현재 탭·필터의 목록 순서를 따른다 (§18-3) */
    public List<Long> findOrderedIds(AdminProductInquiryStatusFilter statusFilter, ProductInquiryType type,
                                     String keyword, Long userId, Long marketId) {
        return queryFactory
                .select(inquiry.id)
                .from(inquiry)
                .join(inquiry.product, product)
                .where(createWhere(statusFilter, type, keyword, userId, marketId))
                .orderBy(order())
                .fetch();
    }

    /** 처리할 삭제 요청이 맨 위(요청이 오래된 순 = 기한이 빠른 순), 그다음 등록일 최신순(68 계획 · AJ-32 ①). */
    private static OrderSpecifier<?>[] order() {
        BooleanExpression pending = inquiry.exposureStatus.eq(InquiryExposureStatus.DELETE_REQUESTED);
        return new OrderSpecifier<?>[]{
                Expressions.numberTemplate(Integer.class, "CASE WHEN {0} THEN 0 ELSE 1 END", pending).asc(),
                Expressions.dateTimeTemplate(LocalDateTime.class, "CASE WHEN {0} THEN {1} END", pending, inquiry.deleteRequestedAt).asc(),
                inquiry.createdAt.desc(), inquiry.id.desc()};
    }

    private long count(AdminProductInquiryStatusFilter filter, ProductInquiryType type, String keyword, Long userId, Long marketId) {
        Long count = queryFactory.select(inquiry.count()).from(inquiry).join(inquiry.product, product)
                .where(createWhere(filter, type, keyword, userId, marketId)).fetchOne();
        return count == null ? 0 : count;
    }

    /** 탭 건수 — 유형·검색어 · 소비자는 그대로 반영하고 상태 조건만 제외한다 */
    public Map<AdminProductInquiryStatusFilter, Long> countByStatus(ProductInquiryType type, String keyword,
                                                                    Long userId, Long marketId) {
        List<Tuple> rows = queryFactory
                .select(inquiry.status, inquiry.exposureStatus, inquiry.count())
                .from(inquiry)
                .join(inquiry.product, product)
                .where(createWhere(AdminProductInquiryStatusFilter.ALL, type, keyword, userId, marketId))
                .groupBy(inquiry.status, inquiry.exposureStatus)
                .fetch();

        Map<AdminProductInquiryStatusFilter, Long> counts = new EnumMap<>(AdminProductInquiryStatusFilter.class);
        for (AdminProductInquiryStatusFilter tab : AdminProductInquiryStatusFilter.values()) {
            counts.put(tab, 0L);
        }

        for (Tuple row : rows) {
            InquiryStatus status = row.get(inquiry.status);
            InquiryExposureStatus exposureStatus = row.get(inquiry.exposureStatus);
            long count = row.get(inquiry.count()) != null ? row.get(inquiry.count()) : 0L;

            counts.merge(AdminProductInquiryStatusFilter.ALL, count, Long::sum);
            AdminProductInquiryStatusFilter tab = resolveTab(status, exposureStatus);
            if (tab != null) {
                counts.merge(tab, count, Long::sum);
            }
        }
        // 다른 탭과 겹치는 두 묶음은 따로 센다.
        for (AdminProductInquiryStatusFilter filter : List.of(AdminProductInquiryStatusFilter.ANSWER_OVERDUE,
                AdminProductInquiryStatusFilter.DELETE_REQUEST_ALL)) {
            counts.put(filter, count(filter, type, keyword, userId, marketId));
        }
        return counts;
    }

    /** 운영자가 봐야 할 유일한 수치 — 필터와 무관한 전체 삭제 요청 건수 (§18-2 · 18-7 GNB 배지) */
    public long countAllDeleteRequested() {
        Long count = queryFactory
                .select(inquiry.count())
                .from(inquiry)
                .where(inquiry.exposureStatus.eq(InquiryExposureStatus.DELETE_REQUESTED))
                .fetchOne();
        return count != null ? count : 0L;
    }

    private BooleanBuilder createWhere(AdminProductInquiryStatusFilter statusFilter, ProductInquiryType type,
                                       String keyword, Long userId, Long marketId) {
        BooleanBuilder where = new BooleanBuilder();

        if (userId != null) {
            where.and(inquiry.user.id.eq(userId));
        }
        if (marketId != null) {
            where.and(product.market.id.eq(marketId));
        }
        if (statusFilter != null) {
            if (statusFilter.getStatus() != null) {
                where.and(inquiry.status.eq(statusFilter.getStatus()));
            }
            if (statusFilter.getExposureStatus() != null) {
                where.and(inquiry.exposureStatus.eq(statusFilter.getExposureStatus()));
            }
            if (statusFilter == AdminProductInquiryStatusFilter.DELETE_REQUEST_ALL) {
                where.and(inquiry.deleteRequestedAt.isNotNull());
            }
            if (statusFilter == AdminProductInquiryStatusFilter.ANSWER_OVERDUE) {
                LocalDateTime before = duePolicy.overdueBasisBefore(LocalDateTime.now());
                where.and(before == null ? Expressions.FALSE.isTrue() : inquiry.createdAt.lt(before)
                        .and(inquiry.deleteReviewedAt.isNull().or(inquiry.deleteReviewedAt.lt(before))));
            }
        }
        if (type != null) {
            where.and(inquiry.type.eq(type));
        }
        if (keyword != null && !keyword.isBlank()) {
            String trimmed = keyword.trim();
            where.and(inquiry.content.containsIgnoreCase(trimmed)
                    .or(product.name.containsIgnoreCase(trimmed))
                    .or(product.market.marketName.containsIgnoreCase(trimmed))
                    .or(inquiry.user.name.containsIgnoreCase(trimmed)));
        }
        return where;
    }

    private AdminProductInquiryStatusFilter resolveTab(InquiryStatus status, InquiryExposureStatus exposureStatus) {
        if (exposureStatus == InquiryExposureStatus.DELETE_REQUESTED) {
            return AdminProductInquiryStatusFilter.DELETE_REQUESTED;
        }
        if (exposureStatus == InquiryExposureStatus.DELETED) {
            return AdminProductInquiryStatusFilter.DELETED;
        }
        return status == InquiryStatus.ANSWERED
                ? AdminProductInquiryStatusFilter.ANSWERED
                : AdminProductInquiryStatusFilter.WAITING;
    }
}
