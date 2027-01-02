package showroomz.api.admin.transaction.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.api.admin.recordmemo.service.AdminRecordMemoService;
import showroomz.api.admin.transaction.AdminRefundNumber;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.admin.transaction.dto.AdminTransactionDto.RefundTab;
import showroomz.api.admin.transaction.dto.AdminTransactionDto.RefundView;
import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.AdminRefundSearchCondition;
import showroomz.domain.order.repository.AdminRefundSearchCondition.DateColumn;
import showroomz.domain.order.repository.AdminRefundViewCondition;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.repository.OrderRefundTaskRepositoryCustom.Stat;
import showroomz.domain.order.service.RefundExecutor;
import showroomz.domain.order.type.RefundMethod;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.recordmemo.type.RecordMemoTarget;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.PersonalDataCipher;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 어드민 환불 관리(06c · 39 설계서) — <b>환불은 자동이 기본이고 이 화면은 예외만</b> 다룬다. 운영자가 손대는 것은 운영자 사유 환불의
 * 집행(재확인 다이얼로그 1회 · 2인 승인 없음 · 일괄 없음)과 PG 자동 환불 실패의 재시도 둘뿐이고, 둘은 같은 호출이다. 완료 탭은
 * PG 자동까지 모두 보여 준다 — CS 1순위 「환불 언제 들어와요?」에 경로와 상관없이 같은 화면에서 답한다.
 */
@Service
public class AdminRefundService {

    /** 완료 탭 기본 기간(시안 1개월 · 39 설계서 7-1 B-8). */
    static final int DEFAULT_DONE_DAYS = 30;

    private final OrderRefundTaskRepository refundTaskRepository;
    private final RefundExecutor refundExecutor;
    private final AdminRefundAssembler assembler;
    private final showroomz.domain.order.service.RefundAccountRequestService accountRequestService;
    private final OrderProperties orderProperties;
    private final TransactionTemplate readOnlyTransaction;
    private final PersonalDataCipher cipher;
    private final AdminRefundTodoReader todoReader;
    private final AdminRefundDue refundDue;
    private final AdminRecordMemoService memoService;

    public AdminRefundService(OrderRefundTaskRepository refundTaskRepository, RefundExecutor refundExecutor,
                              AdminRefundAssembler assembler, OrderProperties orderProperties,
                              PlatformTransactionManager transactionManager, PersonalDataCipher cipher,
                              showroomz.domain.order.service.RefundAccountRequestService accountRequestService,
                              AdminRefundTodoReader todoReader, AdminRecordMemoService memoService,
                              AdminRefundDue refundDue) {
        this.refundDue = refundDue;
        this.todoReader = todoReader;
        this.memoService = memoService;
        this.cipher = cipher;
        this.accountRequestService = accountRequestService;
        this.refundTaskRepository = refundTaskRepository;
        this.refundExecutor = refundExecutor;
        this.assembler = assembler;
        this.orderProperties = orderProperties;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    /** @param userId 주문한 소비자로 좁힌다 — 소비자 상세 「환불 실패」 칩 진입(56 C1). 탭의 상태 · 기간 규칙은 그대로다 */
    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionDto.RefundItem> getRefunds(RefundTab tab, AdminTransactionDto.RefundRoute route,
                                                                   String keyword, AdminTransactionDto.RefundSort sort,
                                                                   Integer days, Long userId, boolean delayedOnly,
                                                                   PagingRequest paging) {
        int size = paging.getSize();
        if (size < 1 || size > orderProperties.getListPageSizeMax()) {
            throw new BusinessException(ErrorCode.ORDER_PAGE_SIZE_INVALID);
        }
        Pageable pageable = PageRequest.of(Math.max(paging.getPage() - 1, 0), size);
        RefundTab resolved = tab == null ? RefundTab.PENDING : tab;
        AdminRefundSearchCondition condition = condition(resolved, route, keyword, sort, days, userId, LocalDateTime.now());
        Page<OrderRefundTask> page = sort == AdminTransactionDto.RefundSort.DUE_ASC || delayedOnly
                ? inMemory(refundTaskRepository.searchForAdmin(condition, ALL_ROWS).getContent(), sort, delayedOnly, pageable)
                : refundTaskRepository.searchForAdmin(condition, pageable);
        return PageResponse.of(new PageImpl<>(assembler.items(page.getContent()), pageable, page.getTotalElements()));
    }

    /**
     * 묶음 조회(68 계획 · AH-30) — 처리할 일 · 기다리는 중은 {@link AdminRefundTodoReader} 의 기한 순, 나머지는 최근 처리 순 · 금액 순이다.
     * 한 칸 검색이 있으면 묶음 · 기간 · 조건을 모두 무시하고 전체에서 찾는다.
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionDto.RefundItem> getRefundsByView(RefundView view, RefundFilter filter,
                                                                         AdminTransactionDto.RefundSort sort, Long operatorId,
                                                                         PagingRequest paging) {
        int size = paging.getSize();
        if (size < 1 || size > orderProperties.getListPageSizeMax()) {
            throw new BusinessException(ErrorCode.ORDER_PAGE_SIZE_INVALID);
        }
        Pageable pageable = PageRequest.of(Math.max(paging.getPage() - 1, 0), size);
        AdminKeywordQuery oneBox = AdminKeywordQuery.of(filter.q());
        Page<OrderRefundTask> page;
        if (oneBox == null && (view == RefundView.TODO || view == RefundView.WAITING)) {
            page = slice(unfinished(view, filter), pageable);
        } else {
            AdminRefundViewCondition condition = viewCondition(oneBox != null ? RefundView.ALL : view, filter, oneBox,
                    sort == AdminTransactionDto.RefundSort.AMOUNT_DESC);
            boolean delayedOnly = filter.delayedOnly() && oneBox == null;
            page = sort == AdminTransactionDto.RefundSort.DUE_ASC || delayedOnly
                    ? inMemory(refundTaskRepository.searchByView(condition, ALL_ROWS).getContent(), sort, delayedOnly, pageable)
                    : refundTaskRepository.searchByView(condition, pageable);
        }
        Map<Long, AdminRecordMemoDto.Memo> memos = memoService.latest(RecordMemoTarget.REFUND,
                page.getContent().stream().map(OrderRefundTask::getId).toList(), operatorId);
        return PageResponse.of(new PageImpl<>(assembler.items(page.getContent()).stream()
                .map(item -> item.withMemo(memos.get(item.refundTaskId()))).toList(), pageable, page.getTotalElements()));
    }

    /**
     * @param from 처리한 날 시작 — 비우면 끝에서 1개월 전. 끝나지 않은 환불에는 걸지 않는다
     * @param q    한 칸 검색
     * @param userId      주문한 소비자
     * @param delayedOnly 지연배상금이 붙은 환불만
     */
    public record RefundFilter(AdminTransactionDto.RefundRoute route, Long marketId, LocalDate from, LocalDate to, String q,
                               Long userId, boolean delayedOnly) {
        public static final RefundFilter NONE = new RefundFilter(null, null, null, null, null, null, false);
    }

    private static final Pageable ALL_ROWS = PageRequest.of(0, Integer.MAX_VALUE);

    /**
     * 기한은 영업일로 계산해 DB 에 없다 — 기한순 정렬 · 「지연배상금만」은 조건에 맞는 행을 모두 읽어 여기서 가른다. 끝나지 않은 환불은 적고, 끝난
     * 환불은 기간(기본 1개월)으로 좁혀져 있다.
     */
    private Page<OrderRefundTask> inMemory(List<OrderRefundTask> rows, AdminTransactionDto.RefundSort sort, boolean delayedOnly,
                                           Pageable pageable) {
        List<OrderRefundTask> kept = delayedOnly ? rows.stream().filter(assembler::hasDelayCompensation).toList() : rows;
        if (sort == AdminTransactionDto.RefundSort.DUE_ASC) {
            Map<Long, LocalDateTime> dueAts = new java.util.HashMap<>();
            kept.stream().filter(task -> task.getStatus() != RefundTaskStatus.DONE && task.getStatus() != RefundTaskStatus.VOID)
                    .forEach(task -> dueAts.put(task.getId(), refundDue.dueAt(task)));
            kept = kept.stream().sorted(java.util.Comparator
                    .comparing((OrderRefundTask task) -> !dueAts.containsKey(task.getId()))
                    .thenComparing(task -> dueAts.get(task.getId()),
                            java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))).toList();
        }
        return slice(kept, pageable);
    }

    private static Page<OrderRefundTask> slice(List<OrderRefundTask> rows, Pageable pageable) {
        int start = (int) Math.min(pageable.getOffset(), rows.size());
        return new PageImpl<>(rows.subList(start, Math.min(start + pageable.getPageSize(), rows.size())), pageable, rows.size());
    }

    private List<OrderRefundTask> unfinished(RefundView view, RefundFilter filter) {
        return todoReader.read().stream().filter(row -> row.kind().isTodo() == (view == RefundView.TODO))
                .map(AdminRefundTodoReader.Row::task)
                .filter(task -> filter.route() == null || filter.route().getSources().contains(task.getSource()))
                .filter(task -> filter.marketId() == null || filter.marketId().equals(task.getDeliveryGroup().getMarketId()))
                .filter(task -> filter.userId() == null || filter.userId().equals(task.getOrder().getUser().getId()))
                .filter(task -> !filter.delayedOnly() || assembler.hasDelayCompensation(task))
                .toList();
    }

    private static AdminRefundViewCondition viewCondition(RefundView view, RefundFilter filter, AdminKeywordQuery oneBox,
                                                          boolean amountDesc) {
        LocalDate to = filter.to() != null ? filter.to() : KstDates.today();
        LocalDate from = filter.from() != null ? filter.from() : to.minusMonths(1);
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.ORDER_SEARCH_RANGE_INVALID);
        }
        Set<RefundTaskStatus> statuses = switch (view) {
            case DONE -> EnumSet.of(RefundTaskStatus.DONE);
            case REJECTED -> EnumSet.of(RefundTaskStatus.VOID);
            case TODO, WAITING -> EnumSet.of(RefundTaskStatus.PENDING, RefundTaskStatus.EXECUTING, RefundTaskStatus.FAILED);
            case ALL -> EnumSet.allOf(RefundTaskStatus.class);
        };
        return new AdminRefundViewCondition(statuses, KstDates.startOfDay(from), KstDates.endOfDay(to),
                filter.route() == null ? null : filter.route().getSources(), filter.marketId(), filter.userId(),
                oneBox, amountDesc);
    }

    /** 묶음별 건수 — 사유 · 브랜드 · 처리한 날 또는 검색어를 반영한다. */
    private Map<String, Long> viewCounts(RefundFilter filter) {
        AdminKeywordQuery oneBox = AdminKeywordQuery.of(filter.q());
        Map<String, Long> counts = new LinkedHashMap<>();
        if (oneBox == null) {
            counts.put(RefundView.TODO.name(), (long) unfinished(RefundView.TODO, filter).size());
            counts.put(RefundView.WAITING.name(), (long) unfinished(RefundView.WAITING, filter).size());
        } else {
            Set<Long> matched = refundTaskRepository.searchByView(viewCondition(RefundView.TODO, filter, oneBox, false),
                            PageRequest.of(0, Math.max(1, orderProperties.getException().getFetchLimit()))).getContent().stream()
                    .map(OrderRefundTask::getId).collect(Collectors.toSet());
            Map<Boolean, Long> byTodo = todoReader.read().stream().filter(row -> matched.contains(row.task().getId()))
                    .collect(Collectors.partitioningBy(row -> row.kind().isTodo(), Collectors.counting()));
            counts.put(RefundView.TODO.name(), byTodo.get(true));
            counts.put(RefundView.WAITING.name(), byTodo.get(false));
        }
        for (RefundView view : List.of(RefundView.DONE, RefundView.REJECTED, RefundView.ALL)) {
            AdminRefundViewCondition condition = viewCondition(view, filter, oneBox, false);
            counts.put(view.name(), filter.delayedOnly() && oneBox == null
                    ? refundTaskRepository.searchByView(condition, ALL_ROWS).getContent().stream()
                            .filter(assembler::hasDelayCompensation).count()
                    : refundTaskRepository.countByView(condition));
        }
        return counts;
    }

    /** 탭 숫자 · 합계 · 소비자 대기 · 배지 — 폴링 대상이라 GROUP BY 한 번 + 실패 최고령 한 번. */
    @Transactional(readOnly = true)
    public AdminTransactionDto.RefundSummary getSummary(Integer days, RefundFilter filter) {
        LocalDateTime now = LocalDateTime.now();
        int doneDays = doneDays(days);
        long[] pending = new long[2];
        long[] failed = new long[2];
        long[] done = new long[2];
        Map<String, Long> byOrigin = new LinkedHashMap<>();
        for (RefundTaskOrigin origin : RefundTaskOrigin.values()) {
            byOrigin.put(origin.name(), 0L);
        }
        for (Stat stat : refundTaskRepository.summarizeForAdmin(now.minusDays(doneDays))) {
            switch (stat.status()) {
                case PENDING, EXECUTING -> {
                    if (stat.origin() == RefundTaskOrigin.OPERATOR) {
                        add(pending, stat);
                    }
                }
                case FAILED -> add(failed, stat);
                case DONE -> {
                    add(done, stat);
                    byOrigin.merge(stat.origin().name(), stat.count(), Long::sum);
                }
                case VOID -> {
                    // 어느 탭에도 없다.
                }
            }
        }
        LocalDateTime oldest = refundTaskRepository.oldestFailedCreatedAt();
        Integer waitingDays = oldest == null ? null : (int) Math.max(0, Duration.between(oldest, now).toDays());
        Map<String, AdminTransactionDto.RefundTabStat> tabs = new LinkedHashMap<>();
        tabs.put(RefundTab.PENDING.name(), new AdminTransactionDto.RefundTabStat(pending[0], pending[1], null, null, null));
        tabs.put(RefundTab.FAILED.name(), new AdminTransactionDto.RefundTabStat(failed[0], failed[1], waitingDays, null, null));
        tabs.put(RefundTab.DONE.name(), new AdminTransactionDto.RefundTabStat(done[0], done[1], null, doneDays,
                byOrigin));
        long transferAmount = refundTaskRepository.sumAmountByMethodAndStatus(RefundMethod.BANK_TRANSFER, RefundTaskStatus.PENDING);
        return new AdminTransactionDto.RefundSummary(tabs, pending[0] + failed[0],
                refundTaskRepository.countByMethodAndStatus(RefundMethod.BANK_TRANSFER, RefundTaskStatus.PENDING),
                Math.max(0, pending[1] - transferAmount), transferAmount, viewCounts(filter), todoReader.todos().size());
    }

    /** 상세 — M1 집행 재확인 · M2 재시도 다이얼로그의 데이터. 소멸(VOID) 건도 돌려준다(주문 상세에서 링크로 올 수 있다). */
    @Transactional(readOnly = true)
    public AdminTransactionDto.RefundDetail getRefund(Long refundTaskId) {
        return assembler.detail(refundTaskRepository.findWithOrder(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND)));
    }

    /**
     * 집행 · 재시도 — 운영자 사유 환불의 [집행](대기)과 실패 건의 [재시도]가 같은 길이다. 돈이 나가는 순간은 이 호출 하나다.
     * 트랜잭션 밖에서 PG 를 부른다(집행기가 짧은 트랜잭션을 나눠 쓴다).
     */
    public AdminTransactionDto.RefundExecuteResponse execute(Long adminId, Long refundTaskId) {
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isExecutable() || task.getPaymentId() == null) {
            throw new BusinessException(ErrorCode.REFUND_TASK_NOT_EXECUTABLE);
        }
        RefundExecutor.Outcome outcome = refundExecutor.execute(refundTaskId, adminId);
        // 집행 뒤 상태는 새 읽기 트랜잭션에서 — 이 메서드는 트랜잭션 밖이라 연관(주문 · 하위주문)을 그 안에서 읽어야 한다.
        AdminTransactionDto.RefundItem after = readOnlyTransaction.execute(tx ->
                assembler.item(refundTaskRepository.findWithOrder(refundTaskId).orElseThrow()));
        return new AdminTransactionDto.RefundExecuteResponse(outcome.name(), after);
    }

    /** 편입 철회(41 보고 2번) — 집행 전 운영자 사유 환불만. 반려 이의 인용 건은 거부한다(편입 때 재발송비 청구가 이미 정리됐다). */
    /** 환불계좌 다시 요청(68 계획 · AH-32 ①) — 소비자에게 사유와 함께 알리고 기다리는 중으로 옮긴다(송금 기한은 새 계좌를 받은 날부터). */
    public AdminTransactionDto.RefundDetail rerequestAccount(Long adminId, Long refundTaskId,
                                                             AdminTransactionDto.RefundAccountRerequest request) {
        accountRequestService.request(refundTaskId, request.reason(), LocalDateTime.now());
        return readOnlyTransaction.execute(tx -> getRefund(refundTaskId)); // 자기 호출은 프록시를 거치지 않는다
    }

    public AdminTransactionDto.RefundItem voidRefund(Long adminId, Long refundTaskId,
                                                     AdminTransactionDto.RefundVoidRequest request) {
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isVoidable()) {
            throw new BusinessException(ErrorCode.REFUND_TASK_NOT_VOIDABLE);
        }
        if (!refundExecutor.voidTask(refundTaskId, request.reason(), adminId, LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.REFUND_TASK_NOT_VOIDABLE);
        }
        return readOnlyTransaction.execute(tx -> assembler.item(refundTaskRepository.findWithOrder(refundTaskId).orElseThrow()));
    }

    /** 수동 완료 기록(41 보고 2번) — PG 콘솔 등 밖에서 돌려준 환불. PG 를 부르지 않고 집행 완료와 같은 후속을 적는다. */
    public AdminTransactionDto.RefundItem recordManual(Long adminId, Long refundTaskId,
                                                       AdminTransactionDto.RefundManualCompleteRequest request) {
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isExecutable() || task.isBankTransfer()) {
            throw new BusinessException(ErrorCode.REFUND_TASK_NOT_EXECUTABLE);
        }
        if (!refundExecutor.recordManual(refundTaskId, request.pgCancellationId(), request.note(), adminId,
                LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.REFUND_TASK_NOT_EXECUTABLE);
        }
        return readOnlyTransaction.execute(tx -> assembler.item(refundTaskRepository.findWithOrder(refundTaskId).orElseThrow()));
    }

    /**
     * 송금 완료 기록(06c M3 · 1021 설계서 4-5) — 원래 결제액을 넘는 운임 환급은 PG 가 돌려줄 수 없어 운영자가 계좌로 보낸다. 시스템은
     * 송금하지 않고, 보낸 계좌(암호화) · 처리자 · 시각만 남긴다. 소비자에게 「계좌로 N원을 송금했어요」 알림이 간다.
     */
    public AdminTransactionDto.RefundItem completeTransfer(Long adminId, Long refundTaskId,
                                                           AdminTransactionDto.RefundTransferCompleteRequest request) {
        String bankCode = trimToNull(request.bankCode());
        String account = trimToNull(request.accountNumber());
        String holder = trimToNull(request.holderName());
        if (bankCode == null || account == null || holder == null || !request.transferConfirmed()) {
            throw new BusinessException(ErrorCode.REFUND_TRANSFER_ACCOUNT_REQUIRED);
        }
        OrderRefundTask task = refundTaskRepository.findById(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isTransferable()) {
            throw new BusinessException(ErrorCode.REFUND_TRANSFER_NOT_PENDING);
        }
        if (!refundExecutor.recordTransfer(refundTaskId, bankCode, cipher.encrypt(account), holder, adminId,
                LocalDateTime.now())) {
            throw new BusinessException(ErrorCode.REFUND_TRANSFER_NOT_PENDING);
        }
        return readOnlyTransaction.execute(tx -> assembler.item(refundTaskRepository.findWithOrder(refundTaskId).orElseThrow()));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 탭 → 상태 · 출처 · 기간 · 「일시」 열, 검색어 → 환불번호 · 주문번호 · PG 거래번호(39 설계서 0-5 · 1-2 · 3-1). */
    static AdminRefundSearchCondition condition(RefundTab tab, AdminTransactionDto.RefundRoute route, String keyword,
                                                AdminTransactionDto.RefundSort sort, Integer days, Long userId,
                                                LocalDateTime now) {
        Set<RefundTaskStatus> statuses = switch (tab) {
            case PENDING -> EnumSet.of(RefundTaskStatus.PENDING, RefundTaskStatus.EXECUTING);
            case FAILED -> EnumSet.of(RefundTaskStatus.FAILED);
            case DONE -> EnumSet.of(RefundTaskStatus.DONE);
        };
        // 집행 대기는 운영자 사유만 — PG 자동 대기는 커밋 직후 집행돼 머물지 않는다(39 설계서 0-3).
        RefundTaskOrigin origin = tab == RefundTab.PENDING ? RefundTaskOrigin.OPERATOR : null;
        LocalDateTime executedFrom = tab == RefundTab.DONE ? now.minusDays(doneDays(days)) : null;
        DateColumn column = switch (tab) {
            case PENDING -> DateColumn.CREATED;
            case FAILED -> DateColumn.MODIFIED;
            case DONE -> DateColumn.EXECUTED;
        };
        String text = keyword == null || keyword.isBlank() ? null : keyword.trim();
        Long refundTaskId = text == null ? null : AdminRefundNumber.parseOrNull(text);
        boolean prefixed = AdminRefundNumber.hasPrefix(text);
        return new AdminRefundSearchCondition(statuses, origin, executedFrom,
                route == null ? null : route.getSources(), refundTaskId, prefixed ? null : text,
                prefixed && refundTaskId == null, column, sort == AdminTransactionDto.RefundSort.AMOUNT_DESC, userId);
    }

    /** 완료 탭 기간(일) — 목록과 요약이 같은 값을 써야 탭 숫자 = 목록 건수다. 기본 30 · 1 미만은 1. */
    static int doneDays(Integer days) {
        return days == null ? DEFAULT_DONE_DAYS : Math.max(1, days);
    }

    private static void add(long[] bucket, Stat stat) {
        bucket[0] += stat.count();
        bucket[1] += stat.amount();
    }
}
