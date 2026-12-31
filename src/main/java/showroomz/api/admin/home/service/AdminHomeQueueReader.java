package showroomz.api.admin.home.service;

import showroomz.domain.common.AdminDuePolicy;
import java.time.ZoneId;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.contract.service.AdminContractQueryService;
import showroomz.api.admin.groupbuy.service.AdminGroupBuyQueryService;
import showroomz.api.admin.home.dto.AdminHomeDto;
import showroomz.api.admin.home.type.TodoUrgency;
import showroomz.api.admin.post.service.AdminPostQueryService;
import showroomz.api.admin.settlement.service.AdminSettlementTodoReader;
import showroomz.api.admin.transaction.service.AdminClaimTodoReader;
import showroomz.api.admin.transaction.service.AdminOrderTodoReader;
import showroomz.api.admin.transaction.service.AdminRefundTodoReader;
import showroomz.domain.contract.type.AdminContractQueue;
import showroomz.domain.groupbuy.type.AdminGroupBuyQueue;
import showroomz.domain.groupbuy.type.ChangeRequestType;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.inquiry.support.OneToOneInquiryNumber;
import showroomz.domain.metrics.repository.AdminOperationsQueryRepository;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.global.config.properties.AdminProperties;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 어드민 운영 큐(1017 설계서 6-1) — 홈 할 일과 사이드바 배지가 <b>같은 큐 계산</b>을 쓴다(「할 일 합계 = 사이드바 배지 합」).
 * 큐 건수는 각 모듈 요약(환불 · 예외 · 계약 · 공구 · 문의 · 변경 요청 · 게시물 · 정산 증빙)과 같은 값이고, 여기서는 건수를 급한 정도별 행으로
 * 나누기만 한다 — 실패 · 기한 초과 · 집행 대기 · 기한 임박은 건별 행, 나머지는 큐별 대기 행 하나.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminHomeQueueReader {

    /** 건별 행 상한 — 넘치면 같은 급한 정도의 「외 N건」 행으로 접는다. */
    static final int ROW_LIMIT = 20;
    static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM.dd");
    private static final String VERIFY_DETAIL = "사업자 인플루언서가 올린 파일";
    /** 대기 행 보조줄의 갈래 순서. */
    private static final List<String> GROUP_ORDER = List.of("브랜드", "인플루언서", "신고 접수", "이의 신청 심사");
    private static final Comparator<Dated> BY_DUE = Comparator.comparing(Dated::dueAt);

    static final String ONBOARDING = "ONBOARDING";
    static final String MEMBERS = "MEMBERS";
    static final String CONTRACTS = "CONTRACTS";
    static final String GROUP_BUYS = "GROUP_BUYS";
    static final String TRANSACTIONS = "TRANSACTIONS";
    static final String SETTLEMENTS = "SETTLEMENTS";
    static final String CS = "CS";
    static final String POSTS = "POSTS";
    static final String PRODUCTS = "PRODUCTS";
    private static final String SETTLEMENT_TODO = "/settlements?view=TODO";

    private final AdminRefundTodoReader refundTodoReader;
    private final AdminOrderTodoReader orderTodoReader;
    private final AdminClaimTodoReader claimTodoReader;
    private final AdminContractQueryService contractQueryService;
    private final AdminGroupBuyQueryService groupBuyQueryService;
    private final AdminPostQueryService postQueryService;
    private final AdminSettlementTodoReader settlementTodoReader;
    private final OneToOneInquiryRepository inquiryRepository;
    private final AdminOperationsQueryRepository opsRepository;
    private final BusinessCalendar businessCalendar;
    private final AdminProperties adminProperties;
    private final AdminDuePolicy duePolicy;

    public Snapshot read(LocalDateTime now) {
        List<Queue> queues = new ArrayList<>();
        // 환불 관리 「처리할 일」과 같은 판정(68 계획 · AH-30) — 세 줄의 합 = 왼쪽 메뉴 숫자
        Map<AdminRefundTodoReader.Kind, List<OrderRefundTask>> refunds = refundTodoReader.todos().stream()
                .collect(Collectors.groupingBy(AdminRefundTodoReader.Row::kind,
                        Collectors.mapping(AdminRefundTodoReader.Row::task, Collectors.toList())));
        // 정산 관리 「처리할 일」과 같은 집합(68 계획 · AI-24)
        List<AdminSettlementTodoReader.Row> settlementTodos = settlementTodoReader.read(now);
        Map<AdminGroupBuyQueue, Long> groupBuyQueues = groupBuyQueryService.getSummary().queues();

        queues.add(failedRefunds(refunds.getOrDefault(AdminRefundTodoReader.Kind.RETRY, List.of()), now));
        queues.add(failedPayouts(settlementTodos.stream().filter(todo -> todo.kind().isPayoutFailure()).toList(), now));
        queues.add(inquiries(now));
        queues.add(transferRefunds(refunds.getOrDefault(AdminRefundTodoReader.Kind.TRANSFER, List.of()), now));
        queues.add(operatorRefunds(refunds.getOrDefault(AdminRefundTodoReader.Kind.EXECUTE, List.of()), now));
        queues.addAll(contracts(now));
        queues.add(groupBuyQueue("OPEN_REVIEW", "오픈 승인 검토", opsRepository.findOpenReviews(), "/group-buys?queue=OPEN_REVIEW", now));
        queues.add(groupBuyQueue("SUSPEND_REQUEST", "중단 요청 검토",
                opsRepository.findPendingGroupBuyChangeRequests(ChangeRequestType.SUSPEND), "/group-buys?queue=SUSPEND_REQUEST", now));
        queues.add(groupBuyQueue("EARLY_CLOSE_REQUEST", "조기 마감 요청 검토",
                opsRepository.findPendingGroupBuyChangeRequests(ChangeRequestType.EARLY_CLOSE),
                "/group-buys?queue=EARLY_CLOSE_REQUEST", now));
        queues.add(groupBuyQueue("POST_FIX_REVIEW", "게시물 수정 확인", opsRepository.findHiddenPostFixes(),
                "/group-buys?queue=POST_FIX_REVIEW", now));
        long appealReviews = groupBuyQueues.getOrDefault(AdminGroupBuyQueue.APPEAL_REVIEW, 0L);
        queues.add(waiting("APPEAL_REVIEW", GROUP_BUYS, "소명 검토", null, appealReviews,
                appealReviews == 0 ? null : opsRepository.oldestAppealReview(now),
                "/group-buys?queue=APPEAL_REVIEW", now));
        queues.addAll(onboarding(now));
        queues.add(changeRequests(now));
        queues.add(withdrawals(now));
        queues.add(productReviews(now));
        queues.addAll(settlementQueues(settlementTodos.stream()
                .collect(Collectors.groupingBy(AdminSettlementTodoReader.Row::kind)), now));
        List<AdminOrderTodoReader.Row> orderTodos = orderTodoReader.read(now);
        // 처리 지연의 지난 날은 영업일로 센다(1226 AI-13). 예외 관리 화면은 없앴다(68 계획 · AH-18) — 주문 처리 지연은 주문 「처리할 일」,
        // 교환 검수 기한 지남은 반품·교환 「처리할 일」과 같은 집합이고, 운영자가 누를 것이 없는 배송 이상은 할 일 · 메뉴 숫자에서 뺀다.
        queues.add(waiting("ORDER_PROCESSING_DELAY", TRANSACTIONS, "주문 처리 지연 확인",
                orderTodoDetail(orderTodos), orderTodos.size(),
                orderTodos.isEmpty() ? null : businessAgeText(orderTodos.getFirst().dueAt(), now), "/orders?view=TODO"));
        List<AdminClaimTodoReader.Row> claimTodos = claimTodoReader.read(now);
        List<AdminClaimTodoReader.Row> unanswered = claimTodos.stream()
                .filter(row -> row.kind() == AdminClaimTodoReader.Kind.EXCHANGE_UNANSWERED).toList();
        queues.add(waiting("EXCHANGE_INSPECTION_OVERDUE", TRANSACTIONS, "교환 검수 기한 지남 확인", null, unanswered.size(),
                unanswered.isEmpty() ? null : businessAgeText(unanswered.getFirst().dueAt(), now), "/claims?view=TODO"));
        queues.add(withdrawnInspections(claimTodos, now));
        queues.add(disputes(claimTodos, now));
        queues.add(posts(now));
        queues.add(productInquiryDeletes(now));
        return new Snapshot(queues);
    }

    // ------------------------------------------------------------------ 대기 행 보조줄(55 계획서 A3 · 00-home rev.4)

    /** 1건이면 「CLW-0003 · 2,094원」, 여러 건이면 「N건 · 합계 X원」. */
    private static String clawbackDetail(List<AdminSettlementTodoReader.Row> rows) {
        if (rows.isEmpty()) {
            return null;
        }
        String amount = won(rows.stream().mapToLong(AdminSettlementTodoReader.Row::amount).sum());
        return rows.size() == 1 ? rows.getFirst().clawback().getClawbackNumber() + " · " + amount
                : rows.size() + "건 · 합계 " + amount;
    }

    /** 종류별 건수 — 0이 아닌 것만, 많은 순(같으면 종류 순). 「발송 기한 지남 2 · 취소 요청 미응답 1」. */
    private static String orderTodoDetail(List<AdminOrderTodoReader.Row> rows) {
        Map<AdminOrderTodoReader.Kind, Long> counts = rows.stream().collect(Collectors.groupingBy(
                AdminOrderTodoReader.Row::kind, java.util.TreeMap::new, Collectors.counting()));
        String detail = counts.entrySet().stream()
                .sorted(Map.Entry.<AdminOrderTodoReader.Kind, Long>comparingByValue().reversed())
                .map(entry -> entry.getKey().getLabel() + " " + entry.getValue()).collect(Collectors.joining(" · "));
        return detail.isEmpty() ? null : detail;
    }

    // ------------------------------------------------------------------ 건별 — 실패 · 집행 대기

    private Queue failedRefunds(List<OrderRefundTask> tasks, LocalDateTime now) {
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        for (OrderRefundTask task : firstRows(tasks)) {
            LocalDateTime failedAt = task.getFailedAt() != null ? task.getFailedAt() : task.getModifiedAt();
            // 배지는 큐별로 — 「환불 실패」 · 「지급 실패」(58 계획 5-34)
            rows.add(row(TodoUrgency.FAILED, "환불 실패", "REFUND_FAILED",
                    "환불 재시도 · " + task.getOrder().getOrderNumber(),
                    join(task.getLastError(), won(task.getRefundAmount())), TRANSACTIONS, ageText(failedAt, now), null,
                    new AdminHomeDto.Target("REFUND", task.getId(), null), 1));
        }
        return itemized("REFUND_FAILED", TRANSACTIONS, tasks.size(), rows, TodoUrgency.FAILED, "환불 재시도", "/refunds?view=TODO");
    }

    /** 지급 실패 — 정산마다 한 줄, 건수는 실패한 몫의 수(「처리할 일」과 같다). 다시 보내기와 지급 완료 처리를 함께 센다. */
    private Queue failedPayouts(List<AdminSettlementTodoReader.Row> todos, LocalDateTime now) {
        Map<Long, List<AdminSettlementTodoReader.Row>> bySettlement = todos.stream().collect(Collectors.groupingBy(
                todo -> todo.settlement().getId(), java.util.LinkedHashMap::new, Collectors.toList()));
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        for (List<AdminSettlementTodoReader.Row> group : bySettlement.values().stream().limit(ROW_LIMIT).toList()) {
            AdminSettlementTodoReader.Row first = group.getFirst();
            boolean overdue = AdminDuePolicy.isOverdue(first.dueAt(), now);
            rows.add(row(TodoUrgency.FAILED, "지급 실패", "PAYOUT_FAILED", "지급 실패 · " + first.settlement().getSettlementNumber(),
                    payoutFailureDetail(group.stream().map(AdminSettlementTodoReader.Row::payout).toList()), SETTLEMENTS,
                    ageText(first.payout().getFailedAt(), now), null,
                    new AdminHomeDto.Target("SETTLEMENT", first.settlement().getId(), null), group.size(), first.dueAt(), overdue));
        }
        return itemized("PAYOUT_FAILED", SETTLEMENTS, todos.size(), rows, TodoUrgency.FAILED, "지급 실패", SETTLEMENT_TODO);
    }

    /**
     * 지급 실패 보조줄(1017 설계서 6-1 「수취자 · 금액」 · 56 E2) — 「인플루언서 몫 259,930원 반환 · 예금주 불일치」. 실패 행이 여럿이면 몫을
     * 잇고(실패가 오래된 순), 사유는 첫 실패 행(정산 상세 레일 {@code failedPayout}과 같은 행)의 것이다.
     */
    private static String payoutFailureDetail(List<SettlementPayout> payouts) {
        List<SettlementPayout> ordered = payouts.stream()
                .sorted(Comparator.comparing(SettlementPayout::getFailedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(SettlementPayout::getId))
                .toList();
        String shares = ordered.stream().map(p -> p.getPayee().getLabel() + " 몫 " + won(p.getAmount()))
                .collect(Collectors.joining(" · "));
        return join(shares + " 반환", ordered.getFirst().getFailReason());
    }

    /** 할 일 목록의 앞줄 — 기한이 가까운 것부터 읽어 온 순서 그대로. */
    private static List<OrderRefundTask> firstRows(List<OrderRefundTask> tasks) {
        return tasks.subList(0, Math.min(ROW_LIMIT, tasks.size()));
    }

    private Queue operatorRefunds(List<OrderRefundTask> tasks, LocalDateTime now) {
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        for (OrderRefundTask task : firstRows(tasks)) {
            // 보조줄(56 E2) — 「구매확정 후 하자 · 27,200원」. 사유는 편입 때 고른 운영자 사유 라벨.
            rows.add(row(TodoUrgency.EXECUTION_PENDING, "집행 대기", "REFUND_EXECUTION",
                    "환불 대기 · " + task.getOrder().getOrderNumber(),
                    join(task.getReasonCode() == null ? null : task.getReasonCode().getLabel(), won(task.getRefundAmount())),
                    TRANSACTIONS, waitText(task.getCreatedAt(), now), null,
                    new AdminHomeDto.Target("REFUND", task.getId(), null), 1));
        }
        return itemized("REFUND_EXECUTION", TRANSACTIONS, tasks.size(), rows, TodoUrgency.EXECUTION_PENDING, "환불 대기",
                "/refunds?view=TODO");
    }

    /** 송금(1021 설계서 4-5 · 16절) — 고정 배송비(1226) 전에 결제한 주문에서만 생긴다. 새로 생기지 않아 남은 건을 다 보내면 저절로
     * 사라지지만, 큐를 지우면 남은 건을 처리할 곳이 없어져 0건이 될 때까지 둔다. 운영자가 계좌로 보낸 뒤 [송금 완료 기록]. */
    private Queue transferRefunds(List<OrderRefundTask> tasks, LocalDateTime now) {
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        for (OrderRefundTask task : firstRows(tasks)) {
            rows.add(row(TodoUrgency.EXECUTION_PENDING, "송금 대기", "REFUND_TRANSFER",
                    "운임 환급 송금 · " + task.getOrder().getOrderNumber(), won(task.getRefundAmount()),
                    TRANSACTIONS, waitText(task.getCreatedAt(), now), null,
                    new AdminHomeDto.Target("REFUND", task.getId(), null), 1));
        }
        return itemized("REFUND_TRANSFER", TRANSACTIONS, tasks.size(), rows, TodoUrgency.EXECUTION_PENDING, "운임 환급 송금",
                "/refunds?view=TODO");
    }

    // ------------------------------------------------------------------ 기한 있는 큐 — 기한 초과 · 임박은 건별, 나머지는 대기 1행

    /** 1:1 문의 — 영업일 24시간(정지 소명은 3영업일). 반려 이의는 거래 관리에서만 센다(1226 AF-5). */
    private Queue inquiries(LocalDateTime now) {
        // 보조줄(56 E2) — 「INQ-20261015-031 · 본문 앞부분」. 번호 규칙은 1:1 문의 관리와 같은 한 곳이고, 올라가는 행만 번호를 센다.
        List<Dated> items = opsRepository.findWaitingInquiries().stream().map(inquiry -> new Dated(inquiry.getId(),
                "1:1 문의 답변 · " + (inquiry.getType() == null ? "기타" : inquiry.getType().getDescription()),
                () -> join(OneToOneInquiryNumber.of(inquiry, inquiryRepository), snippet(inquiry.getContent())),
                duePolicy.inquiryDueAt(inquiry), inquiry.getCreatedAt(), "INQUIRY", null)).toList();
        return deadlined("INQUIRY", CS, "1:1 문의 답변", items, "/inquiries?status=WAITING", now);
    }

    /** 공구 관리의 기한 있는 큐 — 접수 + 3영업일. 기한은 공구 상세의 마감과 같다. */
    private Queue groupBuyQueue(String key, String label, List<Object[]> source, String filter, LocalDateTime now) {
        List<Dated> items = source.stream().map(row -> {
            LocalDateTime receivedAt = row[2] == null ? now : (LocalDateTime) row[2];
            return new Dated((Long) row[0], label + " · " + row[1], () -> pair((String) row[3], (String) row[4]),
                    duePolicy.reviewDueAt(receivedAt), receivedAt, "GROUP_BUY", null);
        }).toList();
        return deadlined(key, GROUP_BUYS, label, items, filter, now);
    }

    /** 입점 심사 — 신청 + 3영업일. */
    private List<Queue> onboarding(LocalDateTime now) {
        List<Dated> brand = opsRepository.findPendingSellerApplications().stream().map(row -> {
            LocalDateTime createdAt = (LocalDateTime) row[2];
            return new Dated((Long) row[0], "브랜드 입점 심사 · " + row[1], () -> documentDetail(row[3], row[4], row[5]),
                    duePolicy.reviewDueAt(createdAt), createdAt, "SELLER_APPLICATION", null);
        }).toList();
        // 인플루언서 입점 심사의 건별 행 보조줄은 없다 — 시안에 인플루언서 D-1 행이 없다(56 E2).
        List<Dated> creator = opsRepository.findPendingCreatorApplications().stream().map(row -> {
            LocalDateTime createdAt = (LocalDateTime) row[2];
            return new Dated((Long) row[0], "인플루언서 입점 심사 · " + row[1], () -> null, duePolicy.reviewDueAt(createdAt),
                    createdAt, "CREATOR_APPLICATION", null);
        }).toList();
        return List.of(
                deadlined("BRAND_APPLICATION", ONBOARDING, "브랜드 입점 심사", brand, "/sellers/applications?status=PENDING", now),
                deadlined("CREATOR_APPLICATION", ONBOARDING, "인플루언서 입점 심사", creator,
                        "/creator/applications?status=PENDING", now));
    }

    private Queue changeRequests(LocalDateTime now) {
        List<Dated> items = opsRepository.findPendingChangeRequests().stream().map(row -> {
            boolean brand = row[3] != null;
            LocalDateTime requestedAt = (LocalDateTime) row[2];
            return new Dated((Long) row[0], "변경 요청 검토 · " + (brand ? row[3] : row[4]), () -> (String) row[1],
                    duePolicy.reviewDueAt(requestedAt), requestedAt, "CHANGE_REQUEST", brand ? "브랜드" : "인플루언서");
        }).toList();
        return deadlined("CHANGE_REQUEST", ONBOARDING, "변경 요청 검토", items, "/change-requests?status=PENDING", now);
    }

    /** 탈퇴 승인 — 행의 이동 대상은 회원 상세다. */
    private Queue withdrawals(LocalDateTime now) {
        List<Dated> items = new ArrayList<>();
        opsRepository.findPendingBrandWithdrawals().forEach(row -> items.add(withdrawal(row, "브랜드", "BRAND")));
        opsRepository.findPendingCreatorWithdrawals().forEach(row -> items.add(withdrawal(row, "인플루언서", "CREATOR")));
        return deadlined("WITHDRAWAL", MEMBERS, "탈퇴 승인 검토", items, "/members/withdrawals", now);
    }

    private Dated withdrawal(Object[] row, String memberLabel, String targetType) {
        LocalDateTime requestedAt = (LocalDateTime) row[2];
        return new Dated((Long) row[0], "탈퇴 승인 검토 · " + row[1], () -> memberLabel, duePolicy.reviewDueAt(requestedAt),
                requestedAt, targetType, memberLabel);
    }

    /** 상품 재검토 — 브랜드가 마지막으로 고친 날 + 7일(1226 AG-2). */
    private Queue productReviews(LocalDateTime now) {
        List<Dated> items = opsRepository.findProductReviews().stream().map(row -> {
            Instant editedAt = (Instant) row[3];
            return new Dated((Long) row[0], "상품 재검토 · " + row[1], () -> (String) row[2], duePolicy.productReviewDueAt(editedAt),
                    editedAt == null ? null : LocalDateTime.ofInstant(editedAt, ZoneId.systemDefault()), "PRODUCT", null);
        }).toList();
        return deadlined("PRODUCT_REVIEW", PRODUCTS, "상품 재검토", items, "/products?displayStatus=PENDING_REVIEW", now);
    }

    /** 반려 이의 · 배송비 이의 — 접수 + 3영업일. 대기 행이 1건이면 보조줄에 접수번호. */
    private Queue disputes(List<AdminClaimTodoReader.Row> todos, LocalDateTime now) {
        List<Dated> items = todos.stream().filter(row -> row.kind().isDispute()).map(row -> new Dated(row.claim().getId(),
                "반려 이의 확인 · " + row.claim().claimNumber(), () -> null, row.dueAt(),
                row.claim().getDisputedAt(), "CLAIM", null)).toList();
        return deadlined("CLAIM_DISPUTE", TRANSACTIONS, "반려 이의 확인", items, "/claims?dispute=OPEN", now,
                waiting -> waiting.size() == 1 ? claimNumberOf(waiting.getFirst()) : null);
    }

    /** 탈퇴 브랜드 검수(68 계획 · AH-8 · AH-28) — 돌려받은 날 + 2영업일. 판정할 브랜드가 없어 운영자가 한다. */
    private Queue withdrawnInspections(List<AdminClaimTodoReader.Row> todos, LocalDateTime now) {
        List<Dated> items = todos.stream().filter(row -> row.kind() == AdminClaimTodoReader.Kind.WITHDRAWN_INSPECTION)
                .map(row -> new Dated(row.claim().getId(), "탈퇴 브랜드 검수 · " + row.claim().claimNumber(),
                        () -> row.claim().getDeliveryGroup().getMarketName(), row.dueAt(), row.claim().getStageEnteredAt(),
                        "CLAIM", null)).toList();
        return deadlined("WITHDRAWN_BRAND_INSPECTION", TRANSACTIONS, "탈퇴 브랜드 검수", items, "/claims?view=TODO", now);
    }

    private static String claimNumberOf(Dated item) {
        return item.title().substring(item.title().lastIndexOf(" · ") + 3);
    }

    private Queue posts(LocalDateTime now) {
        List<AdminPostQueryService.ActionItem> source = postQueryService.actionRequiredItems();
        Map<Long, String> showrooms = opsRepository.findPostShowroomNames(
                source.stream().map(AdminPostQueryService.ActionItem::postId).toList());
        List<Dated> items = source.stream().map(item -> {
            String kind = item.appeal() ? "이의 신청 심사" : "신고 접수";
            return new Dated(item.postId(), "신고 게시물 검토 · " + showrooms.getOrDefault(item.postId(), "게시물 " + item.postId()),
                    () -> kind, item.dueAt(), item.receivedAt(), "POST", kind);
        }).toList();
        return deadlined("POST_REPORT", POSTS, "신고 게시물 검토", items, "/posts?tab=TODO", now);
    }

    /** 상품 문의 삭제 요청 — 1226 결정 5-02 로 다시 할 일이다(58 계획 5-33 을 뒤집는다). */
    private Queue productInquiryDeletes(LocalDateTime now) {
        List<Dated> items = opsRepository.findProductInquiryDeleteRequests().stream().map(row -> {
            LocalDateTime requestedAt = (LocalDateTime) row[2];
            return new Dated((Long) row[0], "상품 문의 삭제 요청 검토 · " + row[1], () -> null, duePolicy.reviewDueAt(requestedAt),
                    requestedAt, "PRODUCT_INQUIRY", null);
        }).toList();
        return deadlined("PRODUCT_INQUIRY_DELETE", CS, "상품 문의 삭제 요청 검토", items,
                "/product-inquiries?exposureStatus=DELETE_REQUESTED", now);
    }

    /** 정산 할 일 — 지급 실패 말고 나머지(68 계획 · AI-12 이름). 건수의 합은 정산 관리 왼쪽 메뉴 숫자와 같다. */
    private List<Queue> settlementQueues(Map<AdminSettlementTodoReader.Kind, List<AdminSettlementTodoReader.Row>> todos,
                                         LocalDateTime now) {
        List<Dated> verify = dated(todos, AdminSettlementTodoReader.Kind.TAX_INVOICE_VERIFY, row -> VERIFY_DETAIL,
                row -> row.settlement().getSettlementNumber());
        List<AdminSettlementTodoReader.Row> claimRows = todos.getOrDefault(AdminSettlementTodoReader.Kind.CLAWBACK_CLAIM, List.of());
        List<Dated> claims = dated(todos, AdminSettlementTodoReader.Kind.CLAWBACK_CLAIM, row -> won(row.amount()),
                row -> row.clawback().getClawbackNumber());
        List<AdminSettlementTodoReader.Row> deposits = todos.getOrDefault(AdminSettlementTodoReader.Kind.CLAWBACK_DEPOSIT, List.of());
        List<AdminSettlementTodoReader.Row> receipts = todos.getOrDefault(AdminSettlementTodoReader.Kind.CASH_RECEIPT_REQUEST, List.of());
        return List.of(invoiceIssue("TAX_INVOICE_ISSUE", "수수료 세금계산서 등록",
                        todos.getOrDefault(AdminSettlementTodoReader.Kind.FEE_INVOICE_ISSUE, List.of()), now),
                invoiceIssue("CREDIT_INVOICE_ISSUE", "수정세금계산서 등록",
                        todos.getOrDefault(AdminSettlementTodoReader.Kind.CREDIT_INVOICE_ISSUE, List.of()), now),
                deadlined("TAX_INVOICE_VERIFY", SETTLEMENTS, "세금계산서 확인", verify, SETTLEMENT_TODO, now, waiting -> VERIFY_DETAIL),
                deadlined("CLAWBACK_UNRECOVERABLE", SETTLEMENTS, "반환 청구", claims, SETTLEMENT_TODO, now,
                        waiting -> clawbackDetail(claimRows.stream().filter(row -> waiting.stream()
                                .anyMatch(item -> item.title().endsWith(row.clawback().getClawbackNumber()))).toList())),
                waiting("CLAWBACK_DEPOSIT", SETTLEMENTS, "입금 확인", clawbackDetail(deposits), deposits.size(), oldest(deposits),
                        SETTLEMENT_TODO, now),
                // 기한은 인플루언서의 제출 기한이라 급한 일로 세지 않는다(AI-26).
                waiting("CASH_RECEIPT_REQUEST", SETTLEMENTS, "현금영수증 요청", receiptDetail(receipts), receipts.size(),
                        oldest(receipts), SETTLEMENT_TODO, now));
    }

    private static List<Dated> dated(Map<AdminSettlementTodoReader.Kind, List<AdminSettlementTodoReader.Row>> todos,
                                     AdminSettlementTodoReader.Kind kind, Function<AdminSettlementTodoReader.Row, String> detail,
                                     Function<AdminSettlementTodoReader.Row, String> number) {
        return todos.getOrDefault(kind, List.of()).stream().map(row -> new Dated(row.settlement().getId(),
                kind.getLabel() + " · " + number.apply(row), () -> detail.apply(row), row.dueAt(), row.enteredAt(),
                "SETTLEMENT", null)).toList();
    }

    private static LocalDateTime oldest(List<AdminSettlementTodoReader.Row> rows) {
        return rows.stream().map(AdminSettlementTodoReader.Row::enteredAt).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
    }

    /** 1건이면 「STL-2609-001 · 하린 뷰티랩」, 여러 건이면 「인플루언서 N명」. */
    private static String receiptDetail(List<AdminSettlementTodoReader.Row> rows) {
        if (rows.isEmpty()) {
            return null;
        }
        if (rows.size() == 1) {
            Settlement settlement = rows.getFirst().settlement();
            return settlement.getSettlementNumber() + " · " + settlement.getCreator().getShowroomName();
        }
        return "인플루언서 " + rows.stream().map(row -> row.settlement().getCreatorId()).distinct().count() + "명";
    }

    /** 세금계산서 등록(브랜드 · 발행 전) — 마감 5영업일 전부터 건별 행으로 올리고(시안 ②) 나머지는 대기 1행이다. */
    private Queue invoiceIssue(String key, String label, List<AdminSettlementTodoReader.Row> todos, LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        LocalDate dueSoonLimit = businessCalendar.addBusinessDays(today, adminProperties.getTaxInvoiceDueSoonBusinessDays());
        List<AdminSettlementTodoReader.Row> urgent = todos.stream()
                .filter(todo -> todo.dueAt() != null && !KstDates.toKstDate(todo.dueAt()).isAfter(dueSoonLimit)).toList();
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        for (AdminSettlementTodoReader.Row todo : urgent.stream().limit(ROW_LIMIT).toList()) {
            boolean overdue = AdminDuePolicy.isOverdue(todo.dueAt(), now);
            rows.add(row(overdue ? TodoUrgency.OVERDUE : TodoUrgency.DUE_SOON, overdue ? "기한 초과" : "기한 임박", key,
                    label + " · " + todo.settlement().getSettlementNumber(), todo.document().getType().getLabel(), SETTLEMENTS,
                    ageText(todo.enteredAt(), now), "마감 " + todo.document().getDueDate().format(MONTH_DAY),
                    new AdminHomeDto.Target("SETTLEMENT", todo.settlement().getId(), null), 1, todo.dueAt(), overdue));
        }
        long urgentRest = urgent.size() - rows.size();
        if (urgentRest > 0) {
            rows.add(row(TodoUrgency.DUE_SOON, "기한 임박", key, label + " 기한 임박 외 " + urgentRest + "건",
                    null, SETTLEMENTS, null, null, new AdminHomeDto.Target("QUEUE", null, SETTLEMENT_TODO), urgentRest));
        }
        List<AdminSettlementTodoReader.Row> rest = todos.stream().filter(todo -> !urgent.contains(todo)).toList();
        if (!rest.isEmpty()) {
            rows.add(row(TodoUrgency.WAITING, "대기", key, label, issueDetail(rest), SETTLEMENTS, ageText(oldest(rest), now), null,
                    new AdminHomeDto.Target("QUEUE", null, SETTLEMENT_TODO), rest.size()));
        }
        return new Queue(key, SETTLEMENTS, todos.size(), rows);
    }

    /**
     * 발행 대기 행 보조줄(55 계획서 A3) — 「브랜드 3곳 · 홈택스 수동 · 11.10 마감」. 이 행이 대표하는 문서(기한 임박으로 올라간 건 제외)의
     * 브랜드 수와 가장 빠른 마감이다. 마감이 없으면 마감 문구를 뺀다.
     */
    private static String issueDetail(List<AdminSettlementTodoReader.Row> todos) {
        long brands = todos.stream().map(todo -> todo.settlement().getMarketId()).distinct().count();
        LocalDate due = todos.stream().map(todo -> todo.document().getDueDate()).filter(Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        return join("브랜드 " + brands + "곳 · 홈택스 수동", due == null ? null : due.format(MONTH_DAY) + " 마감");
    }

    private Queue deadlined(String key, String menu, String label, List<Dated> items, String filter, LocalDateTime now) {
        return deadlined(key, menu, label, items, filter, now, AdminHomeQueueReader::groupDetail);
    }

    /**
     * 마감 있는 건 — 지났으면 기한 초과, 마감일이 다음 영업일 이내면 기한 임박(D-1 · 오늘 마감)으로 건별 행을 올리고, 나머지는 대기 1행이다.
     *
     * @param waitingDetail 대기 행 보조줄 — 대기 행이 대표하는 건들로 만든다. 위로 올라간 건이 있으면 그 안내를 뒤에 잇는다
     */
    private Queue deadlined(String key, String menu, String label, List<Dated> items, String filter, LocalDateTime now,
                            Function<List<Dated>, String> waitingDetail) {
        LocalDate today = KstDates.today(now);
        LocalDate nextBusinessDay = businessCalendar.addBusinessDays(today, 1);
        List<Dated> overdue = new ArrayList<>();
        List<Dated> dueSoon = new ArrayList<>();
        List<Dated> waiting = new ArrayList<>();
        for (Dated item : items) {
            if (AdminDuePolicy.isOverdue(item.dueAt(), now)) {
                overdue.add(item);
            } else if (item.dueAt() != null && !KstDates.toKstDate(item.dueAt()).isAfter(nextBusinessDay)) {
                dueSoon.add(item);
            } else {
                waiting.add(item);
            }
        }
        overdue.sort(BY_DUE);
        dueSoon.sort(BY_DUE);
        List<AdminHomeDto.TodoRow> rows = new ArrayList<>();
        addItemized(rows, overdue, TodoUrgency.OVERDUE, key, menu, label, filter, today, now);
        addItemized(rows, dueSoon, TodoUrgency.DUE_SOON, key, menu, label, filter, today, now);
        if (!waiting.isEmpty()) {
            LocalDateTime oldest = waiting.stream().map(Dated::enteredAt).filter(Objects::nonNull)
                    .min(Comparator.naturalOrder()).orElse(null);
            LocalDateTime nearestDue = waiting.stream().map(Dated::dueAt).filter(Objects::nonNull)
                    .min(Comparator.naturalOrder()).orElse(null);
            rows.add(row(TodoUrgency.WAITING, "대기", key, label,
                    join(waitingDetail.apply(waiting), aboveDetail(overdue.size(), dueSoon.size())), menu, ageText(oldest, now),
                    null, new AdminHomeDto.Target("QUEUE", null, filter), waiting.size(), nearestDue, false));
        }
        return new Queue(key, menu, items.size(), rows);
    }

    /** 급한 건을 한 줄씩 — 같은 큐의 건별 행이 상한을 넘으면 같은 급한 정도의 「외 N건」으로 접는다. */
    private static void addItemized(List<AdminHomeDto.TodoRow> rows, List<Dated> items, TodoUrgency urgency, String key,
                                    String menu, String label, String filter, LocalDate today, LocalDateTime now) {
        boolean overdue = urgency == TodoUrgency.OVERDUE;
        List<Dated> listed = items.subList(0, Math.min(items.size(), Math.max(0, ROW_LIMIT - rows.size())));
        for (Dated item : listed) {
            String badge = overdue ? "기한 초과" : KstDates.toKstDate(item.dueAt()).equals(today) ? "오늘 마감" : "D-1";
            rows.add(row(urgency, badge, key, item.title(), item.detail().get(), menu, ageText(item.enteredAt(), now),
                    "마감 " + KstDates.toKst(item.dueAt()).format(MONTH_DAY),
                    new AdminHomeDto.Target(item.targetType(), item.id(), null), 1, item.dueAt(), overdue));
        }
        int folded = items.size() - listed.size();
        if (folded > 0) {
            rows.add(row(urgency, urgency.getLabel(), key, label + " " + urgency.getLabel() + " 외 " + folded + "건", null, menu, null,
                    null, new AdminHomeDto.Target("QUEUE", null, filter), folded, items.get(listed.size()).dueAt(), overdue));
        }
    }

    /** 「브랜드 2 · 인플루언서 1」 · 「신고 접수 2 · 이의 신청 심사 1」 — 갈래가 없는 큐는 null, 0인 쪽은 빠진다. */
    private static String groupDetail(List<Dated> items) {
        Map<String, Long> counts = items.stream().filter(item -> item.group() != null)
                .collect(Collectors.groupingBy(Dated::group, java.util.TreeMap::new, Collectors.counting()));
        List<String> parts = GROUP_ORDER.stream().filter(counts::containsKey).map(g -> g + " " + counts.get(g)).toList();
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }

    /**
     * 대기 행 보조줄(55 계획서 A3) — 같은 큐의 건별 행이 위에 올라가 있으면 「기한 초과 1건 · 기한 임박 1건은 위에」. 시안 「D-1 1건은 위
     * 기한 임박에」를 일반화했다 — 기한 임박에는 오늘 마감도 들어 「D-1」로 못 박지 않는다.
     */
    private static String aboveDetail(long overdue, long dueSoon) {
        List<String> parts = new ArrayList<>();
        if (overdue > 0) {
            parts.add("기한 초과 " + overdue + "건");
        }
        if (dueSoon > 0) {
            parts.add("기한 임박 " + dueSoon + "건");
        }
        return parts.isEmpty() ? null : String.join(" · ", parts) + "은 위에";
    }

    /** 오픈 승인 건별 행 보조줄(56 E2) — 「글로우랩 × 하린 뷰티랩」(오늘 일정의 공구 표기와 같다). 비어 있는 쪽은 뺀다. */
    private static String pair(String marketName, String showroomName) {
        String pair = java.util.stream.Stream.of(marketName, showroomName).filter(s -> s != null && !s.isBlank())
                .collect(Collectors.joining(" × "));
        return pair.isEmpty() ? null : pair;
    }

    /**
     * 브랜드 입점 심사 건별 행 보조줄(56 E2) — 「서류 3종」. 신청에 첨부된 서류(사업자등록증 · 통신판매업 신고증 · 통장 사본) 수이고, 하나도
     * 없으면 null.
     */
    private static String documentDetail(Object... urls) {
        long attached = java.util.Arrays.stream(urls).filter(u -> u instanceof String s && !s.isBlank()).count();
        return attached == 0 ? null : "서류 " + attached + "종";
    }

    // ------------------------------------------------------------------ 대기 큐 — 큐별 1행

    /**
     * 계약 조치 큐(1226 AG-16) — 검토 · 서명 확인 · 해지 요청은 기한이 있고, 공구 생성은 기한이 없다. 네 큐의 합이 사이드바 「계약 관리」 숫자
     * (계약 요약 {@code actionRequiredCount})다. 재발송 요청은 소통 스레드에서 끝나 넣지 않는다(rev.8 ② · 58 계획 5-33).
     */
    private List<Queue> contracts(LocalDateTime now) {
        long conclusion = contractQueryService.summary().queues().getOrDefault(AdminContractQueue.CONCLUSION, 0L);
        return List.of(
                contractQueue(AdminContractQueue.REVIEW, "계약 검토", "브랜드 제출 · 승인 또는 반려", now),
                contractQueue(AdminContractQueue.SIGNATURE, "계약 서명 확인", "서명 기한 하루 전 · 서명 저장 필요", now),
                waiting("CONTRACT_CONCLUSION", CONTRACTS, "공구 생성", "양측 서명 완료 · PDF 업로드", conclusion,
                        conclusion == 0 ? null : contractQueryService.oldestInQueue(AdminContractQueue.CONCLUSION, now),
                        "/contracts?queue=CONCLUSION", now),
                contractQueue(AdminContractQueue.TERMINATION, "해지 요청 검토", "브랜드 · 인플루언서의 해지 요청", now));
    }

    private Queue contractQueue(AdminContractQueue queue, String label, String waitingDetail, LocalDateTime now) {
        List<Dated> items = contractQueryService.queueItems(queue, now).stream().map(item -> new Dated(item.contractId(),
                label + " · " + item.title(), () -> pair(item.brandName(), item.creatorName()), item.dueAt(), item.enteredAt(),
                "CONTRACT", null)).toList();
        return deadlined("CONTRACT_" + queue.name(), CONTRACTS, label, items, "/contracts?queue=" + queue.name(), now,
                waiting -> waitingDetail);
    }

    /** @param detail 보조줄(55 계획서 A3) — 시안에 「—」인 큐는 null. */
    private static Queue waiting(String key, String menu, String label, String detail, long count, LocalDateTime oldest,
                                 String filter, LocalDateTime now) {
        return waiting(key, menu, label, detail, count, ageText(oldest, now), filter);
    }

    private static Queue waiting(String key, String menu, String label, String detail, long count, String ageText,
                                 String filter) {
        List<AdminHomeDto.TodoRow> rows = count == 0 ? List.of()
                : List.of(row(TodoUrgency.WAITING, "대기", key, label, detail, menu, ageText, null,
                new AdminHomeDto.Target("QUEUE", null, filter), count));
        return new Queue(key, menu, count, rows);
    }

    /** 건별 행이 상한에 걸리면 나머지를 같은 급한 정도의 「외 N건」 한 행으로 접는다. */
    private static Queue itemized(String key, String menu, long count, List<AdminHomeDto.TodoRow> rows, TodoUrgency urgency,
                                  String label, String filter) {
        List<AdminHomeDto.TodoRow> all = new ArrayList<>(rows);
        fold(all, count, urgency, key, label, menu, filter);
        return new Queue(key, menu, count, all);
    }

    private static void fold(List<AdminHomeDto.TodoRow> rows, long total, TodoUrgency urgency, String key, String label,
                             String menu, String filter) {
        long listed = rows.stream().filter(r -> r.urgency().equals(urgency.name())).mapToLong(AdminHomeDto.TodoRow::count).sum();
        long rest = total - listed;
        if (rest > 0) {
            rows.add(row(urgency, urgency.getLabel(), key, label + " 외 " + rest + "건", null, menu, null, null,
                    new AdminHomeDto.Target("QUEUE", null, filter), rest));
        }
    }

    private static AdminHomeDto.TodoRow row(TodoUrgency urgency, String badge, String queue, String title, String detail,
                                            String menu, String ageText, String dueText, AdminHomeDto.Target target,
                                            long count) {
        return row(urgency, badge, queue, title, detail, menu, ageText, dueText, target, count, null, false);
    }

    private static AdminHomeDto.TodoRow row(TodoUrgency urgency, String badge, String queue, String title, String detail,
                                            String menu, String ageText, String dueText, AdminHomeDto.Target target,
                                            long count, LocalDateTime dueAt, boolean overdue) {
        return new AdminHomeDto.TodoRow(urgency.name(), badge, queue, title, detail, menu, ageText, dueText, target, count,
                dueAt, overdue);
    }

    /** 운영자가 집행할 환불 — 「3시간 대기」. */
    private static String waitText(LocalDateTime since, LocalDateTime now) {
        String text = ageText(since, now);
        return text == null ? null : text.replace("경과", "대기");
    }

    /** 처리 지연의 지난 날 — 하루가 넘으면 영업일로 센다. */
    private String businessAgeText(LocalDateTime since, LocalDateTime now) {
        int days = since == null ? 0 : businessCalendar.businessDaysBetween(KstDates.toKstDate(since), KstDates.today(now));
        return days < 1 || Duration.between(since, now).toHours() < 24 ? ageText(since, now) : days + "영업일 경과";
    }

    static String ageText(LocalDateTime since, LocalDateTime now) {
        if (since == null) {
            return null;
        }
        Duration age = Duration.between(since, now);
        if (age.toMinutes() < 60) {
            return Math.max(0, age.toMinutes()) + "분 경과";
        }
        if (age.toHours() < 24) {
            return age.toHours() + "시간 경과";
        }
        return age.toDays() + "일 경과";
    }

    private static String won(Integer amount) {
        return amount == null ? null : String.format("%,d원", amount);
    }

    private static String won(long amount) {
        return String.format("%,d원", amount);
    }

    private static String join(String a, String b) {
        if (a == null || a.isBlank()) {
            return b;
        }
        return b == null ? a : a + " · " + b;
    }

    private static String snippet(String content) {
        if (content == null) {
            return null;
        }
        String flat = content.replaceAll("\\s+", " ").trim();
        return flat.length() > 40 ? flat.substring(0, 40) + "…" : flat;
    }

    /**
     * 기한이 있는 한 건.
     *
     * @param detail 건별 행 보조줄 — 위로 올라가는 행에서만 읽어 늦게 만든다
     * @param group  대기 행 보조줄의 갈래(브랜드 · 인플루언서 …). 없으면 null
     */
    private record Dated(Long id, String title, Supplier<String> detail, LocalDateTime dueAt, LocalDateTime enteredAt,
                         String targetType, String group) {
    }

    /** 큐 하나 — {@code rows} 의 건수 합 = {@code count}. */
    public record Queue(String key, String menu, long count, List<AdminHomeDto.TodoRow> rows) {
    }

    public record Snapshot(List<Queue> queues) {

        public long count(String key) {
            return queues.stream().filter(q -> q.key().equals(key)).mapToLong(Queue::count).sum();
        }

        public long menuTotal(String menu) {
            return queues.stream().filter(q -> q.menu().equals(menu)).mapToLong(Queue::count).sum();
        }

        public long total() {
            return queues.stream().mapToLong(Queue::count).sum();
        }

        public long rowCount(TodoUrgency urgency) {
            return rows().stream().filter(r -> r.urgency().equals(urgency.name())).mapToLong(AdminHomeDto.TodoRow::count).sum();
        }

        /** 메뉴마다 급한 일이 있는가 — 실패 또는 기한 초과가 1건 이상(1226 AI-22). */
        public Map<String, Boolean> urgentByMenu() {
            Map<String, Boolean> urgent = new java.util.LinkedHashMap<>();
            for (Queue queue : queues) {
                boolean any = queue.rows().stream().anyMatch(r -> r.urgency().equals(TodoUrgency.FAILED.name())
                        || r.urgency().equals(TodoUrgency.OVERDUE.name()));
                urgent.merge(queue.menu(), any, Boolean::logicalOr);
            }
            return urgent;
        }

        /** 급한 순 — 같은 급한 정도 안에서는 큐 순서(실패 · 기한 있는 큐 먼저)를 지킨다. */
        public List<AdminHomeDto.TodoRow> rows() {
            Map<String, Integer> rank = java.util.Arrays.stream(TodoUrgency.values())
                    .collect(Collectors.toMap(TodoUrgency::name, Enum::ordinal));
            return queues.stream().flatMap(q -> q.rows().stream())
                    .sorted(Comparator.comparing((AdminHomeDto.TodoRow r) -> rank.get(r.urgency())))
                    .toList();
        }

        public Map<String, Queue> byKey() {
            return queues.stream().collect(Collectors.toMap(Queue::key, Function.identity(), (a, b) -> a));
        }
    }
}
