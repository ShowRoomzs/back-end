package showroomz.api.admin.creator.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberTodoQueries;
import showroomz.api.admin.common.AdminMemberTodoQueries.Side;
import showroomz.api.admin.common.AdminMemberTodos;
import showroomz.api.admin.post.service.AdminPostQueryService;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.member.common.type.MemberTodoType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 인플루언서별 할 일(1226 AF-39 · 46) — 브랜드({@code AdminBrandTodoReader})와 같은 구조다. 브랜드와 함께 얽힌 일은 두 목록에 모두 나온다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminCreatorTodoReader {

    private static final String GB = "showroomz.domain.groupbuy.type.";
    private static final String TAX = "showroomz.domain.settlement.type.";

    private final AdminMemberTodoQueries queries;
    private final AdminDuePolicy duePolicy;
    private final AdminPostQueryService posts;

    /** @param creatorIds 이 인플루언서들만. null 이면 전부 */
    public Map<Long, AdminMemberTodos> read(Collection<Long> creatorIds, LocalDateTime now) {
        AdminMemberTodos.Collector todos = new AdminMemberTodos.Collector(now);
        // 운영팀이 할 일
        queries.count(todos, MemberTodoType.WITHDRAWAL_REVIEW, "w.creatorId", "w.id", "w.requestedAt",
                "FROM CreatorWithdrawalRequest w WHERE w.status = showroomz.domain.member.common.type.MemberWithdrawalStatus.PENDING",
                creatorIds, Map.of(), duePolicy::reviewDueAt);
        queries.addShared(todos, Side.CREATOR, creatorIds, now);
        generalPosts(todos, creatorIds);
        queries.addChangeRequests(todos, Side.CREATOR, MemberTodoType.BUSINESS_TYPE_CHANGE,
                List.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL), creatorIds);
        queries.addChangeRequests(todos, Side.CREATOR, MemberTodoType.TAX_TYPE_CHANGE, List.of(ChangeRequestType.CREATOR_TAX_TYPE), creatorIds);
        queries.addChangeRequests(todos, Side.CREATOR, MemberTodoType.SETTLEMENT_ACCOUNT_CHANGE,
                List.of(ChangeRequestType.CREATOR_ACCOUNT), creatorIds);
        // 현금영수증은 브랜드가 확인한다 — 운영팀은 세금계산서만.
        queries.count(todos, MemberTodoType.TAX_INVOICE_VERIFY, "s.creator.id", "s.id", "d.submittedAt",
                "FROM SettlementTaxDocument d, Settlement s WHERE d.settlementId = s.id AND d.type = " + TAX
                        + "TaxDocumentType.CREATOR_TAX_INVOICE AND d.status = " + TAX + "TaxDocumentStatus.SUBMITTED",
                creatorIds, Map.of(), duePolicy::reviewDueAt);
        // 첫 계약이 성립했을 때부터 · 기한은 첫 공구가 끝나는 날(AF-46) — 기간이 바뀌면 함께 바뀐다.
        queries.<LocalDateTime>count(todos, MemberTodoType.TAX_TYPE_CHECK, "cr.id", "cr.id", "g.endAt",
                "FROM GroupBuy g JOIN g.creator cr WHERE g.status <> " + GB + "GroupBuyStatus.TERMINATED "
                        + "AND cr.businessType = showroomz.domain.member.creator.type.CreatorBusinessType.BUSINESS "
                        + "AND cr.status <> showroomz.domain.member.creator.type.CreatorStatus.WITHDRAWN "
                        + "AND cr.taxTypeStatus = showroomz.domain.member.creator.type.CreatorTaxTypeStatus.PENDING",
                creatorIds, Map.of(), end -> AdminMemberTodoQueries.endOfDay(showroomz.global.utils.KstDates.toKstDate(end)));

        // 인플루언서가 할 일 — 스튜디오 홈 할 일(CreatorHomeTodoBuilder)과 같은 조건. 기한은 내려 주지 않는다.
        member(todos, MemberTodoType.CONTRACT_SIGN, "c.creator.id", "c.id", "FROM Contract c WHERE c.signatureRequestedAt IS NOT NULL "
                + "AND c.status = showroomz.domain.contract.type.ContractStatus.SIGNING AND c.creatorSignedAt IS NULL "
                + "AND c.deletedAt IS NULL", creatorIds, Map.of());
        member(todos, MemberTodoType.GROUP_BUY_POST_WRITE, "g.creator.id", "g.id", "FROM GroupBuy g WHERE g.status = " + GB
                + "GroupBuyStatus.PREPARING AND NOT EXISTS (SELECT 1 FROM GroupBuyPost gp WHERE gp.groupBuy = g AND gp.reviewStatus <> "
                + GB + "GroupBuyPostReviewStatus.DRAFT)", creatorIds, Map.of());
        member(todos, MemberTodoType.GROUP_BUY_POST_RESUBMIT, "g.creator.id", "g.id", "FROM GroupBuyPost gp JOIN gp.groupBuy g "
                + "WHERE g.status = " + GB + "GroupBuyStatus.PREPARING AND gp.reviewStatus = " + GB
                + "GroupBuyPostReviewStatus.REJECTED", creatorIds, Map.of());
        member(todos, MemberTodoType.GROUP_BUY_POST_HIDDEN_FIX, "g.creator.id", "g.id", "FROM GroupBuyPost gp JOIN gp.groupBuy g WHERE "
                + AdminMemberTodoQueries.HIDDEN + " AND NOT " + AdminMemberTodoQueries.FIXED, creatorIds, Map.of());
        member(todos, MemberTodoType.POST_HIDDEN_FIX, "p.creator.id", "p.id", "FROM Post p WHERE p.postType = "
                + "showroomz.domain.post.type.PostType.GENERAL AND p.status = showroomz.domain.post.type.PostStatus.SUSPENDED "
                + "AND p.deletedAt IS NULL", creatorIds, Map.of());
        member(todos, MemberTodoType.EXTENSION_RESPOND, "g.creator.id", "g.id", "FROM GroupBuyExtensionRequest e JOIN e.groupBuy g "
                + "WHERE e.status = " + GB + "ExtensionRequestStatus.PENDING AND g.status = " + GB
                + "GroupBuyStatus.IN_PROGRESS AND g.endAt > :now", creatorIds, Map.of("now", now));
        member(todos, MemberTodoType.ADJUSTMENT_RESPOND, "a.creatorId", "a.settlementId", "FROM SettlementAdjustment a WHERE a.status = "
                + "showroomz.domain.settlement.adjustment.type.AdjustmentStatus.OPEN AND EXISTS (SELECT 1 FROM SettlementAdjustmentProposal p "
                + "WHERE p.adjustmentId = a.id AND p.status = showroomz.domain.settlement.adjustment.type.ProposalStatus.PENDING "
                + "AND p.proposerType <> showroomz.domain.settlement.adjustment.type.SettlementParty.CREATOR)", creatorIds, Map.of());
        member(todos, MemberTodoType.TAX_INVOICE_ISSUE, "s.creator.id", "s.id", "FROM SettlementTaxDocument d, Settlement s "
                + "WHERE d.settlementId = s.id AND d.type IN (" + TAX + "TaxDocumentType.CREATOR_TAX_INVOICE, " + TAX
                + "TaxDocumentType.CREATOR_CASH_RECEIPT) AND d.status IN (" + TAX + "TaxDocumentStatus.PENDING_INPUT, " + TAX
                + "TaxDocumentStatus.REJECTED)", creatorIds, Map.of());
        return todos.collect();
    }

    /** 게시물(일반 · 공구) — 처리 대상 판정은 게시물 모니터링 하나뿐이라 그 결과를 인플루언서로 나눈다. */
    private void generalPosts(AdminMemberTodos.Collector todos, Collection<Long> creatorIds) {
        List<AdminPostQueryService.ActionItem> items = posts.actionRequiredItems();
        if (items.isEmpty()) {
            return;
        }
        Map<Long, Long> creatorOf = queries.values("p.creator.id", "p.id", "FROM Post p WHERE 1 = 1",
                items.stream().map(AdminPostQueryService.ActionItem::postId).toList(), Map.of());
        for (AdminPostQueryService.ActionItem item : items) {
            Long creatorId = creatorOf.get(item.postId());
            if (creatorIds == null || creatorIds.contains(creatorId)) {
                todos.add(creatorId, item.appeal() ? MemberTodoType.POST_APPEAL_REVIEW : MemberTodoType.POST_REPORT_REVIEW, 1,
                        item.postId(), item.dueAt());
            }
        }
    }

    private void member(AdminMemberTodos.Collector todos, MemberTodoType type, String member, String id, String source,
                        Collection<Long> creatorIds, Map<String, Object> params) {
        queries.count(todos, type, member, id, null, source, creatorIds, params, null);
    }
}
