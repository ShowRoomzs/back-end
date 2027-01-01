package showroomz.domain.contract.repository;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;
import showroomz.domain.contract.entity.*;
import showroomz.domain.contract.type.*;
import showroomz.domain.market.entity.QMarket;
import showroomz.domain.market.type.MarketStatus;
import showroomz.domain.member.creator.entity.QCreator;
import showroomz.domain.member.creator.type.CreatorStatus;
import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class AdminContractRepository {
    private final JPAQueryFactory queries;
    private static final QContract c = QContract.contract;
    private static final QContractResendRequest r = QContractResendRequest.contractResendRequest;
    private static final QContractTerminationRequest t = QContractTerminationRequest.contractTerminationRequest;

    /** 체결 전 상태 — 첫 화면의 「처리할 일」과 「기다리는 중」 */
    private static final List<ContractStatus> BOARD_OPEN = List.of(ContractStatus.REVIEW_PENDING, ContractStatus.REVIEW_REJECTED,
            ContractStatus.SIGNING, ContractStatus.CONCLUSION_PENDING);

    /** 서명 확인 큐가 서명 기한 몇 시간 전부터 뜨는가(1226 AG-16 「하루 전」). */
    public static final int SIGNATURE_CHECK_HOURS = 24;

    public Page<Contract> search(AdminContractTab tab, AdminContractQueue queue, String keyword, Long marketId, Long creatorId,
                                 AdminContractSort sort, Pageable page, LocalDateTime now) {
        BooleanBuilder where = filter(tab, queue, now);
        if (marketId != null) where.and(c.market.id.eq(marketId));
        if (creatorId != null) where.and(c.creator.id.eq(creatorId));
        if (keyword != null && !keyword.isBlank()) where.and(matches(keyword.trim()));
        var query = queries.selectFrom(c).leftJoin(c.market).fetchJoin().leftJoin(c.creator).fetchJoin().where(where);
        if (queue == AdminContractQueue.RESEND) {
            query.leftJoin(r).on(r.contract.eq(c).and(r.handledAt.isNull()))
                    .groupBy(c.id).orderBy(r.requestedAt.min().asc(), c.id.asc());
        } else {
            OrderSpecifier<?> order = queue == AdminContractQueue.CONCLUSION ? c.signatureAsOf.asc()
                    : queue == AdminContractQueue.SIGNATURE ? c.signatureDeadlineAt.asc()
                    : queue == AdminContractQueue.REVIEW ? c.reviewRequestedAt.asc()
                    : sort == AdminContractSort.CREATED_DESC ? c.createdAt.desc()
                    : sort == AdminContractSort.START_AT_ASC ? c.groupBuyStartAt.asc().nullsLast()
                    : sort == AdminContractSort.RECENT_DESC ? c.closedAt.coalesce(c.establishedAt, c.createdAt).desc()
                    : c.reviewRequestedAt.asc();
            query.orderBy(order, c.id.asc());
        }
        List<Contract> rows = query.offset(page.getOffset()).limit(page.getPageSize()).fetch();
        Long count = queries.select(c.count()).from(c).leftJoin(c.market).leftJoin(c.creator).where(where).fetchOne();
        return new PageImpl<>(rows, page, count == null ? 0 : count);
    }

    public long countQueue(AdminContractQueue queue, LocalDateTime now) {
        Long count = queries.select(c.count()).from(c).where(filter(AdminContractTab.ALL, queue, now)).fetchOne();
        return count == null ? 0 : count;
    }

    /** 큐의 계약 전부 — 어드민 홈이 기한을 계산해 급한 건을 한 줄씩 올린다(1226 3-8). */
    public List<Contract> findInQueue(AdminContractQueue queue, LocalDateTime now) {
        return queries.selectFrom(c).leftJoin(c.market).fetchJoin().leftJoin(c.creator).fetchJoin()
                .where(filter(AdminContractTab.ALL, queue, now)).orderBy(c.id.asc()).fetch();
    }

    /**
     * 큐에서 가장 오래 기다린 건의 기준 시각(55 계획서 A1 — 어드민 홈 대기 행의 경과). 큐 정의는 {@link #filter}를 그대로 쓰고, 기준 열은
     * 큐별 고정 정렬({@link #search})과 같다 — 검토 요청 · 서명 확인 기준 · 서명 기한 · 미처리 재발송 요청 · 처리 대기 해지 요청. 비면 null.
     */
    public LocalDateTime oldestInQueue(AdminContractQueue queue, LocalDateTime now) {
        BooleanBuilder inQueue = filter(AdminContractTab.ALL, queue, now);
        return switch (queue) {
            case REVIEW -> queries.select(c.reviewRequestedAt.min()).from(c).where(inQueue).fetchOne();
            case CONCLUSION -> queries.select(c.signatureAsOf.min()).from(c).where(inQueue).fetchOne();
            case SIGNATURE -> queries.select(c.signatureDeadlineAt.min()).from(c).where(inQueue).fetchOne();
            // 요청 행 기준 — 큐 조건의 EXISTS 가 r · t 별칭을 쓰므로 바깥 요청 행은 별칭을 따로 둔다.
            case RESEND -> {
                QContractResendRequest oldest = new QContractResendRequest("oldestResend");
                yield queries.select(oldest.requestedAt.min()).from(oldest)
                        .where(oldest.contract.id.in(JPAExpressions.select(c.id).from(c).where(inQueue)),
                                oldest.handledAt.isNull())
                        .fetchOne();
            }
            case TERMINATION -> {
                QContractTerminationRequest oldest = new QContractTerminationRequest("oldestTermination");
                yield queries.select(oldest.requestedAt.min()).from(oldest)
                        .where(oldest.contract.id.in(JPAExpressions.select(c.id).from(c).where(inQueue)),
                                oldest.status.eq(ContractTerminationRequestStatus.PENDING))
                        .fetchOne();
            }
        };
    }

    /** 첫 화면(68 계획 · AG-23)의 진행 중 계약 전부 — 체결 전 상태와 해지 요청이 걸린 계약. 묶음은 서비스가 가른다. */
    public List<Contract> findBoardOpen(String keyword) {
        BooleanBuilder where = new BooleanBuilder(c.deletedAt.isNull())
                .and(c.status.in(BOARD_OPEN).or(pendingTermination()));
        if (keyword != null) where.and(matches(keyword));
        return queries.selectFrom(c).leftJoin(c.market).fetchJoin().leftJoin(c.creator).fetchJoin().where(where)
                .orderBy(c.id.asc()).fetch();
    }

    /** 채널 정보의 「진행 중」 계약(68 계획 AJ-55) — {@link #findBoardOpen}과 같은 조건을 회원 하나로 좁힌다. 둘 중 하나는 null 이다. */
    public List<Contract> findBoardOpenOf(Long marketId, Long creatorId) {
        BooleanBuilder where = new BooleanBuilder(c.deletedAt.isNull()).and(c.status.in(BOARD_OPEN).or(pendingTermination()));
        if (marketId != null) where.and(c.market.id.eq(marketId));
        if (creatorId != null) where.and(c.creator.id.eq(creatorId));
        return queries.selectFrom(c).leftJoin(c.market).fetchJoin().leftJoin(c.creator).fetchJoin().where(where)
                .orderBy(c.id.asc()).fetch();
    }

    public long countBoardDone(AdminContractBoardGroup group, String keyword) {
        Long count = queries.select(c.count()).from(c).leftJoin(c.market).leftJoin(c.creator)
                .where(boardDone(group, keyword)).fetchOne();
        return count == null ? 0 : count;
    }

    /** 첫 화면의 계약 성립 · 종료 한 쪽 — 최근 순이 기본이다. */
    public List<Contract> findBoardDone(AdminContractBoardGroup group, String keyword, AdminContractSort sort, Pageable page) {
        OrderSpecifier<?> order = sort == AdminContractSort.START_AT_ASC ? c.groupBuyStartAt.asc().nullsLast()
                : c.closedAt.coalesce(c.establishedAt, c.createdAt).desc();
        return queries.selectFrom(c).leftJoin(c.market).fetchJoin().leftJoin(c.creator).fetchJoin()
                .where(boardDone(group, keyword)).orderBy(order, c.id.desc())
                .offset(page.getOffset()).limit(page.getPageSize()).fetch();
    }

    private BooleanBuilder boardDone(AdminContractBoardGroup group, String keyword) {
        BooleanBuilder where = new BooleanBuilder(c.deletedAt.isNull());
        if (group == AdminContractBoardGroup.CONCLUDED) {
            where.and(c.status.eq(ContractStatus.CONCLUDED));
        } else {
            where.and(c.status.in(ContractStatus.DECLINED, ContractStatus.EXPIRED, ContractStatus.CANCELED, ContractStatus.TERMINATED));
        }
        where.and(pendingTermination().not());
        if (keyword != null) where.and(matches(keyword));
        return where;
    }

    /** 공구명 · 브랜드명 · 인플루언서명 · 계약번호. */
    private static BooleanExpression matches(String term) {
        return c.title.containsIgnoreCase(term).or(c.contractNumber.containsIgnoreCase(term))
                .or(c.market.marketName.containsIgnoreCase(term)).or(c.creator.showroomName.containsIgnoreCase(term));
    }

    private static BooleanExpression pendingTermination() {
        return JPAExpressions.selectOne().from(t)
                .where(t.contract.eq(c), t.status.eq(ContractTerminationRequestStatus.PENDING)).exists();
    }

    /**
     * 당사자 정지로 멈추지 않은 계약(68 계획 · AG-23) — 정지 중에는 승인 · 공구 생성이 막혀 운영팀이 할 일이 아니다. 정지 뒤에 들어온 검토 요청은
     * 보류 표시가 없어 당사자의 지금 상태도 본다.
     */
    private static BooleanExpression notHeld() {
        QMarket market = new QMarket("heldMarket");
        QCreator creator = new QCreator("heldCreator");
        return c.sanctionHoldSince.isNull()
                .and(JPAExpressions.selectOne().from(market)
                        .where(market.eq(c.market), market.status.eq(MarketStatus.SUSPENDED)).notExists())
                .and(JPAExpressions.selectOne().from(creator)
                        .where(creator.eq(c.creator), creator.status.eq(CreatorStatus.SUSPENDED)).notExists());
    }

    private BooleanBuilder filter(AdminContractTab tab, AdminContractQueue queue, LocalDateTime now) {
        BooleanBuilder where = new BooleanBuilder(c.status.ne(ContractStatus.DRAFT)).and(c.deletedAt.isNull());
        // Queue selection overrides the tab and sort, as each queue has its own status definition.
        if (queue != null) {
            switch (queue) {
                case REVIEW -> where.and(c.status.eq(ContractStatus.REVIEW_PENDING)).and(notHeld());
                // 해지 요청이 걸린 계약은 해지 요청 큐에만 둔다 — 한 계약은 할 일 하나다.
                case CONCLUSION -> where.and(c.status.eq(ContractStatus.CONCLUSION_PENDING)).and(notHeld())
                        .and(pendingTermination().not());
                // 서명 확인 — 기한 하루 전부터 양측 서명을 저장하거나 만료될 때까지. 당사자 정지로 기한이 멈춘 계약은 뺀다.
                case SIGNATURE -> where.and(c.status.eq(ContractStatus.SIGNING)).and(notHeld())
                        .and(c.signatureDeadlineAt.loe(now.plusHours(SIGNATURE_CHECK_HOURS)));
                // 재발송 처리는 서명 진행 중에만 된다(handleResend) — 거절·만료·취소·서명 완료로 넘어간 계약의
                // 미처리 요청은 처리할 방법이 없으므로 큐에 남기지 않는다.
                case RESEND -> where.and(c.status.eq(ContractStatus.SIGNING)).and(JPAExpressions.selectOne().from(r)
                        .where(r.contract.eq(c), r.handledAt.isNull()).exists());
                // 해지 요청(1021 설계서 1-4) — 처리 대기 요청이 있는 계약. 오픈 · 종결로 요청이 닫히면 큐에서 빠진다.
                case TERMINATION -> where.and(pendingTermination());
            }
        } else if (tab == AdminContractTab.CLOSED) {
            where.and(c.status.in(ContractStatus.DECLINED, ContractStatus.EXPIRED, ContractStatus.CANCELED, ContractStatus.TERMINATED));
        } else if (tab != null && tab != AdminContractTab.ALL) {
            where.and(c.status.eq(ContractStatus.valueOf(tab.name())));
        }
        return where;
    }
}
