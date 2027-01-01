package showroomz.api.admin.thread.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.admin.contract.service.AdminContractBoardService;
import showroomz.api.admin.groupbuy.service.AdminGroupBuyTodoReader;
import showroomz.api.admin.groupbuy.type.BeforeOpenStep;
import showroomz.api.admin.thread.dto.AdminThreadDto.Ongoing;
import showroomz.api.admin.thread.dto.AdminThreadDto.OngoingItem;
import showroomz.api.common.settlement.service.SettlementPartyViews;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.changerequest.type.ChangeRequestStatus;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractTerminationRequestRepository;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyAdminSuspension;
import showroomz.domain.groupbuy.entity.GroupBuyPost;
import showroomz.domain.groupbuy.repository.GroupBuyAdminSuspensionRepository;
import showroomz.domain.groupbuy.repository.GroupBuyPostRepository;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.AdminGroupBuyQueue;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.brand.repository.BrandWithdrawalRequestRepository;
import showroomz.domain.member.common.type.MemberWithdrawalStatus;
import showroomz.domain.member.creator.repository.CreatorWithdrawalRequestRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.repository.SettlementRepository;
import showroomz.domain.settlement.type.PayoutBlockReason;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 채널 정보의 「진행 중」 목록(68 계획 · AJ-55) — 그 회원의 요청 · 계약 · 공구 · 정산을 상대 · 지금 단계 · 기한으로 묶는다. 단계 판정과 기한은 각
 * 관리 화면이 쓰는 것을 그대로 부른다(계약 보드 · 공구 처리할 일 · 오픈 전 단계 · 지급 행) — 여기서 다시 계산하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AdminChannelOngoingReader {

    private static final Set<String> SUSPENDED_PAYOUT =
            Set.of(PayoutBlockReason.BRAND_SUSPENDED.name(), PayoutBlockReason.CREATOR_SUSPENDED.name());

    private final ChangeRequestRepository changeRequests;
    private final BrandWithdrawalRequestRepository brandWithdrawals;
    private final CreatorWithdrawalRequestRepository creatorWithdrawals;
    private final AdminContractBoardService contractBoard;
    private final ContractTerminationRequestRepository terminationRequests;
    private final GroupBuyRepository groupBuys;
    private final GroupBuyPostRepository groupBuyPosts;
    private final GroupBuyAdminSuspensionRepository adminSuspensions;
    private final AdminGroupBuyTodoReader groupBuyTodos;
    private final SettlementRepository settlements;
    private final SettlementAdjustmentRepository adjustments;
    private final SettlementPartyViews settlementViews;
    private final AdminDuePolicy duePolicy;

    public Ongoing ofBrand(Long marketId) {
        LocalDateTime now = LocalDateTime.now();
        List<OngoingItem> requests = new ArrayList<>(changeRequests
                .findByMarket_IdAndStatusOrderByRequestedAtAsc(marketId, ChangeRequestStatus.PENDING).stream()
                .map(this::request).toList());
        brandWithdrawals.findFirstByMarketIdAndStatusOrderByRequestedAtDesc(marketId, MemberWithdrawalStatus.PENDING)
                .ifPresent(r -> requests.add(withdrawal(r.getId(), r.getRequestedAt())));
        return new Ongoing(sorted(requests), contracts(marketId, null, now), groupBuys(marketId, null, now),
                settlements(marketId, null));
    }

    public Ongoing ofCreator(Long creatorId) {
        LocalDateTime now = LocalDateTime.now();
        List<OngoingItem> requests = new ArrayList<>(changeRequests
                .findByCreator_IdAndStatusOrderByRequestedAtAsc(creatorId, ChangeRequestStatus.PENDING).stream()
                .map(this::request).toList());
        creatorWithdrawals.findFirstByCreatorIdAndStatusOrderByRequestedAtDesc(creatorId, MemberWithdrawalStatus.PENDING)
                .ifPresent(r -> requests.add(withdrawal(r.getId(), r.getRequestedAt())));
        return new Ongoing(sorted(requests), contracts(null, creatorId, now), groupBuys(null, creatorId, now),
                settlements(null, creatorId));
    }

    /** 「두 사람의 공구」(AJ-56) — 계약 · 공구 · 정산을 한 목록으로. 정산은 어느 쪽이든 지급하지 않은 것을 브랜드 몫 기준으로 적는다. */
    public List<OngoingItem> ofPair(Long marketId, Long creatorId) {
        LocalDateTime now = LocalDateTime.now();
        return java.util.stream.Stream.of(contracts(marketId, creatorId, now), groupBuys(marketId, creatorId, now),
                        settlements(marketId, creatorId)).flatMap(List::stream)
                .map(i -> new OngoingItem(i.id(), i.title(), null, i.stage(), i.stageLabel(), i.dueAt(), i.payDate(), i.note())).toList();
    }

    // ------------------------------------------------------------------ 요청

    private OngoingItem request(ChangeRequest request) {
        String label = switch (request.getType()) {
            case BUSINESS_INFO -> "사업자 정보 변경 요청";
            case SETTLEMENT_ACCOUNT, CREATOR_ACCOUNT -> "정산 계좌 변경 요청";
            case TO_BUSINESS, TO_INDIVIDUAL -> "사업자 구분 변경 요청";
            case CREATOR_TAX_TYPE -> "과세유형 변경 요청";
        };
        return new OngoingItem(request.getId(), label, null, request.getType().name(), null,
                duePolicy.reviewDueAt(request.getRequestedAt()), null, null);
    }

    private OngoingItem withdrawal(Long requestId, LocalDateTime requestedAt) {
        return new OngoingItem(requestId, "탈퇴 신청", null, "WITHDRAWAL", null, duePolicy.reviewDueAt(requestedAt), null, null);
    }

    // ------------------------------------------------------------------ 계약

    private List<OngoingItem> contracts(Long marketId, Long creatorId, LocalDateTime now) {
        return contractBoard.openOf(marketId, creatorId, now).stream().map(open -> {
            Contract contract = open.contract();
            boolean termination = "TERMINATION".equals(open.kind());
            String stage = termination ? "TERMINATION" : contract.getStatus().name();
            String label = termination ? "해지 요청" : switch (contract.getStatus()) {
                case SIGNING -> "서명 대기";
                default -> contract.getStatus().getLabel();
            };
            String counterpart = marketId == null ? contract.getMarket().getMarketName()
                    : contract.getCreator() == null ? null : contract.getCreator().getShowroomName();
            return new OngoingItem(contract.getId(), contract.getTitle(), counterpart, stage, label,
                    // 공구 생성 대기의 기한(공구 시작)은 계약 관리의 처리 기한이라 채널에는 내리지 않는다(시안 20a A9).
                    "CONCLUSION".equals(open.kind()) ? null : open.dueAt(), null, pausedBy(open));
        }).toList();
    }

    private static String pausedBy(AdminContractBoardService.Open open) {
        if (!"PAUSED".equals(open.kind())) {
            return null;
        }
        return switch (open.suspendedParty() == null ? "" : open.suspendedParty()) {
            case "BRAND" -> "브랜드 정지로 멈춤";
            case "CREATOR" -> "인플루언서 정지로 멈춤";
            case "BOTH" -> "양쪽 정지로 멈춤";
            default -> "이용 정지로 멈춤";
        };
    }

    // ------------------------------------------------------------------ 공구

    private List<OngoingItem> groupBuys(Long marketId, Long creatorId, LocalDateTime now) {
        List<GroupBuy> active = groupBuys.findOfMemberByStatuses(marketId, creatorId, GroupBuyStatus.ACTIVE);
        if (active.isEmpty()) {
            return List.of();
        }
        List<Long> ids = active.stream().map(GroupBuy::getId).toList();
        // 한 공구에 처리할 일이 둘이면 기한이 이른 것 — 읽기가 기한 순이다.
        Map<Long, AdminGroupBuyTodoReader.Row> todos = new HashMap<>();
        groupBuyTodos.read(null, now).forEach(row -> todos.putIfAbsent(row.groupBuy().getId(), row));
        Map<Long, GroupBuyPost> posts = groupBuyPosts.findByGroupBuyIds(ids).stream()
                .collect(Collectors.toMap(post -> post.getGroupBuy().getId(), Function.identity(), (a, b) -> a));
        Map<Long, LocalDateTime> suspendAt = new HashMap<>();
        for (GroupBuyAdminSuspension suspension : adminSuspensions.findNoticedByGroupBuyIds(ids)) {
            suspendAt.putIfAbsent(suspension.getGroupBuy().getId(), suspension.getExecuteScheduledAt());
        }
        Set<Long> terminating = terminationRequests
                .findPendingByContractIds(active.stream().map(g -> g.getContract().getId()).toList()).keySet();
        return sorted(active.stream().map(groupBuy -> {
            String counterpart = marketId == null ? groupBuy.getMarket().getMarketName() : groupBuy.getCreator().getShowroomName();
            GroupBuyPost post = posts.get(groupBuy.getId());
            Stage stage = groupBuyStage(groupBuy, todos.get(groupBuy.getId()), post,
                    terminating.contains(groupBuy.getContract().getId()), suspendAt.get(groupBuy.getId()));
            return new OngoingItem(groupBuy.getId(), groupBuy.getContract().getTitle(), counterpart, stage.code(), stage.label(),
                    stage.dueAt(), null, null);
        }).toList());
    }

    private record Stage(String code, String label, LocalDateTime dueAt) {
    }

    private static Stage groupBuyStage(GroupBuy groupBuy, AdminGroupBuyTodoReader.Row todo, GroupBuyPost post, boolean terminating,
                                       LocalDateTime suspendAt) {
        if (todo != null && todo.kind() != AdminGroupBuyQueue.OPEN_REVIEW) {
            return new Stage(todo.kind().name(), todo.kind().getLabel(), todo.dueAt());
        }
        BeforeOpenStep step = BeforeOpenStep.of(groupBuy, post, terminating);
        if (step != null) {
            return new Stage(step.name(), step.getLabel(), todo == null || step != BeforeOpenStep.OPEN_APPROVAL ? null : todo.dueAt());
        }
        if (groupBuy.getStatus() == GroupBuyStatus.SUSPENSION_SCHEDULED) {
            return new Stage(groupBuy.getStatus().name(), groupBuy.getStatus().getLabel(), suspendAt);
        }
        return post != null && post.isHidden() ? new Stage("POST_HIDDEN", "노출 중지", groupBuy.getEndAt())
                : new Stage("SELLING", "판매 중", groupBuy.getEndAt());
    }

    // ------------------------------------------------------------------ 정산 — 그 회원의 몫을 아직 지급하지 않은 것

    private List<OngoingItem> settlements(Long marketId, Long creatorId) {
        List<Settlement> unpaid = settlements.findUnpaidOf(marketId, creatorId);
        if (unpaid.isEmpty()) {
            return List.of();
        }
        List<Long> ids = unpaid.stream().map(Settlement::getId).toList();
        Map<Long, Map<SettlementPayee, SettlementPayout>> payouts = settlementViews.payoutsOf(ids);
        Map<Long, LocalDateTime> deadlines = adjustments.findBySettlementIdIn(ids).stream()
                .collect(Collectors.toMap(SettlementAdjustment::getSettlementId, SettlementAdjustment::getDeadlineAt, (a, b) -> a));
        SettlementPayee payee = marketId == null ? SettlementPayee.CREATOR : SettlementPayee.BRAND;
        List<OngoingItem> items = new ArrayList<>();
        for (Settlement settlement : unpaid) {
            SettlementPayout payout = payouts.getOrDefault(settlement.getId(), Map.of()).get(payee);
            if (payout != null && payout.getStatus().isSettled()) {
                continue;
            }
            items.add(settlement(settlement, payout, marketId == null ? settlement.getMarket().getMarketName()
                    : settlement.getCreator().getShowroomName(), deadlines.get(settlement.getId())));
        }
        return items;
    }

    private static OngoingItem settlement(Settlement settlement, SettlementPayout payout, String counterpart, LocalDateTime deadline) {
        String code;
        String label;
        LocalDateTime dueAt = null;
        LocalDate payDate = null;
        SettlementStatus status = settlement.getStatus();
        if (status == SettlementStatus.REVIEWING || status == SettlementStatus.ADJUSTING) {
            code = status.name();
            label = status.getLabel();
            dueAt = status == SettlementStatus.ADJUSTING ? deadline : null;
        } else if (payout == null) {
            code = "BEFORE_PAYOUT";
            label = "지급 전";
        } else if (payout.getStatus() == PayoutStatus.BLOCKED && SUSPENDED_PAYOUT.contains(String.valueOf(payout.getFailCode()))) {
            code = "PAYOUT_PAUSED";
            label = "지급 멈춤";
        } else {
            switch (payout.getStatus()) {
                case SCHEDULED, REQUESTED, FAILED -> {
                    code = payout.getStatus().name();
                    label = payout.getStatus().getLabel();
                    payDate = payout.getStatus() == PayoutStatus.FAILED ? null : payout.getDueDate();
                }
                default -> {
                    code = "BEFORE_PAYOUT";
                    label = "지급 전";
                }
            }
        }
        return new OngoingItem(settlement.getId(), settlement.getContract().getTitle(), counterpart, code, label, dueAt, payDate, null);
    }

    private static List<OngoingItem> sorted(List<OngoingItem> items) {
        return items.stream().sorted(Comparator.comparing(OngoingItem::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(OngoingItem::id)).toList();
    }
}
