package showroomz.api.admin.contract.service;

import showroomz.domain.contract.entity.ContractTerminationRequest;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.api.common.sanction.SanctionHoldView;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.contract.dto.AdminContractDto.*;
import showroomz.api.seller.contract.service.ContractDetailAssembler;
import showroomz.domain.contract.entity.*;
import showroomz.domain.contract.repository.*;
import showroomz.domain.contract.type.*;
import showroomz.domain.contract.service.ContractTerminationPolicy;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.global.dto.PageResponse;
import showroomz.global.utils.KstDates;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminContractQueryService {
    private final AdminDuePolicy duePolicy;
    private final AdminContractAccess access;
    private final AdminContractRepository adminContracts;
    private final ContractRepository contracts;
    private final ContractItemRepository items;
    private final showroomz.api.common.product.service.ProductNoticeViews noticeViews;
    private final ContractHistoryRepository histories;
    private final ContractDocumentRepository documents;
    private final ContractResendRequestRepository resends;
    private final ContractDetailAssembler assembler;
    private final ContractDocumentStorage storage;
    private final ContractTerminationRequestRepository terminationRequests;
    private final showroomz.global.config.properties.ContractProperties contractProperties;
    private final ConnectionRepository connections;
    private final MessageThreadRepository threads;
    private final showroomz.domain.groupbuy.repository.GroupBuyRepository groupBuys;

    public PageResponse<ListItem> list(AdminContractTab tab, AdminContractQueue queue, String keyword, Long marketId, Long creatorId,
                                       AdminContractSort sort, Pageable page) {
        var result = adminContracts.search(tab, queue, keyword, marketId, creatorId, sort, page, LocalDateTime.now());
        Map<Long, Integer> itemCounts = new HashMap<>();
        if (!result.isEmpty()) items.countByContractIds(result.map(Contract::getId).getContent())
                .forEach(row -> itemCounts.put((Long) row[0], ((Long) row[1]).intValue()));
        LocalDateTime now = LocalDateTime.now();
        var terminations = terminationRequests.findPendingByContractIds(result.map(Contract::getId).getContent());
        // 공구 상태는 페이지 단위로 한 번에 읽는다(68 계획 · AG-24)
        List<Long> groupBuyIds = result.getContent().stream().map(Contract::getGroupBuyId).filter(java.util.Objects::nonNull).toList();
        Map<Long, showroomz.domain.groupbuy.type.GroupBuyStatus> groupBuyStatuses = new HashMap<>();
        if (!groupBuyIds.isEmpty()) groupBuys.findAllById(groupBuyIds).forEach(g -> groupBuyStatuses.put(g.getId(), g.getStatus()));
        return PageResponse.of(result.map(c -> {
            var groupBuyStatus = c.getGroupBuyId() == null ? null : groupBuyStatuses.get(c.getGroupBuyId());
            boolean closed = c.getStatus().isClosed() && c.getStatus() != ContractStatus.CONCLUDED;
            LocalDateTime due = dueAt(c, terminations.get(c.getId()));
            return new ListItem(c.getId(), c.getContractNumber(), c.getTitle(), c.getMarket().getMarketName(),
                    c.getCreator() == null ? null : c.getCreator().getShowroomName(), itemCounts.getOrDefault(c.getId(), 0),
                    c.getGroupBuyStartAt(), c.getGroupBuyEndAt(), c.getReviewRequestedAt(), c.getStatus(),
                    c.getStatus().getLabel(), c.getStatus().getTone(),
                    SanctionHoldView.forAdmin(c), due, AdminDuePolicy.isOverdue(due, now),
                    groupBuyStatus == null ? null : groupBuyStatus.name(), groupBuyStatus == null ? null : groupBuyStatus.getLabel(),
                    c.getEstablishedAt(), closed ? c.getStatus() : null, closed ? c.getStatus().getLabel() : null,
                    closed ? c.getClosedAt() : null, terminations.containsKey(c.getId()));
        }));
    }

    /**
     * 이 계약에서 운영자가 할 일의 기한(1226 AF-3 · AG-16) — 해지 요청이 있으면 그 기한(공구 시작이 빠르면 시작 시각), 검토 대기는 제출 +
     * 3영업일, 서명 진행 중은 서명 기한. 할 일이 없으면 null.
     */
    private LocalDateTime dueAt(Contract c, ContractTerminationRequest termination) {
        if (termination != null) {
            return duePolicy.terminationDueAt(termination.getRequestedAt(), c.getGroupBuyStartAt());
        }
        return switch (c.getStatus()) {
            case REVIEW_PENDING -> duePolicy.reviewDueAt(c.getReviewRequestedAt());
            case SIGNING -> c.getSignatureDeadlineAt();
            default -> null;
        };
    }

    public Summary summary() {
        LocalDateTime now = LocalDateTime.now();
        Map<ContractStatus, Long> counts = new EnumMap<>(ContractStatus.class);
        contracts.countAdminStatuses().forEach(row -> counts.put((ContractStatus) row[0], (Long) row[1]));
        Map<AdminContractTab, Long> tabs = new EnumMap<>(AdminContractTab.class);
        for (AdminContractTab tab : AdminContractTab.values()) {
            long count = tab == AdminContractTab.ALL ? counts.values().stream().mapToLong(Long::longValue).sum()
                    : tab == AdminContractTab.CLOSED ? List.of(ContractStatus.DECLINED, ContractStatus.EXPIRED, ContractStatus.CANCELED, ContractStatus.TERMINATED)
                        .stream().mapToLong(s -> counts.getOrDefault(s, 0L)).sum()
                    : counts.getOrDefault(ContractStatus.valueOf(tab.name()), 0L);
            tabs.put(tab, count);
        }
        Map<AdminContractQueue, Long> queues = new EnumMap<>(AdminContractQueue.class);
        for (AdminContractQueue queue : AdminContractQueue.values()) queues.put(queue, adminContracts.countQueue(queue, now));
        // 재발송 요청은 소통 스레드에서 끝난다 — 사이드바 「계약 관리」 배지 · 조치 필요 합에서 뺀다(01-contracts rev.8 ② · 58 계획 5-33)
        return new Summary(queues, tabs, queues.entrySet().stream().filter(e -> e.getKey() != AdminContractQueue.RESEND)
                .mapToLong(Map.Entry::getValue).sum());
    }

    /** 기한이 있는 큐의 계약들 — 어드민 홈 할 일. 기한 계산은 목록 · 상세와 같은 {@link #dueAt}이다. */
    public List<QueueItem> queueItems(AdminContractQueue queue, LocalDateTime now) {
        List<Contract> rows = adminContracts.findInQueue(queue, now);
        var terminations = queue == AdminContractQueue.TERMINATION
                ? terminationRequests.findPendingByContractIds(rows.stream().map(Contract::getId).toList())
                : Map.<Long, ContractTerminationRequest>of();
        return rows.stream().map(c -> {
            ContractTerminationRequest termination = terminations.get(c.getId());
            LocalDateTime enteredAt = switch (queue) {
                case SIGNATURE -> c.getSignatureDeadlineAt().minusHours(AdminContractRepository.SIGNATURE_CHECK_HOURS);
                case TERMINATION -> termination == null ? null : termination.getRequestedAt();
                default -> c.getReviewRequestedAt();
            };
            return new QueueItem(c.getId(), c.getTitle(), c.getMarket().getMarketName(),
                    c.getCreator() == null ? null : c.getCreator().getShowroomName(), enteredAt, dueAt(c, termination));
        }).toList();
    }

    public record QueueItem(Long contractId, String title, String brandName, String creatorName, LocalDateTime enteredAt,
                            LocalDateTime dueAt) {
    }

    /** 큐에서 가장 오래 기다린 건의 기준 시각 — 어드민 홈 대기 행의 경과(55 계획서 A1). 비면 null. */
    public LocalDateTime oldestInQueue(AdminContractQueue queue, LocalDateTime now) {
        return adminContracts.oldestInQueue(queue, now);
    }

    /**
     * 서명 기한 제안값(1021 설계서 1-7) — 공구 시작의 한국 날짜 N일 전 그날 지정 시각(KST) · 서버 시각. 이미 지났으면 제안하지 않는다.
     * 서버 날짜로 자르면 KST 오전에 시작하는 공구의 제안이 하루 밀렸다(58 계획 1-7).
     */
    LocalDateTime suggestedDeadline(Contract c, LocalDateTime now) {
        if (c.getGroupBuyStartAt() == null) {
            return null;
        }
        LocalDateTime suggested = KstDates.at(KstDates.toKstDate(c.getGroupBuyStartAt())
                        .minusDays(contractProperties.getSignatureDeadlineDaysBeforeStart()),
                contractProperties.getSignatureDeadlineSuggestTime());
        return suggested.isAfter(now) ? suggested : null;
    }

    public Detail detail(Long id) {
        Contract c = access.read(id);
        var shared = assembler.assemble(c);
        var history = histories.findByContractIdOrderByOccurredAtAscIdAsc(id);
        var docs = documents.findByContractIdInTypeOrder(id);
        var requests = resends.findByContractIdOrderByRequestedAtDescIdDesc(id);
        LocalDateTime now = LocalDateTime.now();
        ContractStatus status = c.getStatus();
        boolean signing = status == ContractStatus.SIGNING;
        boolean pending = status == ContractStatus.CONCLUSION_PENDING;
        boolean due = c.getSignatureDeadlineAt() != null && c.getSignatureDeadlineAt().isBefore(now);
        boolean signed = c.getBrandSignedAt() != null && c.getCreatorSignedAt() != null;
        boolean completeDocs = docs.stream().anyMatch(d -> d.getDocumentType() == ContractDocumentType.SIGNED_PDF)
                && docs.stream().anyMatch(d -> d.getDocumentType() == ContractDocumentType.AUDIT_TRAIL);
        var connection = c.getConnection() != null ? c.getConnection() : c.getCreator() == null ? null
                : connections.findConnectedPair(c.getMarket().getId(), c.getCreator().getId()).orElse(null);
        Long threadId = connection == null ? null : threads.findByConnectionAndKind(connection, ThreadKind.CONNECTION).map(t -> t.getId()).orElse(null);
        long minutes = c.getReviewRequestedAt() == null ? 0 : Math.max(0, Duration.between(c.getReviewRequestedAt(),
                c.getReviewApprovedAt() != null ? c.getReviewApprovedAt() : c.getReviewRejectedAt() != null ? c.getReviewRejectedAt() : now).toMinutes());
        List<Document> documentResponses = Arrays.stream(ContractDocumentType.values()).map(type -> {
            var d = docs.stream().filter(x -> x.getDocumentType() == type)
                    .filter(x -> type != ContractDocumentType.GENERATED_DRAFT || ContractDraftGenerator.matchesSubmission(x, c))
                    .findFirst().orElse(null);
            return d == null ? new Document(type, false, null, null, null, null, null, null)
                    : new Document(type, true, d.getOriginalName(), storage.download(d).downloadUrl(), d.getSizeBytes(),
                            d.getUploadedAt(), d.getSourceReviewRequestedAt(), d.getTemplateVersion());
        }).toList();
        var last = requests.isEmpty() ? null : requests.getFirst();
        return new Detail(new ContractInfo(id, c.getContractNumber(), c.getTitle(), status, status.getLabel(), status.getTone(),
                c.getGroupBuyStartAt(), c.getGroupBuyEndAt(), c.periodDays(),
                new Brand(c.getMarket().getId(), c.getMarket().getMarketName(), "/admin/brands/" + c.getMarket().getId(),
                        c.getMarket().getSeller() == null ? null : c.getMarket().getSeller().getEmail()),
                c.getCreator() == null ? null : new Creator(c.getCreator().getId(), c.getCreator().getShowroomName(),
                        "/admin/creators/" + c.getCreator().getId(), c.getCreator().getBusinessEmail()), threadId,
                SanctionHoldView.forAdmin(c), SanctionHoldView.deadlinePaused(c)),
                new Stepper(c.getReviewApprovedAt(), actor(history, ContractEventType.REVIEW_APPROVED), c.getSignatureRequestedAt(),
                        (c.getBrandSignedAt() == null ? 0 : 1) + (c.getCreatorSignedAt() == null ? 0 : 1), c.getConcludedAt(), actor(history, ContractEventType.CONCLUDED),
                        c.getEstablishedAt()),
                new Review(c.getReviewRequestedAt(), (minutes / 1440) + "일 " + (minutes % 1440 / 60) + "시간", c.getReviewApprovedAt(), c.getReviewRejectedAt(), shared.review().rejectReason()),
                new Signature(c.getSignatureRequestedAt(), c.getSignatureDeadlineAt(), c.getBrandSignedAt(), c.getCreatorSignedAt(), c.getSignatureAsOf(),
                        actor(history, ContractEventType.SIGNATURE_UPDATED), due ? Duration.between(c.getSignatureDeadlineAt(), now).toDays() : 0,
                        status == ContractStatus.REVIEW_PENDING ? suggestedDeadline(c, now) : null,
                        signing && due && SanctionHoldView.deadlinePaused(c)),
                shared.items(), shared.content(), shared.fixedFee(), shared.settlement(), shared.closure(),
                cancelRequest(c, history), terminationRequest(c), termination(c, history), documentResponses,
                // 미처리 건수는 처리할 수 있을 때(서명 진행 중)만 센다 — 목록의 재발송 큐와 같은 정의다.
                new Resend(signing ? requests.stream().filter(r -> !r.isHandled()).count() : 0,
                        last == null ? null : last.getRequestedAt(), last == null ? null : last.getRequesterType()),
                groupBuy(c),
                new Permissions(status == ContractStatus.REVIEW_PENDING, status == ContractStatus.REVIEW_PENDING,
                        signing || pending, pending && signed && completeDocs, signing && due, signing, pending,
                        ContractStatus.ADMIN_CANCELABLE.contains(status),
                        pending && signed && completeDocs,
                        ContractTerminationPolicy.isTerminable(c, c.getGroupBuyId() == null ? null
                                : groupBuys.findById(c.getGroupBuyId()).orElse(null))),
                history.stream().map(h -> new History(h.getEventType(), h.getActorType(), h.getActorId(), h.getActorDisplayName(), h.getDetail(), h.getOccurredAt())).toList(), c.getVersion(),
                productNotices(id), warnings(c.getWarningFlags()));
    }

    /** 저장된 주의 항목(쉼표로 이은 코드)을 읽는다 — 모르는 코드는 건너뛴다(68 계획 · AG-17). */
    static List<Warning> warnings(String flags) {
        if (flags == null || flags.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(flags.split("[,\\s]+")).filter(code -> !code.isBlank())
                .flatMap(code -> java.util.Arrays.stream(showroomz.domain.contract.type.ContractWarningCode.values())
                        .filter(w -> w.getCode().equalsIgnoreCase(code.trim())).limit(1))
                .map(w -> new Warning(w.getCode(), w.getMessage()))
                .toList();
    }

    private List<ProductNotice> productNotices(Long contractId) {
        return items.findWithProductByContractIds(List.of(contractId)).stream()
                .map(showroomz.domain.contract.entity.ContractItem::getProduct).filter(java.util.Objects::nonNull)
                .map(p -> new ProductNotice(p.getProductId(), p.getName(),
                        showroomz.api.common.product.service.CategoryPaths.names(p.getCategory()),
                        p.getNoticeType().getLabel(), p.isNoticeTypeOverridden(), noticeViews.items(p)))
                .toList();
    }

    /**
     * 운영자 취소의 요청·처리(28-1 수정계획 1-5). 요청자 이름은 저장하지 않고 지금 이름을 읽는다 — 같은 화면의
     * {@code contract.brand.name}·{@code contract.creator.name}과 어긋나지 않게 하기 위해서다(미결 ③).
     */
    private CancelRequestInfo cancelRequest(Contract c, List<ContractHistory> history) {
        if (c.getStatus() != ContractStatus.CANCELED || c.getCloseActorType() != ContractActorType.ADMIN) return null;
        ContractActorType type = c.getCancelRequesterType();
        String name = type == ContractActorType.SELLER ? c.getMarket().getMarketName()
                : type == ContractActorType.CREATOR && c.getCreator() != null ? c.getCreator().getShowroomName()
                : null;
        ContractCancelRequestChannel channel = c.getCancelRequestChannel();
        return new CancelRequestInfo(type, name, channel, channel == null ? null : channel.getLabel(),
                c.getCancelRequestedAt(), c.getClosedAt(), actor(history, ContractEventType.CANCELED));
    }

    /** 처리 대기 중인 해지 요청(1021 설계서 1-4) — 요청자 이름은 지금 이름. */
    private TerminationRequestInfo terminationRequest(Contract c) {
        return terminationRequests.findPending(c.getId())
                .map(r -> new TerminationRequestInfo(r.getId(), r.getRequesterType(), partyName(c, r.getRequesterType()),
                        r.getReasonCode().name(), r.getReasonCode().getLabel(), r.getMemo(), r.getRequestedAt(),
                        r.getConsentCardId(), dueAt(c, r), AdminDuePolicy.isOverdue(dueAt(c, r), LocalDateTime.now())))
                .orElse(null);
    }

    /** 해지 결과(B7) — 해지된 계약만. 처리한 요청이 있으면 요청자 · 요청 사유를 함께. */
    private TerminationInfo termination(Contract c, List<ContractHistory> history) {
        if (c.getStatus() != ContractStatus.TERMINATED) return null;
        var handled = terminationRequests.findFirstByContract_IdOrderByRequestedAtDescIdDesc(c.getId())
                .filter(r -> r.getStatus() == ContractTerminationRequestStatus.HANDLED).orElse(null);
        return new TerminationInfo(c.getClosedAt(), c.getCloseReasonCode(),
                ContractCloseReasonLabels.labelOf(c.getCloseReasonCode()), c.getCloseReasonMemo(),
                handled == null ? null : handled.getRequesterType(),
                handled == null ? null : partyName(c, handled.getRequesterType()),
                handled == null ? null : handled.getReasonCode().getLabel(),
                handled == null ? null : handled.getMemo(),
                actor(history, ContractEventType.TERMINATED), c.getGroupBuyId() != null);
    }

    private static String partyName(Contract c, ContractActorType type) {
        return type == ContractActorType.SELLER ? c.getMarket().getMarketName()
                : type == ContractActorType.CREATOR && c.getCreator() != null ? c.getCreator().getShowroomName() : null;
    }

    /** 체결 트랜잭션이 만든 공구(공구 설계서 2-1). 체결 전에는 id·번호·상태 모두 null이다. */
    private GroupBuy groupBuy(Contract c) {
        if (c.getGroupBuyId() == null) return new GroupBuy(null, null, null, null, null);
        return groupBuys.findById(c.getGroupBuyId())
                .map(g -> new GroupBuy(g.getId(), g.getGroupBuyNumber(), g.getStatus().name(), g.getStatus().getLabel(), g.getStatus().getTone()))
                .orElse(new GroupBuy(c.getGroupBuyId(), null, null, null, null));
    }

    private String actor(List<ContractHistory> entries, ContractEventType type) {
        return entries.reversed().stream().filter(h -> h.getEventType() == type).map(ContractHistory::getActorDisplayName)
                .filter(Objects::nonNull).findFirst().orElse(null);
    }
}
