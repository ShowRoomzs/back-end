package showroomz.domain.settlement.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.Expression;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.core.types.dsl.NumberPath;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;
import showroomz.domain.settlement.adjustment.entity.QSettlementAdjustment;
import showroomz.domain.settlement.entity.QSettlementPayout;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementAdminSort;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.domain.settlement.type.TaxDocumentType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;

import static showroomz.domain.contract.entity.QContract.contract;
import static showroomz.domain.groupbuy.entity.QGroupBuy.groupBuy;
import static showroomz.domain.market.entity.QMarket.market;
import static showroomz.domain.member.creator.entity.QCreator.creator;
import static showroomz.domain.settlement.entity.QSettlement.settlement;
import static showroomz.domain.settlement.entity.QSettlementClawback.settlementClawback;
import static showroomz.domain.settlement.entity.QSettlementItem.settlementItem;
import static showroomz.domain.settlement.entity.QSettlementPayout.settlementPayout;
import static showroomz.domain.settlement.entity.QSettlementTaxDocument.settlementTaxDocument;

@Repository
@RequiredArgsConstructor
public class SettlementRepositoryImpl implements SettlementRepositoryCustom {

    private static final String SETTLEMENT_NUMBER_PREFIX = "STL-";

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<Settlement> searchForMarket(Long marketId, Collection<SettlementStatus> statuses, String keyword,
                                            SettlementPartySort sort, Pageable pageable) {
        BooleanBuilder where = new BooleanBuilder(settlement.market.id.eq(marketId))
                .and(partyStatusIn(statuses, SettlementPayee.BRAND));
        String pattern = pattern(keyword);
        if (pattern != null) {
            where.and(contract.title.like(pattern).or(creator.showroomName.like(pattern)));
        }
        return page(where, order(sort, settlement.brandPayoutAmount), pageable);
    }

    @Override
    public Page<Settlement> searchForCreator(Long creatorId, Collection<SettlementStatus> statuses, String keyword,
                                             SettlementPartySort sort, Pageable pageable) {
        BooleanBuilder where = new BooleanBuilder(settlement.creator.id.eq(creatorId))
                .and(partyStatusIn(statuses, SettlementPayee.CREATOR));
        String pattern = pattern(keyword);
        if (pattern != null) {
            where.and(contract.title.like(pattern).or(market.marketName.like(pattern)));
        }
        return page(where, order(sort, settlement.creatorPayoutAmount), pageable);
    }

    /**
     * 수취자 화면 상태 필터 — 확정 뒤에는 <b>내 몫 지급 행</b>으로 고른다({@code SettlementPartyViews#viewerStatus}와 같은 규칙 ·
     * 수정요청 Y-14 · Z-8 ③). 인플루언서 몫만 실패한 정산은 브랜드의 「지급 완료」에 들어가고 「지급 실패」에는 없다.
     */
    private static BooleanExpression partyStatusIn(Collection<SettlementStatus> statuses, SettlementPayee payee) {
        if (statuses.containsAll(EnumSet.allOf(SettlementStatus.class))) {
            return null;
        }
        BooleanExpression payoutStage = settlement.status.in(SettlementStatus.PAYOUT_SCHEDULED, SettlementStatus.PAID,
                SettlementStatus.PAYOUT_FAILED);
        BooleanExpression any = null;
        int alias = 0;
        for (SettlementStatus status : statuses) {
            String a = "partyPayout" + alias++;
            String b = "partyPayout" + alias++;
            BooleanExpression one = switch (status) {
                case REVIEWING, ADJUSTING -> settlement.status.eq(status);
                case PAYOUT_FAILED -> payoutStage.and(myPayout(a, payee, p -> p.status.eq(PayoutStatus.FAILED)))
                        .or(settlement.status.eq(SettlementStatus.PAYOUT_FAILED).and(myPayout(b, payee, null).not()));
                case PAID -> settlement.status.eq(SettlementStatus.PAID)
                        .or(payoutStage.and(myPayout(a, payee, p -> p.status.in(PayoutStatus.SETTLED))));
                case PAYOUT_SCHEDULED -> settlement.status.in(SettlementStatus.PAYOUT_SCHEDULED, SettlementStatus.PAYOUT_FAILED)
                        .and(myPayout(a, payee, p -> p.status.notIn(PayoutStatus.PAID, PayoutStatus.NOT_APPLICABLE, PayoutStatus.FAILED)))
                        .or(settlement.status.eq(SettlementStatus.PAYOUT_SCHEDULED).and(myPayout(b, payee, null).not()));
            };
            any = any == null ? one : any.or(one);
        }
        return any == null ? settlement.id.isNull() : any;
    }

    /** 내 몫 지급 행이 있는가(조건이 있으면 그 조건까지). 서브쿼리마다 별칭을 따로 둔다. */
    private static BooleanExpression myPayout(String alias, SettlementPayee payee,
                                              java.util.function.Function<QSettlementPayout, BooleanExpression> condition) {
        QSettlementPayout mine = new QSettlementPayout(alias);
        BooleanExpression where = mine.settlementId.eq(settlement.id).and(mine.payee.eq(payee));
        return JPAExpressions.selectOne().from(mine).where(condition == null ? where : where.and(condition.apply(mine))).exists();
    }

    @Override
    public Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword,
                                           SettlementAdminSort sort, Pageable pageable) {
        return searchForAdmin(statuses, keyword, null, sort, pageable);
    }

    @Override
    public Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId,
                                           SettlementAdminSort sort, Pageable pageable) {
        return searchForAdmin(statuses, keyword, marketId, null, sort, pageable);
    }

    @Override
    public Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId,
                                           Long creatorId, SettlementAdminSort sort, Pageable pageable) {
        return page(adminWhere(statuses, keyword, marketId, creatorId), adminOrder(sort), pageable);
    }

    @Override
    public SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword) {
        return totalsForAdmin(statuses, keyword, null);
    }

    @Override
    public SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId) {
        return totalsForAdmin(statuses, keyword, marketId, null);
    }

    @Override
    public SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId,
                                           Long creatorId) {
        return totals(adminWhere(statuses, keyword, marketId, creatorId));
    }

    @Override
    public List<Settlement> findUnpaidForAdmin(Long marketId) {
        return findUnpaidOf(marketId, null);
    }

    @Override
    public List<Settlement> findUnpaidOf(Long marketId, Long creatorId) {
        return page(adminWhere(EnumSet.complementOf(EnumSet.of(SettlementStatus.PAID)), null, marketId, creatorId),
                new OrderSpecifier<?>[]{settlement.id.asc()}, Pageable.unpaged()).getContent();
    }

    @Override
    public Page<Settlement> searchPaid(LocalDateTime from, LocalDateTime to, Long marketId, Long creatorId, Pageable pageable) {
        return page(paidWhere(from, to, marketId, creatorId),
                new OrderSpecifier<?>[]{settlement.paidAt.desc(), settlement.id.desc()}, pageable);
    }

    @Override
    public SettlementTotals totalsOfPaid(LocalDateTime from, LocalDateTime to, Long marketId, Long creatorId) {
        return totals(paidWhere(from, to, marketId, creatorId));
    }

    private static BooleanBuilder paidWhere(LocalDateTime from, LocalDateTime to, Long marketId, Long creatorId) {
        BooleanBuilder where = adminWhere(EnumSet.of(SettlementStatus.PAID), null, marketId, creatorId);
        if (from != null) {
            where.and(settlement.paidAt.goe(from));
        }
        if (to != null) {
            where.and(settlement.paidAt.lt(to));
        }
        return where;
    }

    @Override
    public Page<Settlement> searchByKeyword(AdminKeywordQuery query, Pageable pageable) {
        if (query.tooShort()) {
            return Page.empty(pageable);
        }
        String text = query.text();
        BooleanExpression any = settlement.settlementNumber.containsIgnoreCase(text)
                .or(contract.title.containsIgnoreCase(text))
                .or(market.marketName.containsIgnoreCase(text))
                .or(creator.showroomName.containsIgnoreCase(text))
                .or(JPAExpressions.selectOne().from(settlementItem)
                        .where(settlementItem.settlementId.eq(settlement.id), settlementItem.orderNumber.containsIgnoreCase(text))
                        .exists())
                .or(JPAExpressions.selectOne().from(settlementClawback)
                        .where(settlementClawback.originSettlementId.eq(settlement.id),
                                settlementClawback.clawbackNumber.containsIgnoreCase(text)).exists());
        return page(new BooleanBuilder(any), new OrderSpecifier<?>[]{settlement.id.desc()}, pageable);
    }

    private SettlementTotals totals(BooleanBuilder where) {
        Tuple row = queryFactory.select(settlement.count(),
                        settlement.confirmedSalesAmount.sum().coalesce(0L),
                        // 어드민 브랜드 금액 = 브랜드 몫 + 원천징수액(AI-33)
                        settlement.brandPayoutAmount.add(settlement.withholdingAmount).sum().coalesce(0L),
                        settlement.pgFeeAmount.sum().coalesce(0L),
                        settlement.creatorPayoutAmount.sum().coalesce(0L),
                        settlement.withholdingAmount.sum().coalesce(0L),
                        settlement.creatorVatAmount.sum().coalesce(0L),
                        settlement.rewardVatAmount.sum().coalesce(0L),
                        settlement.platformFeeAmount.sum().coalesce(0L))
                .from(settlement)
                .join(settlement.contract, contract)
                .join(settlement.market, market)
                .join(settlement.creator, creator)
                .where(where)
                .fetchOne();
        if (row == null) {
            return SettlementTotals.EMPTY;
        }
        return new SettlementTotals(longOf(row.get(0, Long.class)), longOf(row.get(1, Long.class)),
                longOf(row.get(2, Long.class)), longOf(row.get(3, Long.class)), longOf(row.get(4, Long.class)),
                longOf(row.get(5, Long.class)), longOf(row.get(6, Long.class)), longOf(row.get(7, Long.class)),
                longOf(row.get(8, Long.class)));
    }

    @Override
    public Page<OverdueCashReceipt> searchOverdueCashReceipts(LocalDate today, String keyword, Long marketId,
                                                              Long creatorId, Pageable pageable) {
        // 다른 몫의 지급이 남아 있을 수 있어 정산 상태로는 거르지 않는다 — 문서는 인플루언서 몫이 지급돼야 기한을 갖는다.
        BooleanBuilder where = adminWhere(EnumSet.allOf(SettlementStatus.class), keyword, marketId, creatorId)
                .and(settlementTaxDocument.type.eq(TaxDocumentType.CREATOR_CASH_RECEIPT))
                .and(settlementTaxDocument.status.eq(TaxDocumentStatus.PENDING_INPUT))
                .and(settlementTaxDocument.dueDate.lt(today));
        List<OverdueCashReceipt> content = queryFactory
                .select(settlement, settlementTaxDocument, settlementPayout.paidAt)
                .from(settlement)
                .join(settlement.contract, contract).fetchJoin()
                .join(settlement.market, market).fetchJoin()
                .join(settlement.creator, creator).fetchJoin()
                .join(settlementTaxDocument).on(settlementTaxDocument.settlementId.eq(settlement.id))
                .leftJoin(settlementPayout).on(settlementPayout.settlementId.eq(settlement.id),
                        settlementPayout.payee.eq(SettlementPayee.CREATOR))
                .where(where)
                .orderBy(settlementTaxDocument.dueDate.asc(), settlementTaxDocument.id.asc())
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch().stream()
                .map(row -> new OverdueCashReceipt(row.get(settlement), row.get(settlementTaxDocument),
                        row.get(settlementPayout.paidAt)))
                .toList();
        return PageableExecutionUtils.getPage(content, pageable, () -> {
            Long total = queryFactory.select(settlementTaxDocument.count()).from(settlement)
                    .join(settlement.contract, contract)
                    .join(settlement.market, market)
                    .join(settlement.creator, creator)
                    .join(settlementTaxDocument).on(settlementTaxDocument.settlementId.eq(settlement.id))
                    .where(where)
                    .fetchOne();
            return total == null ? 0 : total;
        });
    }

    private static BooleanBuilder adminWhere(Collection<SettlementStatus> statuses, String keyword, Long marketId,
                                             Long creatorId) {
        BooleanBuilder where = new BooleanBuilder(settlement.status.in(statuses));
        if (marketId != null) {
            where.and(settlement.market.id.eq(marketId));
        }
        if (creatorId != null) {
            where.and(settlement.creator.id.eq(creatorId));
        }
        if (keyword == null || keyword.isBlank()) {
            return where;
        }
        String trimmed = keyword.trim();
        if (trimmed.regionMatches(true, 0, SETTLEMENT_NUMBER_PREFIX, 0, SETTLEMENT_NUMBER_PREFIX.length())) {
            return where.and(settlement.settlementNumber.upper().startsWith(trimmed.toUpperCase()));
        }
        String pattern = "%" + trimmed + "%";
        return where.and(contract.title.like(pattern).or(market.marketName.like(pattern))
                .or(creator.showroomName.like(pattern)));
    }

    /**
     * 「일정」 열 = 상태별 다음 날짜(7-1) — 확인 마감 · 합의 기한 · 지급 예정일 · 지급 완료 · 지급 실패 시각. 같은 식으로 정렬한다.
     */
    private static OrderSpecifier<?>[] adminOrder(SettlementAdminSort sort) {
        QSettlementAdjustment adjustment = new QSettlementAdjustment("orderAdjustment");
        QSettlementPayout failed = new QSettlementPayout("orderFailedPayout");
        Expression<LocalDateTime> agreementDue = JPAExpressions.select(adjustment.deadlineAt).from(adjustment)
                .where(adjustment.settlementId.eq(settlement.id));
        Expression<LocalDateTime> failedAt = JPAExpressions.select(failed.failedAt.max()).from(failed)
                .where(failed.settlementId.eq(settlement.id), failed.status.eq(PayoutStatus.FAILED));
        return switch (sort) {
            case SALES_DESC -> new OrderSpecifier<?>[]{settlement.confirmedSalesAmount.desc(), settlement.id.desc()};
            case REVIEW_DUE_ASC -> new OrderSpecifier<?>[]{settlement.reviewDueAt.asc(), settlement.id.asc()};
            case AGREEMENT_DUE_ASC -> new OrderSpecifier<?>[]{new OrderSpecifier<>(Order.ASC, agreementDue),
                    settlement.id.asc()};
            case FAILED_AT_ASC -> new OrderSpecifier<?>[]{new OrderSpecifier<>(Order.ASC, failedAt), settlement.id.asc()};
            case SCHEDULE_DESC -> {
                Expression<LocalDateTime> payoutDue = Expressions.dateTimeTemplate(LocalDateTime.class,
                        "cast({0} as LocalDateTime)", settlement.payoutDueDate);
                Expression<LocalDateTime> schedule = new CaseBuilder()
                        .when(settlement.status.eq(SettlementStatus.REVIEWING))
                        .then((Expression<LocalDateTime>) settlement.reviewDueAt)
                        .when(settlement.status.eq(SettlementStatus.ADJUSTING)).then(agreementDue)
                        .when(settlement.status.eq(SettlementStatus.PAYOUT_SCHEDULED)).then(payoutDue)
                        .when(settlement.status.eq(SettlementStatus.PAID)).then(settlement.paidAt)
                        .otherwise(failedAt);
                yield new OrderSpecifier<?>[]{
                        new OrderSpecifier<>(Order.DESC, schedule, OrderSpecifier.NullHandling.NullsLast),
                        settlement.id.desc()};
            }
        };
    }

    private static long longOf(Long value) {
        return value == null ? 0 : value;
    }

    private Page<Settlement> page(BooleanBuilder where, OrderSpecifier<?>[] order, Pageable pageable) {
        var query = queryFactory.selectFrom(settlement)
                .join(settlement.groupBuy, groupBuy).fetchJoin()
                .join(settlement.contract, contract).fetchJoin()
                .join(settlement.market, market).fetchJoin()
                .join(settlement.creator, creator).fetchJoin()
                .where(where)
                .orderBy(order);
        if (pageable.isPaged()) {
            query.offset(pageable.getOffset()).limit(pageable.getPageSize());
        }
        List<Settlement> content = query.fetch();
        return PageableExecutionUtils.getPage(content, pageable, () -> {
            Long total = queryFactory.select(settlement.count()).from(settlement)
                    .join(settlement.contract, contract)
                    .join(settlement.market, market)
                    .join(settlement.creator, creator)
                    .where(where)
                    .fetchOne();
            return total == null ? 0 : total;
        });
    }

    private static OrderSpecifier<?>[] order(SettlementPartySort sort, NumberPath<Long> payout) {
        if (sort == SettlementPartySort.PAYOUT_DESC) {
            return new OrderSpecifier<?>[]{payout.desc(), settlement.createdAt.desc(), settlement.id.desc()};
        }
        return new OrderSpecifier<?>[]{settlement.createdAt.desc(), settlement.id.desc()};
    }

    private static String pattern(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return "%" + keyword.trim() + "%";
    }
}
