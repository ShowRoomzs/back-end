package showroomz.api.admin.brand.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberTodoQueries;
import showroomz.api.admin.common.AdminMemberTodoQueries.Side;
import showroomz.api.admin.common.AdminMemberTodos;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.member.common.type.MemberTodoType;
import showroomz.domain.order.type.ClaimTab;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 브랜드별 할 일(1226 AF-30 · 33) — 목록 줄 · 상세 · 「확인할 일 먼저」 정렬이 이 결과 하나를 쓴다. 종류마다 쿼리 하나라 브랜드 수와 무관하다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminBrandTodoReader {

    private static final String ORDER = "showroomz.domain.order.type.";
    private static final String WORK_QUEUE = "g.order.paidAt IS NOT NULL AND g.fulfillmentStatus IN ("
            + ORDER + "FulfillmentStatus.NEW, " + ORDER + "FulfillmentStatus.PREPARING)";

    private final AdminMemberTodoQueries queries;
    private final AdminDuePolicy duePolicy;

    /** @param marketIds 이 브랜드들만. null 이면 전부 */
    public Map<Long, AdminMemberTodos> read(Collection<Long> marketIds, LocalDateTime now) {
        AdminMemberTodos.Collector todos = new AdminMemberTodos.Collector(now);
        // 운영팀이 할 일
        queries.count(todos, MemberTodoType.WITHDRAWAL_REVIEW, "w.marketId", "w.id", "w.requestedAt",
                "FROM BrandWithdrawalRequest w WHERE w.status = showroomz.domain.member.common.type.MemberWithdrawalStatus.PENDING",
                marketIds, Map.of(), duePolicy::reviewDueAt);
        queries.addShared(todos, Side.BRAND, marketIds, now);
        queries.count(todos, MemberTodoType.CONTRACT_REVIEW, "c.market.id", "c.id", "c.reviewRequestedAt",
                "FROM Contract c WHERE c.deletedAt IS NULL AND c.status = showroomz.domain.contract.type.ContractStatus.REVIEW_PENDING",
                marketIds, Map.of(), duePolicy::reviewDueAt);
        queries.addChangeRequests(todos, Side.BRAND, MemberTodoType.BUSINESS_INFO_CHANGE, List.of(ChangeRequestType.BUSINESS_INFO), marketIds);
        queries.addChangeRequests(todos, Side.BRAND, MemberTodoType.SETTLEMENT_ACCOUNT_CHANGE,
                List.of(ChangeRequestType.SETTLEMENT_ACCOUNT), marketIds);
        queries.<Instant>count(todos, MemberTodoType.PRODUCT_REVIEW, "p.market.id", "p.productId", "p.brandEditedAt",
                "FROM Product p WHERE p.deletedAt IS NULL "
                        + "AND p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.PENDING_REVIEW",
                marketIds, Map.of(), duePolicy::productReviewDueAt);
        queries.count(todos, MemberTodoType.PRODUCT_INQUIRY_DELETE, "p.market.id", "i.id", "i.deleteRequestedAt",
                "FROM ProductInquiry i JOIN i.product p WHERE "
                        + "i.exposureStatus = showroomz.domain.inquiry.type.InquiryExposureStatus.DELETE_REQUESTED",
                marketIds, Map.of(), duePolicy::reviewDueAt);
        queries.<LocalDate>count(todos, MemberTodoType.BRAND_TAX_INVOICE_PENDING, "s.market.id", "s.id", "d.dueDate",
                "FROM SettlementTaxDocument d, Settlement s WHERE d.settlementId = s.id "
                        + "AND d.type = showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE "
                        + "AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_ISSUE",
                marketIds, Map.of(), AdminMemberTodoQueries::endOfDay);

        // 브랜드가 할 일 — 기한은 내려 주지 않는다.
        queries.count(todos, MemberTodoType.CANCEL_RESPONSE_PENDING, "g.market.id", "g.order.id", null,
                "FROM OrderCancelRequest r JOIN r.deliveryGroup g WHERE r.status = " + ORDER + "CancelRequestStatus.PENDING AND " + WORK_QUEUE,
                marketIds, Map.of(), null);
        queries.count(todos, MemberTodoType.SHIP_OVERDUE, "g.market.id", "g.order.id", null,
                "FROM OrderDeliveryGroup g WHERE " + WORK_QUEUE + " AND g.shipDueAt < :now AND g.shipDuePausedAt IS NULL",
                marketIds, Map.of("now", now), null);
        claims(todos, MemberTodoType.INSPECTION_PENDING, ClaimTab.INSPECTION, marketIds);
        claims(todos, MemberTodoType.RESHIP_PENDING, ClaimTab.RESHIP, marketIds);
        queries.count(todos, MemberTodoType.SETTLEMENT_ADJUSTING, "s.market.id", "s.id", null,
                "FROM Settlement s WHERE s.status = showroomz.domain.settlement.type.SettlementStatus.ADJUSTING",
                marketIds, Map.of(), null);
        queries.count(todos, MemberTodoType.PRODUCT_INQUIRY_UNANSWERED, "p.market.id", "i.id", null,
                "FROM ProductInquiry i JOIN i.product p WHERE i.status = showroomz.domain.inquiry.type.InquiryStatus.WAITING "
                        + "AND i.exposureStatus <> showroomz.domain.inquiry.type.InquiryExposureStatus.DELETED",
                marketIds, Map.of(), null);
        return todos.collect();
    }

    private void claims(AdminMemberTodos.Collector todos, MemberTodoType type, ClaimTab tab, Collection<Long> marketIds) {
        queries.count(todos, type, "c.marketId", "c.id", null, "FROM OrderClaim c WHERE c.status IN :statuses "
                        // 이의를 확인하는 동안 보낼 수 없는 재발송 대기는 할 일이 아니다(68 계획 · AH-26).
                        + "AND NOT (c.status = " + ORDER + "ClaimStatus.RESHIP_READY AND c.rejectedAt IS NOT NULL "
                        + "AND c.disputeInquiryId IS NOT NULL AND c.disputeDecidedAt IS NULL)", marketIds,
                Map.of("statuses", tab.getStatuses()), null);
    }
}
