package showroomz.domain.metrics.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;
import showroomz.domain.contract.entity.ContractItem;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 어드민 운영 지표(1017 설계서 7-2 · 68 계획 3-12) 원천 — <b>집계 전용 · 저장 없음</b>. MVP 규모(공구 수십 · 주문 수백)라 기간의 원천 행을
 * 읽어 서비스가 막대마다 나눠 센다. 쿼리는 전부 기간 [from, to) 로 자른다.
 */
@Repository
public class MetricsQueryRepository {

    /**
     * 지표 쿼리 하나의 상한(58 계획 1-1) — 넘으면 쿼리가 취소된다. 계산 하나가 커넥션을 끝까지 잡으므로 느린 쿼리가 풀을 말리지 않게 한다
     * (10-26 개발 서버 무응답).
     */
    public static final int QUERY_TIMEOUT_MILLIS = 10_000;
    public static final String QUERY_TIMEOUT_HINT = "jakarta.persistence.query.timeout";

    @PersistenceContext
    private EntityManager em;

    private <T> TypedQuery<T> query(String jpql, Class<T> type) {
        return em.createQuery(jpql, type).setHint(QUERY_TIMEOUT_HINT, QUERY_TIMEOUT_MILLIS);
    }

    private List<Object[]> between(String jpql, LocalDateTime from, LocalDateTime to) {
        return query(jpql, Object[].class).setParameter("from", from).setParameter("to", to).getResultList();
    }

    // ------------------------------------------------------------------ 판매 · 소비자

    /** 공구 결제 줄 — 결제 시각 기준 · 취소 포함. */
    public List<PaidLine> paidLines(LocalDateTime from, LocalDateTime to) {
        return between("SELECT o.id, o.user.id, o.paidAt, g.id, g.creator.id, g.market.id, op.price * op.quantity "
                + "FROM OrderProduct op JOIN op.order o JOIN op.groupBuy g WHERE o.paidAt >= :from AND o.paidAt < :to", from, to)
                .stream()
                .map(r -> new PaidLine((Long) r[0], (Long) r[1], (LocalDateTime) r[2], (Long) r[3], (Long) r[4], (Long) r[5],
                        ((Number) r[6]).longValue()))
                .toList();
    }

    /** 배송완료 하위주문 — [공구, 배송완료 시각]. 반품·교환율의 분모. */
    public List<Event> deliveries(LocalDateTime from, LocalDateTime to) {
        return events(between("SELECT g.groupBuy.id, g.deliveredAt FROM OrderDeliveryGroup g "
                + "WHERE g.deliveredAt >= :from AND g.deliveredAt < :to AND g.groupBuy IS NOT NULL", from, to));
    }

    /** 반품·교환 신청(결제 대기 제외) — 브랜드 책임 = 배송비 브랜드 부담 ∨ 책임 변경. */
    public List<ClaimLine> claims(LocalDateTime from, LocalDateTime to) {
        return between("SELECT c.type, c.feeBearer, c.faultChangedToSeller, op.groupBuy.id, c.requestedAt "
                + "FROM OrderClaim c JOIN c.orderProduct op WHERE c.requestedAt >= :from AND c.requestedAt < :to "
                + "AND op.groupBuy IS NOT NULL "
                + "AND c.status <> showroomz.domain.order.type.ClaimStatus.PAYMENT_PENDING", from, to).stream()
                .map(r -> new ClaimLine("RETURN".equals(String.valueOf(r[0]))
                        && ("SELLER".equals(String.valueOf(r[1])) || Boolean.TRUE.equals(r[2])), (Long) r[3],
                        (LocalDateTime) r[4]))
                .toList();
    }

    /** 이 소비자들의 결제 시각 전부 — [소비자, 결제 시각]. 재구매율(지금까지 두 번 이상). */
    public List<Event> paidTimes(Collection<Long> userIds, LocalDateTime before) {
        return userIds.isEmpty() ? List.of() : events(query("SELECT o.user.id, o.paidAt FROM Order o "
                + "WHERE o.user.id IN :ids AND o.paidAt < :before", Object[].class)
                .setParameter("ids", userIds).setParameter("before", before).getResultList());
    }

    /** 팔로우 이벤트 — 「인플루언서 id:소비자 id」 → 가장 이른 팔로우 시각. 언팔로우로 지워지는 팔로우 표 대신 이벤트 표를 쓴다. */
    public Map<String, LocalDateTime> firstFollows(Collection<Long> creatorIds, Collection<Long> userIds) {
        Map<String, LocalDateTime> follows = new HashMap<>();
        if (creatorIds.isEmpty() || userIds.isEmpty()) {
            return follows;
        }
        for (Object[] r : query("SELECT e.creatorId, e.userId, MIN(e.occurredAt) FROM CreatorFollowEvent e "
                        + "WHERE e.eventType = showroomz.domain.member.creator.type.FollowEventType.FOLLOW "
                        + "AND e.creatorId IN :creators AND e.userId IN :users GROUP BY e.creatorId, e.userId", Object[].class)
                .setParameter("creators", creatorIds).setParameter("users", userIds).getResultList()) {
            follows.put(r[0] + ":" + r[1], (LocalDateTime) r[2]);
        }
        return follows;
    }

    /** 이 시각의 팔로워 수 — 인플루언서별. */
    public Map<Long, Long> followersAt(LocalDateTime at) {
        return toLongMap(query("SELECT cf.creator.id, COUNT(cf) FROM CreatorFollow cf WHERE cf.createdAt < :at "
                + "GROUP BY cf.creator.id", Object[].class).setParameter("at", at).getResultList());
    }

    /** 신규 가입 — [가입 방법, 가입 시각]. */
    public List<Signup> signups(LocalDateTime from, LocalDateTime to) {
        return between("SELECT u.providerType, u.createdAt FROM Users u "
                + "WHERE u.roleType = showroomz.api.app.auth.entity.RoleType.USER "
                + "AND u.createdAt >= :from AND u.createdAt < :to", from, to).stream()
                .map(r -> new Signup(String.valueOf(r[0]), (LocalDateTime) r[1])).toList();
    }

    // ------------------------------------------------------------------ 브랜드 · 인플루언서

    /** 이 시각 전에 연 공구 전부 — [인플루언서, 오픈 시각]. 재공구율(지금까지 두 번 이상). */
    public List<Event> openedTimes(LocalDateTime before) {
        return events(query("SELECT g.creator.id, g.openedAt FROM GroupBuy g WHERE g.openedAt < :before", Object[].class)
                .setParameter("before", before).getResultList());
    }

    /**
     * 이 시각 전에 성립한 계약 전부 — [브랜드, 성립 시각]. 성립 = 양측 서명 완료(1021 기-05), 값이 없는 옛 계약은 공구 생성 처리 시각.
     */
    public List<Event> establishedContracts(LocalDateTime before) {
        return events(query("SELECT c.market.id, COALESCE(c.establishedAt, c.concludedAt) FROM Contract c "
                + "WHERE c.deletedAt IS NULL AND COALESCE(c.establishedAt, c.concludedAt) < :before", Object[].class)
                .setParameter("before", before).getResultList());
    }

    /** 신규 입점 — 승인한 브랜드 · 인플루언서. */
    public List<Onboarding> approvedOnboarding(LocalDateTime from, LocalDateTime to) {
        List<Onboarding> rows = new ArrayList<>();
        between("SELECT m.id, COALESCE(m.marketName, a.marketName), a.processedAt FROM SellerApplication a JOIN a.seller s "
                + "LEFT JOIN Market m ON m.seller = s WHERE a.status = showroomz.api.seller.auth.type.SellerStatus.APPROVED "
                + "AND s.roleType = showroomz.api.app.auth.entity.RoleType.SELLER "
                + "AND a.processedAt >= :from AND a.processedAt < :to", from, to)
                .forEach(r -> rows.add(new Onboarding(true, (Long) r[0], (String) r[1], (LocalDateTime) r[2])));
        between("SELECT c.id, COALESCE(c.showroomName, a.accountId), a.processedAt FROM CreatorApplication a "
                + "LEFT JOIN Creator c ON c.user = a.user "
                + "WHERE a.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.APPROVED "
                + "AND a.processedAt >= :from AND a.processedAt < :to", from, to)
                .forEach(r -> rows.add(new Onboarding(false, (Long) r[0], (String) r[1], (LocalDateTime) r[2])));
        return rows;
    }

    public Map<Long, String> marketNames(Collection<Long> marketIds) {
        return names("SELECT m.id, m.marketName FROM Market m WHERE m.id IN :ids", marketIds);
    }

    public Map<Long, String> showroomNames(Collection<Long> creatorIds) {
        return names("SELECT c.id, c.showroomName FROM Creator c WHERE c.id IN :ids", creatorIds);
    }

    // ------------------------------------------------------------------ 공구

    /** 기간에 판매가 걸친 오픈 공구 + {@code ids}(판매가 끝난 뒤 배송완료 · 반품이 들어온 공구). */
    public List<GroupBuyLine> groupBuys(LocalDateTime from, LocalDateTime to, Collection<Long> ids) {
        String select = "SELECT g.id, g.creator.id, g.market.id, g.startAt, COALESCE(g.endedAt, g.endAt), g.status, g.openedAt, "
                + "c.title, m.marketName, cr.showroomName, c.fixedFeeAmount "
                + "FROM GroupBuy g JOIN g.contract c JOIN g.market m JOIN g.creator cr WHERE ";
        List<Object[]> rows = new ArrayList<>(between(select + "g.openedAt IS NOT NULL AND g.startAt < :to "
                + "AND COALESCE(g.endedAt, g.endAt) >= :from", from, to));
        List<Object> found = rows.stream().map(r -> r[0]).toList();
        List<Long> missing = ids.stream().filter(id -> !found.contains(id)).distinct().toList();
        if (!missing.isEmpty()) {
            rows.addAll(query(select + "g.id IN :ids", Object[].class).setParameter("ids", missing).getResultList());
        }
        return rows.stream()
                .map(r -> new GroupBuyLine((Long) r[0], (Long) r[1], (Long) r[2], (LocalDateTime) r[3], (LocalDateTime) r[4],
                        String.valueOf(r[5]), (LocalDateTime) r[6], (String) r[7], (String) r[8], (String) r[9],
                        r[10] == null ? 0L : ((Number) r[10]).longValue()))
                .toList();
    }

    /** 공구별 판매 수량(취소 제외) — 최소 물량 달성 판정. 결제 시각 무관 · 공구 전체. */
    public Map<Long, Long> soldQuantityByGroupBuy(Collection<Long> groupBuyIds) {
        return groupBuyIds.isEmpty() ? Map.of() : toLongMap(query("SELECT op.groupBuy.id, COALESCE(SUM(op.quantity), 0) "
                + "FROM OrderProduct op JOIN op.order o WHERE op.groupBuy.id IN :ids AND o.paidAt IS NOT NULL "
                + "AND op.status <> showroomz.domain.order.type.OrderProductStatus.CANCELLED "
                + "GROUP BY op.groupBuy.id", Object[].class).setParameter("ids", groupBuyIds).getResultList());
    }

    /** 공구별 거래액(결제 · 취소 포함) — 공구 전체. ROI 분자. */
    public Map<Long, Long> grossByGroupBuy(Collection<Long> groupBuyIds) {
        return groupBuyIds.isEmpty() ? Map.of() : toLongMap(query("SELECT op.groupBuy.id, "
                + "COALESCE(SUM(op.price * op.quantity), 0) FROM OrderProduct op JOIN op.order o "
                + "WHERE op.groupBuy.id IN :ids AND o.paidAt IS NOT NULL GROUP BY op.groupBuy.id", Object[].class)
                .setParameter("ids", groupBuyIds).getResultList());
    }

    /** 공구 · 옵션별 판매 수량(취소 제외) — [공구 id → 행]. 정산 전 리워드 추정용(71 계획 4절 ①). */
    public Map<Long, List<VariantSold>> soldByVariant(Collection<Long> groupBuyIds) {
        return groupBuyIds.isEmpty() ? Map.of() : query("SELECT op.groupBuy.id, p.productId, v.variantId, op.price, "
                + "COALESCE(SUM(op.quantity), 0) FROM OrderProduct op JOIN op.order o JOIN op.variant v JOIN v.product p "
                + "WHERE op.groupBuy.id IN :ids AND o.paidAt IS NOT NULL "
                + "AND op.status <> showroomz.domain.order.type.OrderProductStatus.CANCELLED "
                + "GROUP BY op.groupBuy.id, p.productId, v.variantId, op.price", Object[].class)
                .setParameter("ids", groupBuyIds).getResultList().stream()
                .collect(Collectors.groupingBy(r -> (Long) r[0], Collectors.mapping(r -> new VariantSold((Long) r[1], (Long) r[2],
                        ((Number) r[3]).intValue(), ((Number) r[4]).longValue()), Collectors.toList())));
    }

    public record VariantSold(Long productId, Long variantId, int unitPrice, long quantity) {
    }

    /** 공구별 계약 항목 — 최소 물량 합 · 리워드(정산 전 리워드 추정). */
    public Map<Long, List<ContractItem>> contractItemsByGroupBuy(Collection<Long> groupBuyIds) {
        Map<Long, List<ContractItem>> items = new HashMap<>();
        if (groupBuyIds.isEmpty()) {
            return items;
        }
        for (Object[] r : query("SELECT g.id, i FROM GroupBuy g, ContractItem i WHERE i.contract = g.contract "
                        + "AND g.id IN :ids", Object[].class)
                .setParameter("ids", groupBuyIds).getResultList()) {
            items.computeIfAbsent((Long) r[0], k -> new ArrayList<>()).add((ContractItem) r[1]);
        }
        return items;
    }

    /** 정산된 공구의 리워드 — [공구 id, 리워드]. */
    public Map<Long, Long> rewardByGroupBuy(Collection<Long> groupBuyIds) {
        return groupBuyIds.isEmpty() ? Map.of() : toLongMap(query("SELECT s.groupBuy.id, s.rewardAmount FROM Settlement s "
                + "WHERE s.groupBuy.id IN :ids", Object[].class).setParameter("ids", groupBuyIds).getResultList());
    }

    // ------------------------------------------------------------------ 운영 — 「기한 안에 처리」 원천(AI-40 ④)

    /**
     * 운영자가 처리를 끝낸 할 일 — [접수 시각, 처리 시각, 셋째 값]. 회원이 거두거나 저절로 닫힌 것은 세지 않는다. 셋째 값은
     * {@link TaskSource} 마다 다르다(없으면 null).
     */
    public List<Object[]> handledTasks(TaskSource source, LocalDateTime from, LocalDateTime to) {
        return between(source.jpql, from, to);
    }

    /** 처리 시각이 남는 원천 — 할 일 하나가 원천 여럿일 수 있다(입점 심사 = 브랜드 + 인플루언서). */
    public enum TaskSource {
        /** 셋째 값 — 정지 소명이면 그 정지 id, 브랜드에 확인을 부탁했으면 문의 id(기한이 3영업일). 반려 이의에 딸린 문의는 {@link #CLAIM_DISPUTE} 가 센다. */
        INQUIRY("SELECT x.createdAt, x.answeredAt, COALESCE(x.sanctionId, CASE WHEN x.brandCheckRequestedAt IS NOT NULL THEN x.id END) "
                + "FROM OneToOneInquiry x "
                + "WHERE x.claimId IS NULL AND x.answeredAt >= :from AND x.answeredAt < :to"),
        /** 같은 게시물의 신고를 한 번에 닫으면 한 건이다 — 기한은 먼저 들어온 신고부터 센다. */
        POST_REPORT("SELECT MIN(x.reportedAt), x.handledAt, x.post.id FROM PostReport x "
                + "WHERE x.handledBy IS NOT NULL AND x.handledAt >= :from AND x.handledAt < :to GROUP BY x.post.id, x.handledAt"),
        SELLER_APPLICATION("SELECT x.createdAt, x.processedAt, x.id FROM SellerApplication x "
                + "WHERE x.processedAt >= :from AND x.processedAt < :to"),
        CREATOR_APPLICATION("SELECT x.createdAt, x.processedAt, x.id FROM CreatorApplication x "
                + "WHERE x.processedAt >= :from AND x.processedAt < :to"),
        OPEN_REVIEW("SELECT x.submittedAt, x.reviewedAt, x.id FROM GroupBuyPost x "
                + "WHERE x.submittedAt IS NOT NULL AND x.reviewedAt >= :from AND x.reviewedAt < :to"),
        CHANGE_REQUEST("SELECT x.requestedAt, x.processedAt, x.id FROM ChangeRequest x "
                + "WHERE x.status <> showroomz.domain.changerequest.type.ChangeRequestStatus.CANCELED "
                + "AND x.processedAt >= :from AND x.processedAt < :to"),
        /** 다시 올린 계약은 계약 표의 시각이 덮이므로 이력에서 읽는다 — 판정마다 바로 앞의 검토 요청과 짝짓는다. */
        CONTRACT_REVIEW("SELECT (SELECT MAX(r.occurredAt) FROM ContractHistory r WHERE r.contract = h.contract "
                + "AND r.eventType = showroomz.domain.contract.type.ContractEventType.REVIEW_REQUESTED "
                + "AND r.occurredAt <= h.occurredAt), h.occurredAt, h.id FROM ContractHistory h "
                + "WHERE h.eventType IN (showroomz.domain.contract.type.ContractEventType.REVIEW_APPROVED, "
                + "showroomz.domain.contract.type.ContractEventType.REVIEW_REJECTED) "
                + "AND h.occurredAt >= :from AND h.occurredAt < :to"),
        PRODUCT_INQUIRY_DELETE("SELECT x.deleteRequestedAt, x.deleteReviewedAt, x.id FROM ProductInquiry x "
                + "WHERE x.deleteRequestedAt IS NOT NULL AND x.deleteReviewedAt >= :from AND x.deleteReviewedAt < :to"),
        GROUP_BUY_STOP("SELECT x.requestedAt, x.decidedAt, x.id FROM GroupBuyChangeRequest x "
                + "WHERE x.status IN (showroomz.domain.groupbuy.type.ChangeRequestStatus.APPROVED, "
                + "showroomz.domain.groupbuy.type.ChangeRequestStatus.REJECTED) "
                + "AND x.decidedAt >= :from AND x.decidedAt < :to"),
        /** 셋째 값 — 공구 시작 시각(해지 요청 기한은 접수 + 3영업일과 공구 시작 중 이른 쪽). */
        CONTRACT_TERMINATION("SELECT x.requestedAt, x.closedAt, x.contract.groupBuyStartAt FROM ContractTerminationRequest x "
                + "WHERE x.status IN (showroomz.domain.contract.type.ContractTerminationRequestStatus.HANDLED, "
                + "showroomz.domain.contract.type.ContractTerminationRequestStatus.REJECTED) "
                + "AND x.closedAt >= :from AND x.closedAt < :to"),
        CLAIM_DISPUTE("SELECT x.disputedAt, x.disputeDecidedAt, x.id FROM OrderClaim x "
                + "WHERE x.disputedAt IS NOT NULL AND x.disputeDecidedAt >= :from AND x.disputeDecidedAt < :to"),
        POST_APPEAL("SELECT x.submittedAt, x.reviewedAt, x.id FROM PostAppeal x "
                + "WHERE x.reviewedAt >= :from AND x.reviewedAt < :to"),
        BRAND_WITHDRAWAL("SELECT x.requestedAt, x.processedAt, x.id FROM BrandWithdrawalRequest x "
                + "WHERE x.status <> showroomz.domain.member.common.type.MemberWithdrawalStatus.CANCELED "
                + "AND x.processedAt >= :from AND x.processedAt < :to"),
        CREATOR_WITHDRAWAL("SELECT x.requestedAt, x.processedAt, x.id FROM CreatorWithdrawalRequest x "
                + "WHERE x.status <> showroomz.domain.member.common.type.MemberWithdrawalStatus.CANCELED "
                + "AND x.processedAt >= :from AND x.processedAt < :to");

        private final String jpql;

        TaskSource(String jpql) {
            this.jpql = jpql;
        }
    }

    // ------------------------------------------------------------------

    private Map<Long, String> names(String jpql, Collection<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            query(jpql, Object[].class).setParameter("ids", ids).getResultList()
                    .forEach(r -> names.put((Long) r[0], (String) r[1]));
        }
        return names;
    }

    private static List<Event> events(List<Object[]> rows) {
        return rows.stream().map(r -> new Event((Long) r[0], (LocalDateTime) r[1])).toList();
    }

    private static Map<Long, Long> toLongMap(List<Object[]> rows) {
        Map<Long, Long> map = new HashMap<>();
        for (Object[] r : rows) {
            if (r[0] != null) {
                map.merge((Long) r[0], r[1] == null ? 0L : ((Number) r[1]).longValue(), Long::sum);
            }
        }
        return map;
    }

    public record PaidLine(Long orderId, Long userId, LocalDateTime paidAt, Long groupBuyId, Long creatorId, Long marketId,
                           long amount) {
    }

    /** 무엇(공구 · 브랜드 · 인플루언서 · 소비자)에 언제 일어났는가. */
    public record Event(Long id, LocalDateTime at) {
    }

    /** @param brandFaultReturn 브랜드 책임 반품인가 */
    public record ClaimLine(boolean brandFaultReturn, Long groupBuyId, LocalDateTime requestedAt) {
    }

    public record Signup(String provider, LocalDateTime at) {
    }

    /** @param targetId 브랜드면 마켓 id · 인플루언서면 인플루언서 id — 아직 만들어지지 않았으면 {@code null} */
    public record Onboarding(boolean brand, Long targetId, String name, LocalDateTime approvedAt) {
    }

    /**
     * @param endAt 실제 종료(조기 마감 · 중단이면 그 시각) — 없으면 예정 종료
     */
    public record GroupBuyLine(Long id, Long creatorId, Long marketId, LocalDateTime startAt, LocalDateTime endAt,
                               String status, LocalDateTime openedAt, String name, String brandName, String creatorName,
                               long fixedFee) {

        public boolean suspended() {
            return "SUSPENDED".equals(status);
        }

        public boolean terminal() {
            return "ENDED".equals(status) || "SETTLED".equals(status) || suspended();
        }

        /** 기간 [from, to) 중 종료됐는가. */
        public boolean endedDuring(LocalDateTime from, LocalDateTime to) {
            return openedAt != null && terminal() && !endAt.isBefore(from) && endAt.isBefore(to);
        }

        /** 기간 [from, to) 중 판매일이 있었는가. */
        public boolean sellingDuring(LocalDateTime from, LocalDateTime to) {
            if (openedAt == null) {
                return false;
            }
            LocalDateTime sellingFrom = openedAt.isAfter(startAt) ? openedAt : startAt;
            return sellingFrom.isBefore(to) && !endAt.isBefore(from);
        }
    }
}
