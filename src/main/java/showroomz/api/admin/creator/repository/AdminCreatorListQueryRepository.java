package showroomz.api.admin.creator.repository;

import java.util.HashMap;
import showroomz.api.admin.common.AdminMemberListPager;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import showroomz.api.admin.common.AdminMemberListKeyword;
import showroomz.api.admin.common.AdminMemberListTab;
import showroomz.domain.member.common.type.MemberWithdrawalStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.entity.QCreator;
import showroomz.domain.member.creator.entity.QCreatorWithdrawalRequest;
import showroomz.domain.member.creator.type.CreatorStatus;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 어드민 인플루언서 회원 목록(ui-admin-16 rev.7 · 55 계획서 M1) — 브랜드 목록({@code AdminBrandListQueryRepository})과 대칭이다. Creator 행은
 * 입점 승인 때만 생기므로 별도 모집단 조건이 없다. 열린 탈퇴 신청은 인플루언서당 1건({@code uk_creator_withdrawal_pending})이라 LEFT JOIN 이
 * 행을 늘리지 않는다.
 *
 * <p>검색은 {@code INF-} 회원번호 정확 일치 · 그 밖은 쇼룸명 또는 업무용 이메일 부분 일치(대소문자 무시 · D13-6).
 */
@Repository
@RequiredArgsConstructor
public class AdminCreatorListQueryRepository {

    private static final QCreator creator = QCreator.creator;
    private static final QCreatorWithdrawalRequest pending = QCreatorWithdrawalRequest.creatorWithdrawalRequest;

    private final JPAQueryFactory queryFactory;

    /** 목록 한 행 — 인플루언서 · 열린 탈퇴 신청 시각(없으면 null). */
    public record Row(Creator creator, LocalDateTime withdrawalRequestedAt) {
    }

    /** 조건에 맞는 인플루언서 전부의 정렬 키 — 정렬은 {@code AdminMemberListPager}가 한다. */
    public List<AdminMemberListPager.Key> findKeys(AdminMemberListTab tab, AdminMemberListKeyword keyword) {
        return joined(queryFactory.select(creator.id, creator.status, creator.withdrawnAt, creator.showroomName, creator.createdAt,
                creator.user.lastLoginAt))
                .where(base(keyword).and(tabCondition(tab))).fetch().stream()
                .map(t -> new AdminMemberListPager.Key(t.get(creator.id), t.get(creator.status) == CreatorStatus.WITHDRAWN,
                        t.get(creator.withdrawnAt), t.get(creator.createdAt), t.get(creator.user.lastLoginAt),
                        t.get(creator.showroomName)))
                .toList();
    }

    /** 이 인플루언서들의 행 — 받은 순서 그대로. */
    public List<Row> findRows(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Row> rows = new HashMap<>();
        for (Tuple t : joined(queryFactory.select(creator, pending.requestedAt)).join(creator.user).fetchJoin()
                .where(creator.id.in(ids)).fetch()) {
            rows.put(t.get(creator).getId(), new Row(t.get(creator), t.get(pending.requestedAt)));
        }
        return ids.stream().map(rows::get).toList();
    }

    /** 탭별 건수 — 상태 조건만 빼고 검색어는 그대로(D13-2). 대기 행은 대기에만 센다. */
    public Map<AdminMemberListTab, Long> countByTab(AdminMemberListKeyword keyword) {
        Map<AdminMemberListTab, Long> counts = new EnumMap<>(AdminMemberListTab.class);
        for (AdminMemberListTab tab : AdminMemberListTab.values()) {
            counts.put(tab, 0L);
        }
        List<Tuple> byStatus = joined(queryFactory.select(creator.status, creator.count()))
                .where(base(keyword).and(pending.id.isNull()))
                .groupBy(creator.status)
                .fetch();
        for (Tuple t : byStatus) {
            CreatorStatus status = t.get(creator.status);
            long count = t.get(creator.count()) == null ? 0 : t.get(creator.count());
            counts.merge(tabOf(status), count, Long::sum);
        }
        Long waiting = joined(queryFactory.select(creator.count())).where(base(keyword).and(pending.id.isNotNull()))
                .fetchOne();
        counts.put(AdminMemberListTab.WITHDRAWAL_PENDING, waiting == null ? 0 : waiting);
        counts.put(AdminMemberListTab.ALL, counts.get(AdminMemberListTab.ACTIVE) + counts.get(AdminMemberListTab.SUSPENDED)
                + counts.get(AdminMemberListTab.WITHDRAWAL_PENDING) + counts.get(AdminMemberListTab.WITHDRAWN));
        return counts;
    }

    /** 대기 탭 요약 「최장 대기 N일」의 재료 — 가장 오래된 열린 신청 시각. */
    public LocalDateTime oldestPendingRequestedAt(AdminMemberListKeyword keyword) {
        return joined(queryFactory.select(pending.requestedAt.min())).where(base(keyword).and(pending.id.isNotNull()))
                .fetchOne();
    }

    // ------------------------------------------------------------------

    private <T> JPAQuery<T> joined(JPAQuery<T> query) {
        return query.from(creator)
                .leftJoin(pending).on(pending.creatorId.eq(creator.id).and(pending.status.eq(MemberWithdrawalStatus.PENDING)));
    }

    private static BooleanBuilder base(AdminMemberListKeyword keyword) {
        BooleanBuilder where = new BooleanBuilder();
        if (keyword.memberId() != null) {
            where.and(creator.id.eq(keyword.memberId()));
        } else if (keyword.text() != null) {
            // 탈퇴한 인플루언서는 본인 정보를 파기했다 — 쇼룸명으로만 찾는다(1226 AF-40). 인스타그램은 주소 안의 아이디로 찾는다.
            String handle = keyword.compact().replaceFirst("^@", "");
            where.and(keyword.matchesName(creator.showroomName).or(creator.status.ne(CreatorStatus.WITHDRAWN)
                    .and(creator.businessEmail.containsIgnoreCase(keyword.text()).or(keyword.matchesName(creator.realName))
                            .or(keyword.matchesDigits(creator.phoneNumber))
                            .or(handle.isEmpty() ? null : creator.instagramUrl.containsIgnoreCase("instagram.com/" + handle)))));
        }
        return where;
    }

    private static BooleanExpression tabCondition(AdminMemberListTab tab) {
        return switch (tab) {
            case ALL -> null;
            case ACTIVE -> creator.status.eq(CreatorStatus.ACTIVE).and(pending.id.isNull());
            case SUSPENDED -> creator.status.eq(CreatorStatus.SUSPENDED).and(pending.id.isNull());
            case WITHDRAWAL_PENDING -> pending.id.isNotNull();
            case WITHDRAWN -> creator.status.eq(CreatorStatus.WITHDRAWN);
        };
    }

    private static AdminMemberListTab tabOf(CreatorStatus status) {
        return switch (status) {
            case SUSPENDED -> AdminMemberListTab.SUSPENDED;
            case WITHDRAWN -> AdminMemberListTab.WITHDRAWN;
            case ACTIVE -> AdminMemberListTab.ACTIVE;
        };
    }
}
