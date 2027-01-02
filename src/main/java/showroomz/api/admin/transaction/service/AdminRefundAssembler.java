package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.admin.transaction.dto.AdminTransactionDto.RefundRoute;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderClaimCharge;
import showroomz.domain.order.entity.OrderClaimHistory;
import showroomz.domain.order.entity.OrderFulfillmentHistory;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.repository.OrderClaimHistoryRepository;
import showroomz.domain.order.repository.OrderClaimPaymentRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.repository.OrderFulfillmentHistoryRepository;
import showroomz.domain.order.service.port.OrderSettlementReader;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimChargeType;
import showroomz.domain.order.type.ClaimEventType;
import showroomz.domain.order.type.ClaimResult;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.OperatorRefundReason;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.payment.entity.Payment;
import showroomz.domain.payment.entity.PaymentCancel;
import showroomz.domain.payment.repository.PaymentCancelRepository;
import showroomz.domain.payment.repository.PaymentRepository;
import showroomz.domain.bank.entity.Bank;
import showroomz.domain.bank.repository.BankRepository;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.member.user.vo.RefundAccount;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.utils.PersonalDataCipher;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 어드민 환불 관리(06c) 행 · 상세 조립(39 설계서 3-1 · 3-3 · 3-5) — 경로 · 결제 · 상태 열의 <b>문장은 서버가 만든다</b>. 목록은
 * 페이지 단위로 연관(결제 · 취소 요청 · 클레임 · 운영자 이름)을 한 번에 읽는다. 트랜잭션 안에서 부른다.
 */
@Component
@RequiredArgsConstructor
public class AdminRefundAssembler {

    private static final DateTimeFormatter NOTE_TIME = DateTimeFormatter.ofPattern("MM.dd HH:mm");
    private static final Set<FulfillmentEventType> REFUND_EVENTS = EnumSet.of(
            FulfillmentEventType.REFUND_ENQUEUED_BY_OPERATOR, FulfillmentEventType.REFUND_EXECUTED,
            FulfillmentEventType.REFUND_FAILED, FulfillmentEventType.REFUND_VOIDED,
            FulfillmentEventType.REFUND_RECORDED_MANUALLY, FulfillmentEventType.REFUND_TRANSFERRED);
    private static final Set<ClaimEventType> CLAIM_REFUND_EVENTS = EnumSet.of(ClaimEventType.DISPUTE_ACCEPTED,
            ClaimEventType.REFUND_EXECUTED);
    private static final String ORIGINAL = "ORIGINAL";
    private static final String ADDITIONAL = "ADDITIONAL";
    private static final String BRAND = "BRAND";
    private static final String CREATOR = "CREATOR";

    private final PaymentRepository paymentRepository;
    private final PaymentCancelRepository paymentCancelRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderClaimRepository claimRepository;
    private final OrderClaimChargeRepository chargeRepository;
    private final OrderClaimPaymentRepository claimPaymentRepository;
    private final OrderClaimHistoryRepository claimHistoryRepository;
    private final OrderFulfillmentHistoryRepository fulfillmentHistoryRepository;
    private final AdminOperatorResolver operatorResolver;
    private final OrderProperties orderProperties;
    private final OrderSettlementReader settlementReader;
    private final BankRepository bankRepository;
    private final OneToOneInquiryRepository inquiryRepository;
    private final PersonalDataCipher cipher;
    private final showroomz.domain.order.repository.OrderClaimFreightAdjustmentRepository freightAdjustmentRepository;
    private final showroomz.domain.order.repository.OrderRefundTaskRepository refundTaskRepository;
    private final showroomz.domain.common.AdminDuePolicy duePolicy;
    private final AdminRefundDue refundDue;
    private final showroomz.domain.order.service.RefundAccountRequestService accountRequestService;

    /** 한 페이지의 연관 — 행마다 쿼리하지 않는다. */
    private record Context(Map<String, Payment> payments, Map<Long, OrderCancelRequest> cancelRequests,
                           Set<Long> adminCancelledGroups, Map<Long, List<OrderClaim>> claimsByCollection,
                           Map<Long, OrderClaim> claimsById, Map<Long, String> names,
                           Map<Long, AdminTransactionDto.RefundRejection> rejections) {
    }

    public List<AdminTransactionDto.RefundItem> items(List<OrderRefundTask> tasks) {
        Context context = context(tasks);
        return tasks.stream().map(task -> item(task, context)).toList();
    }

    public AdminTransactionDto.RefundItem item(OrderRefundTask task) {
        return items(List.of(task)).get(0);
    }

    // ------------------------------------------------------------------ 상세(M1 · M2)

    public AdminTransactionDto.RefundDetail detail(OrderRefundTask task) {
        Context context = context(List.of(task));
        Payment payment = task.getPaymentId() == null ? null : context.payments().get(task.getPaymentId());
        String paymentKind = paymentKind(task);
        boolean partial = partial(task, payment);
        LocalDateTime dueAt = refundDue.dueAt(task);
        Long claimId = task.getSource() == RefundTaskSource.OPERATOR_REASON ? task.getSourceId() : null;
        Long collectionId = collectionIdOf(task, context);
        Long cancelRequestId = task.getSource() == RefundTaskSource.CANCEL_REQUEST_APPROVED ? task.getSourceId() : null;
        List<OrderClaimHistory> claimHistory = claimId == null ? List.of() : claimHistoryRepository.findByClaimId(claimId);
        List<OrderFulfillmentHistory> groupHistory = fulfillmentHistoryRepository
                .findByDeliveryGroupId(task.getDeliveryGroup().getId()).stream()
                .filter(h -> REFUND_EVENTS.contains(h.getEventType()) && belongsTo(h.getDetail(), task))
                .sorted(Comparator.comparing(OrderFulfillmentHistory::getOccurredAt)
                        .thenComparing(OrderFulfillmentHistory::getId))
                .toList();
        Map<Long, String> names = operatorResolver.namesOf(Stream.concat(
                Stream.of(task.getRequestedBy(), task.getExecutedBy(), task.getTransferredBy()),
                Stream.concat(groupHistory.stream().filter(h -> h.getActorType() == FulfillmentActorType.ADMIN)
                                .map(OrderFulfillmentHistory::getActorId),
                        claimHistory.stream().filter(h -> h.getActorType() == FulfillmentActorType.ADMIN)
                                .map(OrderClaimHistory::getActorId))).filter(Objects::nonNull).toList());

        AdminTransactionDto.RefundReason reason = task.getOrigin() != RefundTaskOrigin.OPERATOR ? null
                : new AdminTransactionDto.RefundReason(task.getReasonCode(),
                task.getReasonCode() == null ? "운영자 사유 환불" : task.getReasonCode().getLabel(), task.getReasonDetail(),
                task.getRequestedBy(), names.get(task.getRequestedBy()), task.getCreatedAt());
        AdminTransactionDto.RefundTarget target = payment == null ? null
                : new AdminTransactionDto.RefundTarget(payment.getPaymentId(), payment.getPgTxId(), paymentKind,
                payment.methodLabel(), payment.getAmount(), payment.getCancelledAmount(), payment.cancellableAmount(),
                task.getRefundAmount(), partial, payment.getStatus().name());
        String disputeDetail = claimHistory.stream().filter(h -> h.getEventType() == ClaimEventType.DISPUTE_ACCEPTED)
                .map(OrderClaimHistory::getDetail).filter(Objects::nonNull).reduce((a, b) -> b).orElse(null);
        List<AdminTransactionDto.RefundAdditionalPayment> additional = collectionId == null ? List.of()
                : chargeRepository.findByCollectionId(collectionId).stream()
                .map(charge -> additionalPayment(charge, task, disputeDetail)).toList();
        AdminTransactionDto.RefundFailure failure = task.getStatus() != RefundTaskStatus.FAILED ? null
                : new AdminTransactionDto.RefundFailure(task.getLastError(), task.getLastErrorCode(), task.getModifiedAt(),
                groupHistory.stream().filter(h -> h.getEventType() == FulfillmentEventType.REFUND_FAILED)
                        .map(h -> new AdminTransactionDto.RefundFailureAttempt(h.getOccurredAt(), h.getActorType().name(),
                                stripRefundNo(h.getDetail(), task))).toList());
        AdminTransactionDto.RefundExecution execution = task.getStatus() != RefundTaskStatus.DONE ? null
                : new AdminTransactionDto.RefundExecution(task.getExecutedAt(), task.getExecutedBy(),
                names.get(task.getExecutedBy()), task.getPaymentCancelId(),
                task.getPaymentCancelId() == null ? null : paymentCancelRepository.findById(task.getPaymentCancelId())
                        .map(PaymentCancel::getPgCancellationId).orElse(null));

        List<AdminTransactionDto.RefundHistory> history = new ArrayList<>();
        groupHistory.forEach(h -> history.add(new AdminTransactionDto.RefundHistory(h.getOccurredAt(),
                h.getEventType().name(), h.getEventType().labelOf(h.getActorType(), true), h.getActorType().name(),
                h.getActorType() == FulfillmentActorType.ADMIN ? names.get(h.getActorId()) : null,
                stripRefundNo(h.getDetail(), task))));
        claimHistory.stream().filter(h -> CLAIM_REFUND_EVENTS.contains(h.getEventType())).forEach(h ->
                history.add(new AdminTransactionDto.RefundHistory(h.getOccurredAt(), h.getEventType().name(),
                        h.getEventType().getLabel(), h.getActorType().name(),
                        h.getActorType() == FulfillmentActorType.ADMIN ? names.get(h.getActorId()) : null, h.getDetail())));
        history.sort(Comparator.comparing(AdminTransactionDto.RefundHistory::at));

        return new AdminTransactionDto.RefundDetail(task.getId(), task.refundNo(),
                new AdminTransactionDto.RefundOrderRef(task.getOrder().getId(), task.getOrder().getOrderNumber(),
                        task.getDeliveryGroup().getId(), task.getDeliveryGroup().getSubOrderNumber(),
                        task.getDeliveryGroup().getMarketName()),
                new AdminTransactionDto.RefundSourceRef(task.getSource(), RefundRoute.of(task.getSource()),
                        sourceLabel(task, context), sourceRef(task, context), claimId, cancelRequestId, collectionId),
                task.getOrigin(), task.getOrigin().getLabel(), reason, target, additional,
                settlement(task),
                task.getStatus(), statusLabel(task), task.getAttempt(),
                orderProperties.getRefundAutoMaxAttempts(), autoRetry(task, groupHistory), failure, execution,
                executable(task), task.isVoidable(), manuallyCompletable(task), history, task.getMethod(),
                transfer(task, names), freightAdjustment(collectionId), pairedTaskId(task),
                dueAt, task.getStatus() != RefundTaskStatus.DONE && task.getStatus() != RefundTaskStatus.VOID
                        && showroomz.domain.common.AdminDuePolicy.isOverdue(dueAt, java.time.LocalDateTime.now()),
                delayCompensation(task, dueAt), context.rejections().get(task.getId()), nextNoticeDate(task));
    }

    /** 지연배상금 — 완료 건은 완료일까지, 아직이면 오늘까지. 거절한 환불은 돈이 나가지 않아 0. */
    private static long delayCompensation(OrderRefundTask task, LocalDateTime dueAt) {
        if (task.getStatus() == RefundTaskStatus.VOID) {
            return 0;
        }
        return showroomz.domain.common.AdminDuePolicy.delayCompensation(task.getRefundAmount() == null ? 0 : task.getRefundAmount(),
                dueAt, task.getStatus() == RefundTaskStatus.DONE && task.getExecutedAt() != null
                        ? task.getExecutedAt() : LocalDateTime.now());
    }

    /** 지연배상금이 붙은 환불인가 — 목록 「지연배상금만」. */
    public boolean hasDelayCompensation(OrderRefundTask task) {
        return delayCompensation(task, refundDue.dueAt(task)) > 0;
    }

    private java.time.LocalDate nextNoticeDate(OrderRefundTask task) {
        LocalDateTime at = accountRequestService.nextNoticeAt(task);
        return at == null ? null : KstDates.toKstDate(at);
    }

    /** M1 운임 정산 요약(58 계획 5-14) — 박스의 마지막 운임 정산 행. 금액은 운임 환급 큐와 같은 식이다. */
    private AdminTransactionDto.RefundFreightAdjustment freightAdjustment(Long collectionId) {
        if (collectionId == null) {
            return null;
        }
        return freightAdjustmentRepository.findByClaimCollectionIdOrderByIdAsc(collectionId).stream()
                // 차감만 되돌린 귀책 변경(고정 금액 주문)은 오간 운임이 없다.
                .filter(row -> row.getAmount() != 0 || showroomz.domain.order.service.OrderClaimService.freightRefundOf(row) != 0)
                .reduce((first, second) -> second)
                .map(row -> new AdminTransactionDto.RefundFreightAdjustment(row.getDirection(),
                        row.getDirection() == showroomz.domain.order.type.FreightAdjustmentDirection.REFUND_CONSUMER
                                ? "소비자 환급" : "소비자 부담",
                        row.getDirection() == showroomz.domain.order.type.FreightAdjustmentDirection.REFUND_CONSUMER
                                ? showroomz.domain.order.service.OrderClaimService.freightRefundOf(row) : row.getCollectFreight(),
                        row.getSettledVia() == showroomz.domain.order.type.FreightSettledVia.BANK_TRANSFER
                                ? row.getRefundTaskId() : null))
                .orElse(null);
    }

    /** M3 짝 행 — 같은 출처에서 나뉜 다른 수단의 행(PG 취소 ↔ 계좌 송금). */
    private Long pairedTaskId(OrderRefundTask task) {
        if (task.getSourceId() == null) {
            return null;
        }
        return refundTaskRepository.findBySourceAndSourceIdOrderByIdAsc(task.getSource(), task.getSourceId()).stream()
                .filter(other -> !other.getId().equals(task.getId()) && other.getMethod() != task.getMethod()
                        && other.getStatus() != RefundTaskStatus.VOID)
                .map(OrderRefundTask::getId).reduce((first, second) -> second).orElse(null);
    }

    /**
     * M3 계좌 송금(1021 설계서 4-5) — 폼 기본값은 소비자가 저장해 둔 환불 계좌, 「1:1 문의 #N 로 받은 계좌」는 이 환급 건으로 쓴 최신 문의다.
     * 계좌 송금 행이 아니면 null.
     */
    private AdminTransactionDto.RefundTransfer transfer(OrderRefundTask task, Map<Long, String> names) {
        if (!task.isBankTransfer()) {
            return null;
        }
        RefundAccount saved = task.getOrder().getUser().getRefundAccount();
        AdminTransactionDto.RefundTransferAccount suggested = saved == null || saved.getAccountNumber() == null
                || saved.getBank() == null ? null
                : new AdminTransactionDto.RefundTransferAccount(saved.getBank().getCode(), saved.getBank().getName(),
                saved.getAccountNumber(), saved.getAccountHolder());
        var inquiry = inquiryRepository.findFirstByRefundTaskIdOrderByIdDesc(task.getId()).orElse(null);
        Long inquiryId = inquiry == null ? null : inquiry.getId();
        String inquiryNumber = inquiry == null ? null
                : showroomz.domain.inquiry.support.OneToOneInquiryNumber.of(inquiry, inquiryRepository);
        AdminTransactionDto.RefundTransferRecord record = task.getTransferredAt() == null ? null
                : new AdminTransactionDto.RefundTransferRecord(task.getTransferBankCode(),
                bankRepository.findById(task.getTransferBankCode()).map(Bank::getName).orElse(null),
                maskAccount(cipher.decryptOrNull(task.getTransferAccountEnc())), task.getTransferHolderName(),
                task.getTransferredAt(), task.getTransferredBy(), names.get(task.getTransferredBy()));
        String buyer = task.getOrder().getUser().getName();
        Boolean holderMatches = suggested == null || suggested.holderName() == null || buyer == null || buyer.isBlank() ? null
                : suggested.holderName().replaceAll("\\s", "").equals(buyer.replaceAll("\\s", ""));
        LocalDateTime received = accountRequestService.accountReceivedAt(task);
        AdminTransactionDto.RefundAccountRequestInfo request = new AdminTransactionDto.RefundAccountRequestInfo(
                task.getAccountRequestedAt(), task.getAccountRequestReason() == null ? null : task.getAccountRequestReason().name(),
                task.getAccountRequestReason() == null ? null : task.getAccountRequestReason().getLabel(),
                task.getAccountNoticeCount(), received);
        return new AdminTransactionDto.RefundTransfer(task.isTransferable(), suggested, inquiryId, inquiryNumber, record, holderMatches,
                request, received == null ? null : duePolicy.refundDueAt(received));
    }

    /** 계좌번호 뒤 4자리만 — 숫자만 센다. */
    static String maskAccount(String account) {
        if (account == null) {
            return null;
        }
        String digits = account.replaceAll("[^0-9]", "");
        if (digits.length() <= 4) {
            return digits;
        }
        return "*".repeat(digits.length() - 4) + digits.substring(digits.length() - 4);
    }

    /**
     * M2 「자동 재시도 N회 · 실패 · 시각」(46 수정계획 5-2) — PG 자동 환불의 시스템 실패 이력에서 센다. 최초 자동 집행은 재시도가
     * 아니다. 상한 판정은 재시도 배치와 같은 식({@code attempt < 상한}이면 배치가 다시 집는다).
     */
    private AdminTransactionDto.RefundAutoRetry autoRetry(OrderRefundTask task, List<OrderFulfillmentHistory> groupHistory) {
        if (task.getOrigin() != RefundTaskOrigin.PG_AUTO) {
            return null;
        }
        List<LocalDateTime> failures = groupHistory.stream()
                .filter(h -> h.getEventType() == FulfillmentEventType.REFUND_FAILED
                        && h.getActorType() == FulfillmentActorType.SYSTEM)
                .map(OrderFulfillmentHistory::getOccurredAt).toList();
        if (failures.isEmpty()) {
            return null;
        }
        return new AdminTransactionDto.RefundAutoRetry(failures.size() - 1, failures.get(failures.size() - 1),
                task.getAttempt() >= orderProperties.getRefundAutoMaxAttempts());
    }

    /** 06c 「정산」 — 정산 생성 전이면 생성 때 반영되고, 생성 후면 이 환불이 만든 차감 행을 보인다(44 어드민 설계서 6-1). */
    private AdminTransactionDto.RefundSettlement settlement(OrderRefundTask task) {
        return settlementReader.readByRefundTask(task.getId(), task.getDeliveryGroup().getId())
                .map(s -> new AdminTransactionDto.RefundSettlement("SETTLED",
                        s.clawback() == null ? "정산 " + s.settlementNumber() + " 생성 후"
                                : "정산 후 · 차감 " + s.clawback().clawbackNumber(),
                        s.settlementNumber(),
                        s.clawback() == null ? null : new AdminTransactionDto.RefundClawback(
                                s.clawback().clawbackNumber(), s.clawback().status(), s.clawback().statusLabel(),
                                sideAmount(s.clawbacks(), BRAND), sideAmount(s.clawbacks(), CREATOR)),
                        s.expectedClawback() == null ? null : new AdminTransactionDto.ExpectedClawback(
                                s.expectedClawback().brandAmount(), s.expectedClawback().creatorAmount())))
                .orElseGet(() -> new AdminTransactionDto.RefundSettlement("BEFORE_SETTLEMENT",
                        "정산 전 · 정산 생성 시 반영", null, null, null));
    }

    /** 측별 차감액 — 그 측 행이 없으면(금액 0이라 만들지 않았으면) null. 이월로 행이 나뉘어도 합친다. */
    private static Long sideAmount(List<OrderSettlementReader.ClawbackRef> clawbacks, String side) {
        List<OrderSettlementReader.ClawbackRef> rows = clawbacks.stream().filter(c -> side.equals(c.side())).toList();
        return rows.isEmpty() ? null : rows.stream().mapToLong(OrderSettlementReader.ClawbackRef::amount).sum();
    }

    // ------------------------------------------------------------------ 행

    private AdminTransactionDto.RefundItem item(OrderRefundTask task, Context context) {
        Payment payment = task.getPaymentId() == null ? null : context.payments().get(task.getPaymentId());
        String paymentKind = paymentKind(task);
        boolean partial = partial(task, payment);
        boolean finished = task.getStatus() == RefundTaskStatus.DONE || task.getStatus() == RefundTaskStatus.VOID;
        LocalDateTime baseDueAt = task.getStatus() == RefundTaskStatus.VOID ? null : refundDue.dueAt(task);
        LocalDateTime dueAt = finished ? null : baseDueAt;
        AdminRefundTodoReader.Kind kind = AdminRefundTodoReader.kindOf(task, dueAt);
        AdminTransactionDto.RefundRejection rejection = context.rejections().get(task.getId());
        LocalDateTime processedAt = !finished ? null : rejection != null ? rejection.rejectedAt() : task.getExecutedAt();
        return new AdminTransactionDto.RefundItem(task.getId(), task.refundNo(), task.getOrder().getId(),
                task.getOrder().getOrderNumber(), task.getDeliveryGroup().getId(),
                task.getDeliveryGroup().getSubOrderNumber(), task.getDeliveryGroup().getMarketName(), task.getSource(),
                RefundRoute.of(task.getSource()), sourceLabel(task, context), sourceRef(task, context), task.getOrigin(),
                task.getOrigin().getLabel(), task.getReasonCode() == null ? null : task.getReasonCode().getLabel(),
                task.getReasonDetail(), paymentKind, partial, payment == null ? null : payment.methodLabel(),
                paymentLabel(task, payment, paymentKind, partial), task.getRefundAmount(), task.getStatus(),
                statusLabel(task), statusNote(task, context.names()), task.getAttempt(), task.getLastError(),
                displayAt(task), task.getCreatedAt(), task.getExecutedAt(), executable(task), task.isVoidable(),
                manuallyCompletable(task), task.getMethod(), task.isTransferable(), kind == null ? null : kind.name(),
                kind == null ? null : kind.getLabel(), dueAt, showroomz.domain.common.AdminDuePolicy.isOverdue(dueAt, LocalDateTime.now()),
                task.getOrder().getRecipientName(), processedAt, processedByName(task, context, rejection), rejection, null,
                delayCompensation(task, baseDueAt), nextNoticeDate(task));
    }

    private static String processedByName(OrderRefundTask task, Context context, AdminTransactionDto.RefundRejection rejection) {
        if (task.getStatus() == RefundTaskStatus.VOID) {
            return rejection == null ? null : rejection.operatorName();
        }
        if (task.getStatus() != RefundTaskStatus.DONE) {
            return null;
        }
        return task.getExecutedBy() == null ? "자동" : context.names().getOrDefault(task.getExecutedBy(), "운영자");
    }

    /** 거절한 환불의 사유 · 사람 · 때(AH-30 ④) — 거절 이력에서 읽는다. 옛 건에 이력이 없으면 시각만. */
    private Map<Long, AdminTransactionDto.RefundRejection> rejections(List<OrderRefundTask> tasks) {
        List<OrderRefundTask> rejected = tasks.stream().filter(task -> task.getStatus() == RefundTaskStatus.VOID).toList();
        if (rejected.isEmpty()) {
            return Map.of();
        }
        List<OrderFulfillmentHistory> rows = fulfillmentHistoryRepository.findByDeliveryGroupIdsAndEventType(
                rejected.stream().map(task -> task.getDeliveryGroup().getId()).distinct().toList(), FulfillmentEventType.REFUND_VOIDED);
        Map<Long, String> names = operatorResolver.namesOf(rows.stream().map(OrderFulfillmentHistory::getActorId)
                .filter(Objects::nonNull).distinct().toList());
        return rejected.stream().collect(Collectors.toMap(OrderRefundTask::getId, task -> rows.stream()
                .filter(row -> belongsTo(row.getDetail(), task)).reduce((first, second) -> second)
                .map(row -> new AdminTransactionDto.RefundRejection(rejectReason(row.getDetail(), task),
                        row.getActorId() == null ? null : names.get(row.getActorId()), row.getOccurredAt()))
                .orElseGet(() -> new AdminTransactionDto.RefundRejection(null, null, task.getModifiedAt()))));
    }

    private Context context(List<OrderRefundTask> tasks) {
        Map<String, Payment> payments = paymentRepository.findAllById(tasks.stream().map(OrderRefundTask::getPaymentId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Payment::getPaymentId, Function.identity()));
        Map<Long, OrderCancelRequest> cancelRequests = cancelRequestRepository.findAllById(
                        sourceIds(tasks, RefundTaskSource.CANCEL_REQUEST_APPROVED)).stream()
                .collect(Collectors.toMap(OrderCancelRequest::getId, Function.identity()));
        List<Long> directGroups = tasks.stream().filter(t -> t.getSource() == RefundTaskSource.SELLER_DIRECT_CANCEL)
                .map(t -> t.getDeliveryGroup().getId()).distinct().toList();
        Set<Long> adminCancelled = directGroups.isEmpty() ? Set.of()
                : new HashSet<>(fulfillmentHistoryRepository.findGroupIdsWithEvent(directGroups,
                FulfillmentEventType.CANCELLED_BY_SELLER, FulfillmentActorType.ADMIN));
        List<Long> collectionIds = Stream.of(RefundTaskSource.CLAIM_RETURN_PASSED, RefundTaskSource.CLAIM_PAYMENT_CANCELLED,
                        RefundTaskSource.FREIGHT_REFUND)
                .flatMap(source -> sourceIds(tasks, source).stream()).distinct().toList();
        Map<Long, List<OrderClaim>> claimsByCollection = collectionIds.isEmpty() ? Map.of()
                : claimRepository.findByCollectionIds(collectionIds).stream()
                .collect(Collectors.groupingBy(claim -> claim.getCollection().getId()));
        List<Long> claimIds = sourceIds(tasks, RefundTaskSource.OPERATOR_REASON);
        Map<Long, OrderClaim> claimsById = claimIds.isEmpty() ? Map.of()
                : claimRepository.findAllById(claimIds).stream()
                .collect(Collectors.toMap(OrderClaim::getId, Function.identity()));
        Map<Long, String> names = operatorResolver.namesOf(tasks.stream()
                .flatMap(t -> Stream.of(t.getRequestedBy(), t.getExecutedBy())).filter(Objects::nonNull).toList());
        return new Context(payments, cancelRequests, adminCancelled, claimsByCollection, claimsById, names, rejections(tasks));
    }

    private static List<Long> sourceIds(Collection<OrderRefundTask> tasks, RefundTaskSource source) {
        return tasks.stream().filter(t -> t.getSource() == source && t.getSourceId() != null)
                .map(OrderRefundTask::getSourceId).distinct().toList();
    }

    // ------------------------------------------------------------------ 문장(3-5)

    private static String sourceLabel(OrderRefundTask task, Context context) {
        return switch (task.getSource()) {
            case CANCEL_REQUEST_APPROVED -> {
                OrderCancelRequest request = task.getSourceId() == null ? null
                        : context.cancelRequests().get(task.getSourceId());
                yield request == null ? "취소 요청 승인"
                        : request.isOperatorApproved() ? "취소 요청 운영자 승인"
                        : request.isAutoApproved() ? "취소 요청 자동 승인" : "취소 요청 승인";
            }
            case SELLER_DIRECT_CANCEL -> context.adminCancelledGroups().contains(task.getDeliveryGroup().getId())
                    ? "운영자 취소" : "브랜드 취소";
            case USER_CANCEL_BEFORE_PREPARE -> "결제완료 소비자 취소";
            case LOST_IN_TRANSIT -> "배송 분실 처리";
            case RETURN_COMPLETED -> "반송 완료";
            case CLAIM_RETURN_PASSED -> claimsOf(task, context).stream().anyMatch(c -> c.getRejectedAt() != null)
                    ? "반품 · 일부 반려" : "반품 검수 통과";
            case CLAIM_PAYMENT_CANCELLED -> {
                List<OrderClaim> claims = claimsOf(task, context);
                boolean exchange = claims.isEmpty()
                        || claims.get(0).getType() == showroomz.domain.order.type.ClaimType.EXCHANGE;
                boolean withdrawn = !claims.isEmpty() && claims.stream()
                        .allMatch(c -> c.getResult() == ClaimResult.CANCELLED);
                // 「교환 · 반려 재발송비」 명칭 폐기 — 「재발송 배송비」(1021 기-18 · 58 계획 5-15)
                String base = "재발송 배송비";
                yield withdrawn && exchange ? base + " · 교환 철회" : base;
            }
            case OPERATOR_REASON -> task.getReasonCode() == null ? "운영자 사유 환불" : task.getReasonCode().getLabel();
            case FREIGHT_REFUND -> task.isBankTransfer() ? "운임 환급 · 계좌 송금" : "운임 환급";
            case STALL_REFUND_CHOSEN -> "배송 조회 멈춤 · 소비자 환불 선택";
        };
    }

    private static String sourceRef(OrderRefundTask task, Context context) {
        if (task.getSourceId() == null) {
            return null;
        }
        return switch (task.getSource()) {
            case CANCEL_REQUEST_APPROVED -> "CRQ-" + task.getSourceId();
            case CLAIM_RETURN_PASSED, CLAIM_PAYMENT_CANCELLED, FREIGHT_REFUND -> claimsOf(task, context).stream()
                    .min(Comparator.comparing(OrderClaim::getId)).map(OrderClaim::claimNumber).orElse(null);
            case OPERATOR_REASON -> {
                OrderClaim claim = context.claimsById().get(task.getSourceId());
                yield claim != null ? claim.claimNumber() : "CLM-" + task.getSourceId();
            }
            default -> null;
        };
    }

    private static List<OrderClaim> claimsOf(OrderRefundTask task, Context context) {
        return task.getSourceId() == null ? List.of()
                : context.claimsByCollection().getOrDefault(task.getSourceId(), List.of());
    }

    private static Long collectionIdOf(OrderRefundTask task, Context context) {
        return switch (task.getSource()) {
            case CLAIM_RETURN_PASSED, CLAIM_PAYMENT_CANCELLED, FREIGHT_REFUND -> task.getSourceId();
            case OPERATOR_REASON -> {
                OrderClaim claim = task.getSourceId() == null ? null : context.claimsById().get(task.getSourceId());
                yield claim == null ? null : claim.getCollection().getId();
            }
            default -> null;
        };
    }

    /** 재발송비 청구의 운영자 문장 — 반려 이의 인용이 청구를 어떻게 정리했는지(41 보고 1번). */
    private AdminTransactionDto.RefundAdditionalPayment additionalPayment(OrderClaimCharge charge, OrderRefundTask task,
                                                                         String disputeDetail) {
        boolean dispute = task.getReasonCode() == OperatorRefundReason.DISPUTE_ACCEPTED
                && charge.getType() == ClaimChargeType.REJECT_RESHIP;
        String note = null;
        if (dispute) {
            note = switch (charge.getStatus()) {
                case REFUNDED -> "인용 시 결제 취소됨";
                case VOID -> disputeDetail != null && disputeDetail.contains("차감 환원")
                        ? "차감분 환원 — 환불액에 포함" : "재발송비 결제 요청은 인용 시 취소됨";
                case PAID -> "결제된 재발송비 — 같은 박스의 다른 반려 재발송에 쓰인다";
                default -> null;
            };
        }
        String claimPaymentStatus = charge.getPaidPaymentId() == null ? null
                : claimPaymentRepository.findById(charge.getPaidPaymentId()).map(p -> p.getStatus().name()).orElse(null);
        return new AdminTransactionDto.RefundAdditionalPayment(charge.getId(), charge.getType(),
                charge.getType() == ClaimChargeType.REJECT_RESHIP ? "반려 재발송비" : "교환 재발송비",
                charge.getAmount() == null ? 0 : charge.getAmount(), charge.getStatus(), charge.getStatus().getLabel(),
                note, charge.getPaidPaymentId(), claimPaymentStatus);
    }

    /** 결제 종류 — 적재 때 정한 값(V177). */
    private static String paymentKind(OrderRefundTask task) {
        return task.getPaymentKind() == null ? ORIGINAL : task.getPaymentKind().name();
    }

    /** 원래 결제의 부분 취소인가 — 적재 때 정한 값(V177). 결제 전액 취소의 하위주문 분할 기록은 거짓이다. */
    private static boolean partial(OrderRefundTask task, Payment payment) {
        return task.isPartialCancel();
    }

    private String paymentLabel(OrderRefundTask task, Payment payment, String paymentKind, boolean partial) {
        if (task.isBankTransfer()) {
            return "계좌 송금";
        }
        if (ADDITIONAL.equals(paymentKind)) {
            // 추가 결제는 원래 결제 테이블이 아니라 클레임 결제다 — 수단은 그 결제에서 읽는다.
            String method = task.getPaymentId() == null ? null : claimPaymentRepository.findById(task.getPaymentId())
                    .map(p -> p.getMethod() == null ? null : p.getMethod().getLabel()).orElse(null);
            return (method == null ? "결제" : method) + " · 추가";
        }
        if (payment == null) {
            return null;
        }
        return payment.getMethod().getLabel() + " · 원래" + (partial ? " 부분" : "");
    }

    private static String statusLabel(OrderRefundTask task) {
        if (task.isBankTransfer()) {
            // 계좌 송금은 집행이 아니라 운영자 송금 뒤 기록이다 — 대기 · 완료 문장이 다르다(1021 설계서 4-5 「송금 대기」).
            if (task.getStatus() == RefundTaskStatus.PENDING) {
                return "송금 대기";
            }
            if (task.getStatus() == RefundTaskStatus.DONE) {
                return "송금 완료";
            }
        }
        return switch (task.getStatus()) {
            case PENDING -> "환불 대기";
            case EXECUTING -> "환불 처리 중";
            case DONE -> "환불 완료";
            case FAILED -> "환불 실패";
            case VOID -> "환불 거절";
        };
    }

    private static String statusNote(OrderRefundTask task, Map<Long, String> names) {
        return switch (task.getStatus()) {
            case PENDING -> task.getOrigin() == RefundTaskOrigin.OPERATOR
                    ? "편입 " + KstDates.toKst(task.getCreatedAt()).format(NOTE_TIME) + " · " + names.getOrDefault(task.getRequestedBy(), "운영자")
                    : null;
            case EXECUTING -> "PG 응답 확인 중";
            case FAILED -> {
                String error = task.getLastError() == null ? "환불 실패" : task.getLastError();
                yield task.getAttempt() > 1 ? error + " · 재시도 " + (task.getAttempt() - 1) + "회 실패" : error;
            }
            case DONE -> task.getExecutedBy() == null ? null : task.isBankTransfer()
                    ? "송금 기록 " + names.getOrDefault(task.getExecutedBy(), "운영자")
                    : "처리 " + names.getOrDefault(task.getExecutedBy(), "운영자") + " · 재확인";
            case VOID -> "편입 철회";
        };
    }

    /** 「일시」 열 — 집행 대기 = 편입 · 실패 = 마지막 실패 · 완료 = 집행(39 설계서 3-1). */
    private static LocalDateTime displayAt(OrderRefundTask task) {
        return switch (task.getStatus()) {
            case PENDING, EXECUTING -> task.getCreatedAt();
            case FAILED, VOID -> task.getModifiedAt();
            case DONE -> task.getExecutedAt();
        };
    }

    private static boolean executable(OrderRefundTask task) {
        return task.isExecutable() && task.getPaymentId() != null;
    }

    /** [수동 완료 기록] — 계좌 송금 행은 [송금 완료 기록]으로만 닫는다. */
    private static boolean manuallyCompletable(OrderRefundTask task) {
        return task.isExecutable() && !task.isBankTransfer();
    }

    /** 이력이 이 큐 행의 것인가 — detail 의 환불번호 접두로 가른다(39 설계서 7-2 #5). */
    private static boolean belongsTo(String detail, OrderRefundTask task) {
        return detail != null && detail.startsWith(task.refundNo() + " ");
    }

    /** 거절 이력 「RFD-918 · 27,200원 · 사유」 의 사유만. */
    private static String rejectReason(String detail, OrderRefundTask task) {
        String rest = stripRefundNo(detail, task);
        int amountEnd = rest == null ? -1 : rest.indexOf("원 · ");
        return amountEnd < 0 ? rest : rest.substring(amountEnd + "원 · ".length());
    }

    private static String stripRefundNo(String detail, OrderRefundTask task) {
        String prefix = task.refundNo() + " · ";
        return detail != null && detail.startsWith(prefix) ? detail.substring(prefix.length()) : detail;
    }
}
