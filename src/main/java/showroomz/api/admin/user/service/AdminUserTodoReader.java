package showroomz.api.admin.user.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberTodoQueries;
import showroomz.api.admin.common.AdminMemberTodos;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.member.common.type.MemberTodoType;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.ClaimTab;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;

/** 소비자별 할 일(1226 AF-48) — 운영팀 3종 다음에 브랜드 5종. 브랜드가 할 일은 기한을 내려 주지 않는다. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminUserTodoReader {

    private static final String ORDER = "showroomz.domain.order.type.";
    private static final String WORK_QUEUE = "o.paidAt IS NOT NULL AND g.fulfillmentStatus IN ("
            + ORDER + "FulfillmentStatus.NEW, " + ORDER + "FulfillmentStatus.PREPARING)";
    private static final String WAITING = "i.status = showroomz.domain.inquiry.type.InquiryStatus.WAITING";

    /** 이의를 확인하는 동안 브랜드가 보낼 수 없는 재발송 대기는 할 일이 아니다(68 계획 · AH-26). */
    private static final String NOT_HELD_BY_DISPUTE = " AND NOT (c.status = " + ORDER + "ClaimStatus.RESHIP_READY "
            + "AND c.rejectedAt IS NOT NULL AND c.disputeInquiryId IS NOT NULL AND c.disputeDecidedAt IS NULL)";

    private final AdminMemberTodoQueries queries;
    private final AdminDuePolicy duePolicy;

    /** @param userIds 이 소비자들만. null 이면 할 일이 있는 소비자 전부 */
    public Map<Long, AdminMemberTodos> read(Collection<Long> userIds, LocalDateTime now) {
        AdminMemberTodos.Collector todos = new AdminMemberTodos.Collector(now);
        queries.<LocalDateTime>count(todos, MemberTodoType.SANCTION_APPEAL_REVIEW, "i.user.id", "i.id", "i.createdAt",
                "FROM OneToOneInquiry i WHERE " + WAITING + " AND i.sanctionId IS NOT NULL", userIds, Map.of(),
                createdAt -> duePolicy.inquiryDueAt(createdAt, true));
        // 반품 반려 이의가 붙은 문의는 반품·교환에서 처리한다 — 1:1 문의 답변과 겹쳐 세지 않는다.
        // 브랜드에 확인을 부탁한 문의는 기한이 늘어나(AJ-28 ⑤) 따로 센 뒤 합친다.
        for (boolean brandCheck : new boolean[]{false, true}) {
            queries.<LocalDateTime>count(todos, MemberTodoType.INQUIRY_ANSWER, "i.user.id", "i.id", "i.createdAt",
                    "FROM OneToOneInquiry i WHERE " + WAITING + " AND i.sanctionId IS NULL AND i.brandCheckRequestedAt IS "
                            + (brandCheck ? "NOT " : "") + "NULL AND NOT EXISTS (SELECT 1 FROM OrderClaim c "
                            + "WHERE c.disputeInquiryId = i.id AND c.disputeDecidedAt IS NULL)", userIds, Map.of(),
                    createdAt -> duePolicy.inquiryDueAt(createdAt, brandCheck));
        }
        // 환불 작업에는 기한 컬럼이 없다 — 환불 사유가 생긴 날(작업 생성) + 3영업일로 센다(전자상거래법 제18조②).
        queries.count(todos, MemberTodoType.REFUND_RETRY, "o.user.id", "t.id", "t.createdAt",
                "FROM OrderRefundTask t JOIN t.order o WHERE t.status = " + ORDER + "RefundTaskStatus.FAILED", userIds, Map.of(),
                duePolicy::reviewDueAt);

        queries.count(todos, MemberTodoType.CANCEL_RESPONSE_PENDING, "o.user.id", "o.id", null,
                "FROM OrderCancelRequest r JOIN r.deliveryGroup g JOIN g.order o WHERE r.status = " + ORDER
                        + "CancelRequestStatus.PENDING AND " + WORK_QUEUE, userIds, Map.of(), null);
        queries.count(todos, MemberTodoType.SHIP_OVERDUE, "o.user.id", "o.id", null,
                "FROM OrderDeliveryGroup g JOIN g.order o WHERE " + WORK_QUEUE
                        + " AND g.shipDueAt < :now AND g.shipDuePausedAt IS NULL", userIds, Map.of("now", now), null);
        claims(todos, MemberTodoType.INSPECTION_PENDING, ClaimTab.INSPECTION.getStatuses(), userIds);
        claims(todos, MemberTodoType.RESHIP_PENDING, ClaimTab.RESHIP.getStatuses(), userIds);
        queries.count(todos, MemberTodoType.PRODUCT_INQUIRY_UNANSWERED, "i.user.id", "i.id", null,
                "FROM ProductInquiry i WHERE " + WAITING
                        + " AND i.exposureStatus <> showroomz.domain.inquiry.type.InquiryExposureStatus.DELETED", userIds, Map.of(), null);
        return todos.collect();
    }

    private void claims(AdminMemberTodos.Collector todos, MemberTodoType type, Collection<ClaimStatus> statuses,
                        Collection<Long> userIds) {
        queries.count(todos, type, "c.userId", "c.id", null, "FROM OrderClaim c WHERE c.status IN :statuses" + NOT_HELD_BY_DISPUTE, userIds,
                Map.of("statuses", statuses), null);
    }
}
