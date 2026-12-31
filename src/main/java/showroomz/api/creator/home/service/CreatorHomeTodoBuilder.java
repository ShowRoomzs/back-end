package showroomz.api.creator.home.service;

import showroomz.domain.groupbuy.service.GroupBuyPostDeadline;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.creator.home.dto.CreatorHomeDto;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyExtensionRequest;
import showroomz.domain.groupbuy.entity.GroupBuyPost;
import showroomz.domain.groupbuy.repository.GroupBuyExtensionRequestRepository;
import showroomz.domain.groupbuy.repository.GroupBuyPostRepository;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.GroupBuyPostStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.domain.settlement.adjustment.service.SettlementAdjustmentReader;
import showroomz.domain.settlement.adjustment.type.AdjustmentTurn;
import showroomz.domain.settlement.adjustment.type.SettlementParty;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementTaxDocument;
import showroomz.domain.settlement.repository.SettlementTaxDocumentRepository;
import showroomz.domain.settlement.type.TaxDocumentStatus;
import showroomz.global.config.properties.MemberProperties;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 스튜디오 홈 할 일(1017 설계서 5-1) — 할 일 한 건 = 카드 한 장 · 버튼 하나. 정렬 · 문구 · 정지 중 막힘을 서버가 정한다
 * (H1 · H2 · H4 · H5 에서 같은 카드가 같은 말을 해야 한다).
 *
 * <p>정렬 — 세금계산서 「지급 대기」 맨 위 → 기한(게시물 작성 · 재등록은 오픈일) 이른 순 → 기한 없는 일 → 연결 요청 맨 아래.
 * 정지 중에도 할 일을 숨기지 않는다 — 막히는 카드만 {@code blocked}(연결 수락 · 게시물 등록 · 재등록).
 * 연장 응답 카드는 거절이 허용되므로 {@code blocked} 를 두지 않고 {@code extra.acceptBlocked} 로 수락만 막는다(55 계획서 S9 · 1017 H5).
 * 계약 서명 · 세금계산서 · 숨김 게시물 수정은 그대로 할 수 있다(진행 중 공구를 지키는 일).
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorHomeTodoBuilder {

    static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM.dd");
    static final String TAX_INVOICE_ISSUE = "TAX_INVOICE_ISSUE";
    static final String CONTRACT_SIGN = "CONTRACT_SIGN";
    static final String EXTENSION_RESPOND = "EXTENSION_RESPOND";
    static final String GROUP_BUY_POST_WRITE = "GROUP_BUY_POST_WRITE";
    static final String GROUP_BUY_POST_RESUBMIT = "GROUP_BUY_POST_RESUBMIT";
    static final String GROUP_BUY_POST_HIDDEN_FIX = "GROUP_BUY_POST_HIDDEN_FIX";
    static final String CONNECTION_REQUESTS = "CONNECTION_REQUESTS";
    static final String SETTLEMENT_ADJUSTMENT_RESPOND = "SETTLEMENT_ADJUSTMENT_RESPOND";
    static final String PROPOSAL_RESPOND = "PROPOSAL_RESPOND";
    static final String PROPOSAL_ACCEPT_BLOCKED = "제안 수락은 정지 해제 후 할 수 있어요";
    static final String EXTENSION_ACCEPT_BLOCKED = "연장 수락은 정지 해제 후 할 수 있어요";
    /** 게시물 할 일을 볼 공구 — 작성 · 재등록은 준비중, 숨김 수정은 준비완료 · 진행중(공구 GNB 배지 판정과 같다). */
    static final EnumSet<GroupBuyStatus> POST_TODO_STATUSES =
            EnumSet.of(GroupBuyStatus.PREPARING, GroupBuyStatus.READY, GroupBuyStatus.IN_PROGRESS);

    private final SettlementTaxDocumentRepository taxDocumentRepository;
    private final ContractRepository contractRepository;
    private final GroupBuyExtensionRequestRepository extensionRequestRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final GroupBuyPostRepository groupBuyPostRepository;
    private final showroomz.domain.groupbuy.repository.GroupBuyPostRevisionRepository groupBuyPostRevisionRepository;
    private final ConnectionRepository connectionRepository;
    private final MemberProperties memberProperties;
    private final GroupBuyPostDeadline postDeadline;
    private final SettlementAdjustmentReader adjustmentReader;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final ProposalSendRepository proposalSendRepository;
    private final ProposalSnapshotRepository proposalSnapshotRepository;
    private final MarketRepository marketRepository;

    public List<CreatorHomeDto.Todo> build(Creator creator, LocalDateTime now) {
        boolean suspended = creator.isSuspended();
        List<CreatorHomeDto.Todo> todos = new ArrayList<>(taxInvoices(creator.getId()));

        List<Dated> dated = new ArrayList<>();
        List<CreatorHomeDto.Todo> undated = new ArrayList<>();
        for (Contract contract : contractRepository.findCreatorSignatureTodos(creator.getId())) {
            dated.add(new Dated(contract.getSignatureDeadlineAt(), contractSign(contract)));
        }
        for (GroupBuyExtensionRequest request : extensionRequestRepository.findPendingForCreator(creator.getId(), now)) {
            dated.add(new Dated(request.getGroupBuy().getEndAt(), extensionRespond(request, suspended)));
        }
        postTodos(creator.getId(), suspended && memberProperties.getSanction().isBlockGroupBuyPost(), now, dated, undated);
        for (Dated adjustment : adjustmentResponds(creator.getId())) {
            dated.add(adjustment);
        }
        dated.addAll(proposalResponds(creator.getId(), suspended, now));

        dated.sort(Comparator.comparing(Dated::sortKey, Comparator.nullsLast(Comparator.naturalOrder())));
        dated.forEach(d -> todos.add(d.todo()));
        todos.addAll(undated);
        CreatorHomeDto.Todo connections = connectionRequests(creator, suspended, now);
        if (connections != null) {
            todos.add(connections);
        }
        return todos;
    }

    // ------------------------------------------------------------------ 세금계산서(H4)

    private List<CreatorHomeDto.Todo> taxInvoices(Long creatorId) {
        List<CreatorHomeDto.Todo> todos = new ArrayList<>();
        for (Object[] row : taxDocumentRepository.findCreatorInvoicesToInput(creatorId)) {
            SettlementTaxDocument document = (SettlementTaxDocument) row[0];
            Settlement settlement = (Settlement) row[1];
            String groupBuyName = (String) row[2];
            boolean rejected = document.getStatus() == TaxDocumentStatus.REJECTED;
            // 간이과세자(발급 불가) — 현금영수증(12-10 2-2) · 확인은 브랜드가 한다.
            boolean cashReceipt = document.getType() == showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT;
            String evidence = cashReceipt ? "현금영수증" : "세금계산서";
            LocalDateTime confirmedAt = settlement.getConfirmedAt();
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("settlementId", settlement.getId());
            extra.put("groupBuyName", groupBuyName);
            extra.put("confirmedAt", confirmedAt);
            extra.put("amount", settlement.getCreatorPayoutAmount());
            extra.put("rejected", rejected);
            extra.put("evidenceType", settlement.getEvidenceTypeOrDefault().name());
            String description = rejected
                    ? (cashReceipt ? "현금영수증이" : "세금계산서가") + " 반려됐어요 · 반려 사유를 확인하고 다시 올려 주세요"
                    : (confirmedAt == null || cashReceipt ? "" : KstDates.toKst(confirmedAt).format(MONTH_DAY) + " 정산 자동 확정 · ")
                    + (cashReceipt ? "리워드가 지급됐어요. 브랜드 사업자번호로 지출증빙용 현금영수증을 발급해 파일을 올려 주세요"
                    : "브랜드 앞으로 세금계산서를 발행해 파일을 올리면 확인 후 지급돼요");
            // 현금영수증 제출 기한(1222 S-4) — 아직 올리지 않은 건만. 반려 건은 기한을 다시 세지 않는다.
            boolean awaitingFirst = cashReceipt && !rejected && document.getDueDate() != null;
            String dueLabel = !cashReceipt ? "지급 대기" : !awaitingFirst ? "지급 완료"
                    : document.isSubmitOverdue(KstDates.today()) ? SettlementTaxDocument.SUBMIT_OVERDUE_LABEL
                    : document.getDueDate().format(MONTH_DAY) + "까지";
            todos.add(new CreatorHomeDto.Todo(TAX_INVOICE_ISSUE,
                    awaitingFirst ? KstDates.endOfDay(document.getDueDate()) : null, dueLabel, evidence + " 발행 · " + groupBuyName,
                    description, rejected ? "다시 올리기" : "파일 올리기",
                    new CreatorHomeDto.Target("SETTLEMENT", settlement.getId()), null, extra));
        }
        return todos;
    }

    // ------------------------------------------------------------------ 계약 서명 · 연장 응답

    /** 서명은 정지 중에도 허용 — 체결 보류 중이면 기한이 멈춰 있어 「보류 중」으로 적는다. */
    private static CreatorHomeDto.Todo contractSign(Contract contract) {
        boolean brandSigned = contract.getBrandSignedAt() != null;
        String brandName = contract.getMarket().getMarketName();
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("brandSigned", brandSigned);
        extra.put("brandName", brandName);
        String dueLabel = contract.isHeldBySanction() ? "보류 중"
                : contract.getSignatureDeadlineAt() == null ? null
                : "서명 기한 " + KstDates.toKst(contract.getSignatureDeadlineAt()).format(MONTH_DAY);
        String description = brandSigned
                ? brandName + " 브랜드가 서명했어요 · 메일 · 문자로 받은 링크에서 서명해 주세요"
                : "메일 · 문자로 받은 링크에서 서명해 주세요";
        return new CreatorHomeDto.Todo(CONTRACT_SIGN, contract.getSignatureDeadlineAt(), dueLabel,
                "계약 서명 · " + contract.getTitle(), description, "계약 보기",
                new CreatorHomeDto.Target("CONTRACT", contract.getId()), null, extra);
    }

    /**
     * 응답 기한 = 공구 종료 전. 정지 중에는 수락만 막힌다 — 거절은 허용되므로(SanctionScopeIntegrationTest) 카드 버튼은 막지 않는다
     * ({@code blocked = null}). 수락 버튼만 {@code extra.acceptBlocked} · {@code acceptBlockedMessage} 로 끈다(55 계획서 S9).
     */
    private static CreatorHomeDto.Todo extensionRespond(GroupBuyExtensionRequest request, boolean suspended) {
        GroupBuy groupBuy = request.getGroupBuy();
        String brandName = groupBuy.getMarket().getMarketName();
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("extensionDays", request.getExtensionDays());
        extra.put("brandName", brandName);
        extra.put("acceptBlocked", suspended);
        if (suspended) {
            extra.put("acceptBlockedMessage", EXTENSION_ACCEPT_BLOCKED);
        }
        return new CreatorHomeDto.Todo(EXTENSION_RESPOND, groupBuy.getEndAt(),
                "응답 기한 " + KstDates.toKst(groupBuy.getEndAt()).format(MONTH_DAY), "연장 요청 응답 · " + groupBuy.getContract().getTitle(),
                brandName + " 브랜드가 " + request.getExtensionDays() + "일 연장을 요청했어요 · 공구 종료 전에 응답해 주세요",
                "응답하기", new CreatorHomeDto.Target("GROUP_BUY", groupBuy.getId()), null, extra);
    }

    // ------------------------------------------------------------------ 정산 조정 응답(통합 요청 C7)

    /**
     * 내가 당사자이고 내 차례(MY_TURN)인 열린 조정마다 한 장 — 합의 기한(개설 + 10영업일)을 넘기면 원래 금액으로 확정된다. 정지 중에도
     * 보이고 막지 않는다(진행 중 정산을 지키는 일).
     */
    private List<Dated> adjustmentResponds(Long creatorId) {
        List<SettlementAdjustmentReader.AdjustmentSummary> mine = adjustmentReader.findOpenByCreatorId(creatorId).stream()
                .filter(a -> SettlementAdjustmentReader.turnFor(a, SettlementParty.CREATOR) == AdjustmentTurn.MY_TURN)
                .toList();
        if (mine.isEmpty()) {
            return List.of();
        }
        Map<Long, GroupBuy> groupBuys = groupBuyRepository.findAllById(
                        mine.stream().map(SettlementAdjustmentReader.AdjustmentSummary::groupBuyId).distinct().toList())
                .stream().collect(Collectors.toMap(GroupBuy::getId, Function.identity()));
        List<Dated> cards = new ArrayList<>();
        for (SettlementAdjustmentReader.AdjustmentSummary a : mine) {
            GroupBuy groupBuy = groupBuys.get(a.groupBuyId());
            String groupBuyName = groupBuy == null || groupBuy.getContract() == null ? a.settlementNumber()
                    : groupBuy.getContract().getTitle();
            String brandName = groupBuy == null || groupBuy.getMarket() == null ? null : groupBuy.getMarket().getMarketName();
            Long proposed = a.latestProposal() == null ? null : a.latestProposal().rewardAmount();
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("adjustmentId", a.adjustmentId());
            extra.put("settlementId", a.settlementId());
            extra.put("groupBuyName", groupBuyName);
            extra.put("brandName", brandName);
            extra.put("proposedAmount", proposed);
            extra.put("originalAmount", a.originalRewardAmount());
            String description = (brandName == null ? "브랜드" : brandName + " 브랜드")
                    + (proposed == null ? "가 정산 조정을 요청했어요" : String.format("가 리워드 %,d원을 제안했어요", proposed))
                    + " · 기한 안에 합의하지 않으면 원래 금액으로 확정돼요";
            cards.add(new Dated(a.deadlineAt(), new CreatorHomeDto.Todo(SETTLEMENT_ADJUSTMENT_RESPOND, a.deadlineAt(),
                    "합의 기한 " + KstDates.toKst(a.deadlineAt()).format(MONTH_DAY), "정산 조정 응답 · " + groupBuyName,
                    description, "응답하기", new CreatorHomeDto.Target("THREAD", a.threadId()), null, extra)));
        }
        return cards;
    }

    // ------------------------------------------------------------------ 공구 게시물

    /** 게시물을 쓰거나 다시 올려야 하는 준비중 공구인가 — 홈 달력도 이 판정을 쓴다. */
    static boolean needsPost(GroupBuy groupBuy, GroupBuyPostStatus postStatus) {
        return groupBuy.getStatus() == GroupBuyStatus.PREPARING && (postStatus == GroupBuyPostStatus.NOT_WRITTEN
                || postStatus == GroupBuyPostStatus.WRITING || postStatus == GroupBuyPostStatus.REJECTED);
    }

    /** 작성 · 재등록의 기한은 등록 마감일 23:59 — 마감이 지나면 할 일에서 뺀다(1226 AK-7). */
    private void postTodos(Long creatorId, boolean postBlocked, LocalDateTime now, List<Dated> dated,
                           List<CreatorHomeDto.Todo> undated) {
        List<GroupBuy> groupBuys = groupBuyRepository.findByCreatorAndStatuses(creatorId, POST_TODO_STATUSES);
        if (groupBuys.isEmpty()) {
            return;
        }
        Map<Long, GroupBuyPost> posts = groupBuyPostRepository
                .findByGroupBuyIds(groupBuys.stream().map(GroupBuy::getId).toList()).stream()
                .collect(Collectors.toMap(p -> p.getGroupBuy().getId(), Function.identity(), (a, b) -> a));
        for (GroupBuy groupBuy : groupBuys) {
            GroupBuyPostStatus postStatus = GroupBuyPostStatus.of(posts.get(groupBuy.getId()), groupBuy);
            String name = groupBuy.getContract().getTitle();
            CreatorHomeDto.Target target = new CreatorHomeDto.Target("GROUP_BUY", groupBuy.getId());
            if (needsPost(groupBuy, postStatus)) {
                LocalDateTime dueAt = postDeadline.dueAt(groupBuy);
                if (dueAt.isBefore(now)) {
                    continue;
                }
                String dueLabel = "등록 마감 " + KstDates.toKst(dueAt).format(MONTH_DAY);
                boolean rejected = postStatus == GroupBuyPostStatus.REJECTED;
                dated.add(new Dated(dueAt, rejected ? new CreatorHomeDto.Todo(GROUP_BUY_POST_RESUBMIT,
                        dueAt, dueLabel, "게시물 재등록 · " + name,
                        "운영팀이 게시물을 반려했어요 · 사유를 확인하고 다시 등록해 주세요", "수정하기", target,
                        postBlocked ? new CreatorHomeDto.Blocked("정지 해제 후 재등록할 수 있어요") : null, null)
                        : new CreatorHomeDto.Todo(GROUP_BUY_POST_WRITE, dueAt, dueLabel,
                        "공구 게시물 작성 · " + name, "오픈 전에 게시물을 등록하면 운영팀 검토 후 공개돼요", "작성하기", target,
                        postBlocked ? new CreatorHomeDto.Blocked("정지 해제 후 등록할 수 있어요") : null, null)));
            } else if (groupBuy.getStatus() != GroupBuyStatus.PREPARING && postStatus == GroupBuyPostStatus.EXPOSURE_SUSPENDED
                    && !posts.get(groupBuy.getId()).isFixPending(groupBuyPostRevisionRepository.findLastRevisionNo(
                    posts.get(groupBuy.getId()).getPostId()))) {
                // 고친 뒤 운영팀 확인을 기다리는 동안은 할 일이 아니다 — 노출 중지가 유지되면 다시 올라온다(1226 AG-7).
                undated.add(new CreatorHomeDto.Todo(GROUP_BUY_POST_HIDDEN_FIX, null, null, "노출 중지 게시물 수정 · " + name,
                        "운영팀이 게시물을 숨겼어요 · 사유를 확인하고 수정해 주세요", "수정하기", target, null, null));
            }
        }
    }

    // ------------------------------------------------------------------ 연결 요청(맨 아래 · 한 장)

    /**
     * 연결 요청은 한 장 · 기한 없는 일로 맨 아래(기존 규칙). 제안서가 붙은 요청이 있으면 가장 이른 회신 기한을 칩으로 보여 준다(61 설계서 10-2) —
     * 정렬 자리는 그대로(dueAt 은 비움) · 쌍당 기다리는 요청은 1건이라 쌍 수 = 요청 수다.
     */
    private CreatorHomeDto.Todo connectionRequests(Creator creator, boolean suspended, LocalDateTime now) {
        Page<Connection> page = connectionRepository.findRequestsByCreator(creator, List.of(ConnectionStatus.REQUESTED),
                null, PageRequest.of(0, 2));
        long count = page.getTotalElements();
        if (count == 0) {
            return null;
        }
        String names = page.getContent().stream().map(c -> c.getMarket().getMarketName())
                .collect(Collectors.joining(" · "));
        String title = "연결 요청 · " + names + (count > 2 ? " 외 " + (count - 2) + "곳" : "");
        List<ConnectionRequest> withProposal = connectionRequestRepository.findByCreator_IdAndStatus(creator.getId(),
                        ConnectionRequestStatus.PENDING).stream()
                .filter(r -> r.getProposalSendId() != null
                        && (r.getReplyDeadlineAt() == null || !r.getReplyDeadlineAt().isBefore(now)))
                .toList();
        LocalDateTime earliest = withProposal.stream().map(ConnectionRequest::getReplyDeadlineAt)
                .filter(Objects::nonNull).min(Comparator.naturalOrder())
                .orElse(null);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("count", count);
        extra.put("withProposalCount", withProposal.size());
        if (earliest != null) {
            extra.put("earliestProposalDeadlineAt", earliest);
        }
        return new CreatorHomeDto.Todo(CONNECTION_REQUESTS, null,
                earliest == null ? null : "회신 기한 " + KstDates.toKst(earliest).format(MONTH_DAY), title,
                withProposal.isEmpty() ? "브랜드가 연결을 요청했어요 · 수락하면 계약을 받을 수 있어요"
                        : earliest == null ? "브랜드가 연결을 요청했어요 · 제안서가 함께 온 요청은 마감 전까지 답해 주세요"
                        : "브랜드가 연결을 요청했어요 · 제안서가 함께 온 요청은 기한 안에 답해 주세요",
                "요청 보기",
                new CreatorHomeDto.Target("CONNECTION_REQUESTS", null),
                suspended ? new CreatorHomeDto.Blocked("연결 수락은 정지 해제 후 할 수 있어요") : null,
                extra);
    }

    // ------------------------------------------------------------------ 제안 답하기(61 설계서 10-2)

    /**
     * 연결된 브랜드에게 대화방으로 받은 기다리는 건마다 한 장(첫 카드에 붙어 온 건 포함 · 요청함에 있는 건은 위 연결 요청 카드가 맡는다) —
     * 기한 가까운 순 · 버튼 → 그 카드. 정지 중에는 수락만 막힌다(거절은 된다 · 연장 응답 카드와 같은 모양).
     */
    private List<Dated> proposalResponds(Long creatorId, boolean suspended, LocalDateTime now) {
        List<ProposalSend> sends = proposalSendRepository.findAnswerableInThreads(creatorId, now);
        if (sends.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = proposalSnapshotRepository.findAllById(sends.stream().map(ProposalSend::getSnapshotId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(ProposalSnapshot::getId, ss -> ProposalSnapshotFactory.read(ss).name()));
        Map<Long, String> brands = marketRepository.findAllById(sends.stream().map(ProposalSend::getMarketId).distinct().toList())
                .stream().collect(Collectors.toMap(Market::getId, Market::getMarketName));
        List<Dated> cards = new ArrayList<>();
        for (ProposalSend send : sends) {
            String name = names.getOrDefault(send.getSnapshotId(), "제안서");
            String brandName = brands.get(send.getMarketId());
            Map<String, Object> extra = new LinkedHashMap<>();
            extra.put("proposalSendId", send.getId());
            extra.put("messageId", send.getThreadMessageId());
            extra.put("brandName", brandName);
            extra.put("acceptBlocked", suspended);
            if (suspended) {
                extra.put("acceptBlockedMessage", PROPOSAL_ACCEPT_BLOCKED);
            }
            cards.add(new Dated(send.getReplyDeadlineAt(), new CreatorHomeDto.Todo(PROPOSAL_RESPOND, send.getReplyDeadlineAt(),
                    send.getReplyDeadlineAt() != null ? "회신 기한 " + KstDates.toKst(send.getReplyDeadlineAt()).format(MONTH_DAY)
                            : send.isReplyUntilClosed() ? "마감 전까지" : null,
                    "제안 답하기 · " + name,
                    (brandName == null ? "브랜드" : brandName + " 브랜드") + "가 공구를 제안했어요 · "
                            + (send.isReplyUntilClosed() ? "브랜드가 마감하기 전까지 답해 주세요" : "기한이 지나면 자동으로 마감돼요"),
                    "제안서 보기", new CreatorHomeDto.Target("THREAD", send.getThreadId()), null, extra)));
        }
        return cards;
    }

    /** @param sortKey 정렬 기준 — 기한(게시물 작성은 오픈일) */
    private record Dated(LocalDateTime sortKey, CreatorHomeDto.Todo todo) {
    }
}
