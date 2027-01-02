package showroomz.domain.message.service;

import showroomz.domain.message.entity.OperatorBroadcast;
import showroomz.domain.message.repository.OperatorBroadcastRepository;
import showroomz.domain.inquiry.entity.InquiryBrandCheck;
import showroomz.domain.inquiry.repository.InquiryBrandCheckRepository;
import showroomz.domain.inquiry.type.InquiryBrandCheckCloseReason;
import showroomz.domain.inquiry.type.InquiryBrandCheckState;
import showroomz.domain.proposal.service.ProposalCards;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.type.ProposalSendStatus;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.contract.entity.ContractResendRequest;
import showroomz.domain.contract.repository.ContractResendRequestRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.type.MessageCardActionState;
import showroomz.domain.message.type.MessageCardTone;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustmentProposal;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentProposalRepository;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.adjustment.type.AdjustmentStatus;
import showroomz.domain.settlement.adjustment.type.ProposalStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 시스템 카드 읽기(36 설계 4절) — 박힌 사실은 스냅샷에서, 액션 상태는 참조 객체에서 읽어 한 장으로 합친다.
 * 어드민 · 파트너센터 · 스튜디오가 같은 값을 받아 각자의 응답으로 옮긴다.
 *
 * <p>여기서 나가는 운영자는 <b>id</b>다. 이름을 붙이는 것은 어드민 직렬화의 일이다 — 상대 서피스는
 * 이 id를 응답에 옮기지 않는다(0-4).
 *
 * <p>정산 조정 카드(44 이슈 스레드 설계서 5-4)는 제안 · 협의 행을 페이지 전체에서 한 번에 읽어 「이전 카드는 응답 결과로 굳는다」를
 * 카드를 고쳐 쓰지 않고 만든다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageCardReader {

    private final ContractResendRequestRepository resendRequestRepository;
    private final SettlementAdjustmentProposalRepository proposalRepository;
    private final SettlementAdjustmentRepository adjustmentRepository;
    private final ProposalSendRepository proposalSendRepository;
    private final ProposalSnapshotRepository proposalSnapshotRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final InquiryBrandCheckRepository inquiryBrandCheckRepository;
    private final OperatorBroadcastRepository operatorBroadcastRepository;
    private final ThreadEventTargetReader eventTargetReader;

    /**
     * @param actionState 재발송 요청 카드만 — 결과 카드는 null
     * @param doneBy      알림을 보낸 운영자 id(어드민 전용)
     * @param processedBy 취소를 처리한 운영자 id(어드민 전용)
     * @param adjustment  정산 조정 카드만 — 그 밖은 null
     */
    public record CardView(MessageCardType cardType, String title, MessageCardTone tone,
                           Long contractId, String contractNumber, String groupBuyTitle,
                           String requesterType, String requesterName, LocalDateTime requestedAt,
                           String reasonLabel, LocalDateTime processedAt, Long processedBy,
                           MessageCardActionState actionState, LocalDateTime doneAt, Long doneBy,
                           Long noticeMessageId, AdjustmentCard adjustment,
                           MessageCardPayload.Sanction sanction,
                           MessageCardPayload.Notice notice,
                           MessageCardPayload.ThreadEvent event,
                           MessageCardPayload.ConnectionRequestCard connectionRequest,
                           MessageCardPayload.ProposalSendCard proposalSend,
                           ProposalCardState proposalState,
                           GroupBuyCardState groupBuyState,
                           MessageCardPayload.ProductCard product,
                           InquiryCheckCardState inquiryCheck,
                           BroadcastCard broadcast) {

        /** 공구의 지금 상태가 없는 카드. */
        public CardView(MessageCardType cardType, String title, MessageCardTone tone,
                        Long contractId, String contractNumber, String groupBuyTitle,
                        String requesterType, String requesterName, LocalDateTime requestedAt,
                        String reasonLabel, LocalDateTime processedAt, Long processedBy,
                        MessageCardActionState actionState, LocalDateTime doneAt, Long doneBy,
                        Long noticeMessageId, AdjustmentCard adjustment,
                        MessageCardPayload.Sanction sanction, MessageCardPayload.Notice notice,
                        MessageCardPayload.ThreadEvent event,
                        MessageCardPayload.ConnectionRequestCard connectionRequest,
                        MessageCardPayload.ProposalSendCard proposalSend, ProposalCardState proposalState) {
            this(cardType, title, tone, contractId, contractNumber, groupBuyTitle, requesterType, requesterName,
                    requestedAt, reasonLabel, processedAt, processedBy, actionState, doneAt, doneBy, noticeMessageId,
                    adjustment, sanction, notice, event, connectionRequest, proposalSend, proposalState, null, null, null, null);
        }

        CardView withGroupBuyState(GroupBuyCardState state) {
            return new CardView(cardType, title, tone, contractId, contractNumber, groupBuyTitle, requesterType,
                    requesterName, requestedAt, reasonLabel, processedAt, processedBy, actionState, doneAt, doneBy,
                    noticeMessageId, adjustment, sanction, notice, event, connectionRequest, proposalSend, proposalState,
                    state, product, inquiryCheck, broadcast);
        }

        CardView withProduct(MessageCardPayload.ProductCard value) {
            return new CardView(cardType, title, tone, contractId, contractNumber, groupBuyTitle, requesterType,
                    requesterName, requestedAt, reasonLabel, processedAt, processedBy, actionState, doneAt, doneBy,
                    noticeMessageId, adjustment, sanction, notice, event, connectionRequest, proposalSend, proposalState,
                    groupBuyState, value, inquiryCheck, broadcast);
        }

        CardView withInquiryCheck(InquiryCheckCardState value) {
            return new CardView(cardType, title, value.state() == InquiryBrandCheckState.REQUESTED ? MessageCardTone.WARNING : tone,
                    contractId, contractNumber, groupBuyTitle, requesterType, requesterName, requestedAt, reasonLabel, processedAt,
                    processedBy, actionState, doneAt, doneBy, noticeMessageId, adjustment, sanction, notice, event, connectionRequest,
                    proposalSend, proposalState, groupBuyState, product, value, broadcast);
        }

        /** 공지 카드의 제목은 운영팀이 쓴 제목이다. 보낸 운영자는 어드민 직렬화만 이름으로 옮긴다. */
        CardView withBroadcast(OperatorBroadcast value) {
            return value == null ? this : new CardView(cardType, value.getTitle(), tone, contractId, contractNumber, groupBuyTitle,
                    requesterType, requesterName, requestedAt, reasonLabel, value.getSentAt(), value.getSentBy(), actionState, doneAt,
                    doneBy, noticeMessageId, adjustment, sanction, notice, event, connectionRequest, proposalSend, proposalState,
                    groupBuyState, product, inquiryCheck, new BroadcastCard(value.getId(), value.getContent()));
        }
    }

    /** 「공지」 카드의 내용(68 계획 AJ-52). */
    public record BroadcastCard(Long broadcastId, String content) {
    }

    /** 「소비자 문의 확인」 카드 — 사실은 스냅샷, 답했는지는 확인 행의 지금 상태(68 계획 AK-44). */
    public record InquiryCheckCardState(MessageCardPayload.InquiryCheckCard snapshot, InquiryBrandCheckState state,
                                        LocalDateTime answeredAt, InquiryBrandCheckCloseReason closeReason) {
    }

    /**
     * 계약 해지 동의 카드의 공구 상태(1220 Z-6) — 카드에 박지 않고 읽을 때의 값이다(동의를 구하는 동안 공구가 시작될 수 있다).
     *
     * @param contractEstablishedAt 체결일 — 카드 스냅샷에 없는 옛 카드가 쓴다
     */
    public record GroupBuyCardState(Long groupBuyId, GroupBuyStatus status, LocalDateTime startAt, LocalDateTime endAt,
                                    LocalDateTime contractEstablishedAt) {
    }

    /**
     * 제안서 카드의 지금 상태(61 설계서 5-6) — 보낸 건 행에서 읽는다. 버튼은 뷰어 쪽이 고른다: 스튜디오는 {@code canRespond},
     * 파트너센터는 {@code canCancel} · {@code canCreateContract}. 기한이 지났는데 배치가 아직이면 EXPIRED 로 내린다(0-5 ①).
     */
    public record ProposalCardState(Long sendId, ProposalSendStatus status, LocalDateTime replyDeadlineAt,
                                    LocalDateTime respondedAt, boolean canRespond, boolean canCancel,
                                    boolean canCreateContract, boolean replyUntilClosed, Long snapshotId,
                                    LocalDateTime contentModifiedAt) {

        public static ProposalCardState of(ProposalSend send, boolean contractable, LocalDateTime now) {
            if (send == null) {
                return null;
            }
            ProposalSendStatus status = send.displayStatus(now);
            return new ProposalCardState(send.getId(), status, send.getReplyDeadlineAt(), send.getRespondedAt(),
                    status == ProposalSendStatus.PENDING, status.isWaiting(), status == ProposalSendStatus.ACCEPTED && contractable,
                    send.isReplyUntilClosed(), send.getSnapshotId(), send.getContentModifiedAt());
        }
    }

    /**
     * 정산 조정 카드의 읽기값(5-4) — 스냅샷 + 참조 객체(협의 · 제안)의 지금 상태.
     *
     * @param actionState 제안 카드(요청 · 다른 금액 제안)만 — PENDING(응답 대기) · DONE(동의 · 반대 · 다른 금액 제안으로 응답됨) ·
     *                    CLOSED(응답 없이 만료 · 요청자 철회). 그 밖은 null
     * @param resultLabel DONE · CLOSED 일 때 「동의」 · 「반대」 · 「다른 금액 제안으로 응답됨」 · 「기한 만료」 · 「요청 철회」
     *                    (CLOSED 는 협의 상태로 고른다 · {@link ProposalStatus#closedLabel})
     */
    public record AdjustmentCard(MessageCardPayload.Adjustment snapshot, AdjustmentStatus adjustmentStatus,
                                 Long proposalId, Integer seq, ProposalStatus proposalStatus,
                                 String responderType, LocalDateTime respondedAt,
                                 MessageCardActionState actionState, String resultLabel) {
    }

    /** 메시지 id → 카드. 카드가 아닌 메시지는 결과에 없다. 재발송 요청 · 조정 제안의 상태는 페이지 전체를 한 번에 읽는다. */
    public Map<Long, CardView> read(Collection<Message> messages) {
        List<Message> cards = messages.stream().filter(Message::isCard).toList();
        if (cards.isEmpty()) {
            return Map.of();
        }
        List<Long> resendIds = refIds(cards, MessageRefType.CONTRACT_RESEND_REQUEST);
        Map<Long, ContractResendRequest> resends = resendIds.isEmpty() ? Map.of()
                : resendRequestRepository.findWithContractByIdIn(resendIds).stream()
                        .collect(Collectors.toMap(ContractResendRequest::getId, Function.identity()));

        Map<Long, SettlementAdjustmentProposal> proposals = Map.of();
        Map<Long, SettlementAdjustment> adjustments = Map.of();
        if (cards.stream().anyMatch(card -> card.getCardType() != null && card.getCardType().isSettlementAdjustment())) {
            List<Long> proposalIds = refIds(cards, MessageRefType.SETTLEMENT_ADJUSTMENT_PROPOSAL);
            proposals = proposalIds.isEmpty() ? Map.of() : proposalRepository.findAllById(proposalIds).stream()
                    .collect(Collectors.toMap(SettlementAdjustmentProposal::getId, Function.identity()));
            List<Long> adjustmentIds = cards.stream()
                    .filter(card -> card.getCardType() != null && card.getCardType().isSettlementAdjustment())
                    .map(card -> MessageCardPayload.parse(card.getCardPayload()).adjustment())
                    .filter(Objects::nonNull)
                    .map(MessageCardPayload.Adjustment::adjustmentId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            adjustments = adjustmentIds.isEmpty() ? Map.of() : adjustmentRepository.findAllById(adjustmentIds).stream()
                    .collect(Collectors.toMap(SettlementAdjustment::getId, Function.identity()));
        }

        // 제안서 카드 · 연결 요청 첫 카드(61 설계서 5-6) — 보낸 건 행을 페이지 전체에서 한 번에 읽는다(N+1 없음).
        Map<Long, ProposalSend> sendsById = new HashMap<>();
        Map<Long, ProposalSend> sendsByRequestId = new HashMap<>();
        List<Long> sendIds = refIds(cards, MessageRefType.PROPOSAL_SEND);
        if (!sendIds.isEmpty()) {
            proposalSendRepository.findAllById(sendIds).forEach(s -> sendsById.put(s.getId(), s));
        }
        List<Long> requestIds = refIds(cards, MessageRefType.CONNECTION_REQUEST);
        if (!requestIds.isEmpty()) {
            proposalSendRepository.findByConnectionRequestIdIn(requestIds)
                    .forEach(s -> sendsByRequestId.put(s.getConnectionRequestId(), s));
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, GroupBuyCardState> groupBuyStates = groupBuyStates(cards);
        Map<Long, ProposalSnapshotContent> contents = proposalContents(cards, sendsById, sendsByRequestId);
        List<Long> checkIds = refIds(cards, MessageRefType.INQUIRY_BRAND_CHECK);
        Map<Long, InquiryBrandCheck> checks = checkIds.isEmpty() ? Map.of() : inquiryBrandCheckRepository.findAllById(checkIds).stream()
                .collect(Collectors.toMap(InquiryBrandCheck::getId, Function.identity()));

        List<Long> broadcastIds = refIds(cards, MessageRefType.OPERATOR_BROADCAST);
        Map<Long, OperatorBroadcast> broadcasts = broadcastIds.isEmpty() ? Map.of()
                : operatorBroadcastRepository.findAllById(broadcastIds).stream()
                        .collect(Collectors.toMap(OperatorBroadcast::getId, Function.identity()));

        Map<Long, ThreadEventTargetReader.Target> eventTargets = eventTargetReader.read(cards);
        Map<Long, CardView> views = new HashMap<>();
        for (Message card : cards) {
            MessageCardType type = card.getCardType();
            CardView view;
            if (type != null && type.isSettlementAdjustment()) {
                view = toAdjustmentView(card, proposals, adjustments);
            } else if (type != null && type.isProposal()) {
                view = toProposalView(card, sendsById.get(card.getRefId()), contents, now);
            } else if (type == MessageCardType.CONNECTION_REQUEST_ACCEPTED) {
                view = toConnectionRequestView(card, sendsByRequestId.get(card.getRefId()), contents, now);
            } else {
                view = toView(card, resends.get(card.getRefId()), eventTargets.get(card.getId()));
                if (type == MessageCardType.CONTRACT_CLOSE_CONSENT_REQUEST && view.notice() != null
                        && view.notice().groupBuyId() != null) {
                    view = view.withGroupBuyState(groupBuyStates.get(view.notice().groupBuyId()));
                }
                if (type == MessageCardType.CONSUMER_INQUIRY_CHECK) {
                    view = view.withInquiryCheck(inquiryCheckState(card, checks.get(card.getRefId())));
                }
                if (type == MessageCardType.OPERATOR_BROADCAST) {
                    view = view.withBroadcast(broadcasts.get(card.getRefId()));
                }
            }
            views.put(card.getId(), view);
        }
        return views;
    }

    /** 해지 동의 카드가 가리키는 공구의 지금 상태 — 페이지 전체를 한 번에 읽는다. */
    private Map<Long, GroupBuyCardState> groupBuyStates(List<Message> cards) {
        List<Long> ids = cards.stream()
                .filter(card -> card.getCardType() == MessageCardType.CONTRACT_CLOSE_CONSENT_REQUEST)
                .map(card -> MessageCardPayload.parse(card.getCardPayload()).notice())
                .filter(Objects::nonNull)
                .map(MessageCardPayload.Notice::groupBuyId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return ids.isEmpty() ? Map.of() : groupBuyRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GroupBuy::getId, g -> new GroupBuyCardState(g.getId(), g.getStatus(),
                        g.getStartAt(), g.getEndAt(),
                        g.getContract() == null ? null : g.getContract().getEstablishedAt())));
    }

    private static InquiryCheckCardState inquiryCheckState(Message card, InquiryBrandCheck check) {
        MessageCardPayload.InquiryCheckCard snapshot = MessageCardPayload.parse(card.getCardPayload()).inquiryCheck();
        return check == null ? new InquiryCheckCardState(snapshot, InquiryBrandCheckState.CLOSED, null, null)
                : new InquiryCheckCardState(snapshot, check.getState(), check.getAnsweredAt(), check.getCloseReason());
    }

    private static List<Long> refIds(List<Message> cards, MessageRefType refType) {
        return cards.stream()
                .filter(m -> m.getRefType() == refType)
                .map(Message::getRefId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    /**
     * 카드 제목 — 동의 확인 카드는 취소 · 해지가 한 종류라 저장된 안내 종류({@code notice.kind})로 제목을 나눈다(58 계획 5-22).
     * 이미 보낸 카드도 같은 값을 들고 있어 그대로 나뉜다.
     */
    static String titleOf(MessageCardType type, MessageCardPayload.Notice notice) {
        if (type == MessageCardType.CONTRACT_CLOSE_CONSENT_REQUEST && notice != null) {
            if ("CANCEL".equals(notice.kind())) {
                return "계약 취소 동의 확인";
            }
            if ("TERMINATE".equals(notice.kind())) {
                return "계약 해지 동의 확인";
            }
        }
        return type.getTitle();
    }

    private CardView toView(Message card, ContractResendRequest resend, ThreadEventTargetReader.Target eventTarget) {
        MessageCardPayload p = MessageCardPayload.parse(card.getCardPayload());
        MessageCardType type = card.getCardType();
        if (type == MessageCardType.THREAD_EVENT) {
            // 스레드 자동 안내(12-10 2-4) — 제목 = 안내 문장. 할 일이 남은 안내만 경고 톤. 스냅샷이 비어도 행의 값으로 그린다.
            MessageCardPayload.ThreadEvent event = p.event() != null ? p.event()
                    : new MessageCardPayload.ThreadEvent(card.getEventCode() == null ? null : card.getEventCode().name(),
                    card.getEventCode() == null ? null : card.getEventCode().getEventNumber(), card.isActionable(),
                    card.getContent(), card.getRefType() == null ? null : card.getRefType().name(), card.getRefId(), null,
                    card.getActionableFor() == null ? null : card.getActionableFor().name(), null);
            if (eventTarget != null) {
                event = event.withTarget(eventTarget.name(), eventTarget.issueThreadId());
            }
            return new CardView(type, event.text() == null ? type.getTitle() : event.text(),
                    card.isActionable() ? MessageCardTone.WARNING : MessageCardTone.NEUTRAL,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, event, null, null, null);
        }
        if (type != MessageCardType.CONTRACT_RESEND_REQUEST) {
            // 결과 카드는 종결이다 — 조치가 남지 않는다.
            // 동의 확인 · 사전 통지 카드는 요청자 · 요청 시각을 함께 보인다(1021 설계서 1-6 · 2-3).
            return new CardView(type, titleOf(type, p.notice()),
                    type == MessageCardType.CONTRACT_CLOSE_CONSENT_REQUEST
                            || type == MessageCardType.GROUP_BUY_SUSPENSION_NOTICE
                            ? MessageCardTone.WARNING : MessageCardTone.NEUTRAL,
                    p.contractId(), p.contractNumber(), p.groupBuyTitle(),
                    p.requesterType(), p.requesterName(), p.requestedAt(),
                    p.reasonLabel(), p.processedAt(), p.operatorId(), null, null, null, null, null, p.sanction(),
                    p.notice(), null, null, null, null).withProduct(p.product());
        }
        MessageCardActionState state = actionState(resend);
        return new CardView(type, type.getTitle(),
                state == MessageCardActionState.PENDING ? MessageCardTone.WARNING : MessageCardTone.NEUTRAL,
                p.contractId(), p.contractNumber(), p.groupBuyTitle(),
                p.requesterType(), p.requesterName(), p.requestedAt(), null, null, null,
                state,
                resend == null ? null : resend.getHandledAt(),
                resend == null ? null : resend.getHandledBy(),
                resend == null ? null : resend.getNoticeMessageId(), null, null, null, null, null, null, null);
    }

    /**
     * 연결 요청 수락 첫 카드(61 설계서 5-6) — 요청 메시지 · 첨부 · 붙은 제안서 요약은 스냅샷에서, 붙은 제안서의 상태 줄은 보낸 건 행에서.
     * 요청은 이미 수락으로 끝나 바뀌지 않는다.
     */
    private static CardView toConnectionRequestView(Message card, ProposalSend attached, Map<Long, ProposalSnapshotContent> contents,
                                                    LocalDateTime now) {
        MessageCardPayload p = MessageCardPayload.parse(card.getCardPayload());
        MessageCardType type = card.getCardType();
        MessageCardPayload.ConnectionRequestCard request = p.connectionRequest();
        MessageCardPayload.ProposalSendCard proposal = current(request == null ? null : request.proposal(), attached, contents, true);
        return new CardView(type, type.getTitle(), MessageCardTone.NEUTRAL,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                request, proposal, ProposalCardState.of(attached, contractable(proposal), now));
    }

    /** 제안서 카드 · 회색 한 줄 — 상태는 제안서 카드(PROPOSAL_SENT)에만 붙인다. 기다리는 중이면 WARNING. */
    private static CardView toProposalView(Message card, ProposalSend send, Map<Long, ProposalSnapshotContent> contents,
                                           LocalDateTime now) {
        MessageCardPayload p = MessageCardPayload.parse(card.getCardPayload());
        MessageCardType type = card.getCardType();
        MessageCardPayload.ProposalSendCard proposal = current(p.proposalSend(), send, contents, type == MessageCardType.PROPOSAL_SENT);
        ProposalCardState state = type == MessageCardType.PROPOSAL_SENT ? ProposalCardState.of(send, contractable(proposal), now) : null;
        MessageCardTone tone = state != null && state.status() == ProposalSendStatus.PENDING
                ? MessageCardTone.WARNING : MessageCardTone.NEUTRAL;
        return new CardView(type, type.getTitle(), tone,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, proposal, state);
    }

    /**
     * 건의 지금 사본 — 카드에 박힌 요약을 그대로 쓸 수 없는 건만 읽는다: 1230 이전 카드(이름 없이 브랜드가 적은 제목이 박혀 있다) ·
     * 보낸 뒤 브랜드가 고친 건(71 계획 3-10).
     */
    private Map<Long, ProposalSnapshotContent> proposalContents(List<Message> cards, Map<Long, ProposalSend> sendsById,
                                                  Map<Long, ProposalSend> sendsByRequestId) {
        Map<Long, Long> snapshotIds = new HashMap<>();
        for (Message card : cards) {
            MessageCardType type = card.getCardType();
            boolean request = type == MessageCardType.CONNECTION_REQUEST_ACCEPTED;
            if (type == null || (!type.isProposal() && !request)) {
                continue;
            }
            MessageCardPayload p = MessageCardPayload.parse(card.getCardPayload());
            MessageCardPayload.ProposalSendCard proposal = !request ? p.proposalSend()
                    : p.connectionRequest() == null ? null : p.connectionRequest().proposal();
            ProposalSend send = (request ? sendsByRequestId : sendsById).get(card.getRefId());
            if (proposal != null && send != null && (proposal.name() == null || send.getContentModifiedAt() != null)) {
                snapshotIds.put(send.getId(), send.getSnapshotId());
            }
        }
        if (snapshotIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, ProposalSnapshotContent> bySnapshot = proposalSnapshotRepository.findAllById(snapshotIds.values().stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ProposalSnapshot::getId, ProposalSnapshotFactory::read));
        Map<Long, ProposalSnapshotContent> bySend = new HashMap<>();
        snapshotIds.forEach((sendId, snapshotId) -> bySend.put(sendId, bySnapshot.get(snapshotId)));
        return bySend;
    }

    /**
     * 카드의 요약 — 제안서 카드({@code summary})는 보낸 뒤 고쳤으면 지금 내용을 보여 준다(상세와 같아야 한다). 회색 한 줄은 그때 내용이고
     * 이름이 없는 옛 카드만 채운다.
     */
    private static MessageCardPayload.ProposalSendCard current(MessageCardPayload.ProposalSendCard card, ProposalSend send,
                                                               Map<Long, ProposalSnapshotContent> contents, boolean summary) {
        ProposalSnapshotContent content = card == null || send == null ? null : contents.get(send.getId());
        if (content == null) {
            return card;
        }
        if (summary && send.getContentModifiedAt() != null) {
            return ProposalCards.card(send, content, card.responderName());
        }
        return card.name() != null ? card : new MessageCardPayload.ProposalSendCard(card.sendId(), card.proposalId(), content.name(),
                card.productCount(), card.periodText(), card.saleMethod(), card.replyDeadlineAt(), card.responderName(),
                card.brandName());
    }

    /** 공구 전용 링크로 파는 제안은 쇼룸에서 계약하지 않는다. */
    private static boolean contractable(MessageCardPayload.ProposalSendCard card) {
        return card == null || card.saleMethod() != ProposalSaleMethod.EXTERNAL_LINK;
    }

    /**
     * 조정 카드 — 톤은 전부 NEUTRAL 이다(차례 색은 고정 카드 배지의 몫 · 5-4). 제안 카드의 버튼 상태는 제안 행에서 읽는다.
     */
    private CardView toAdjustmentView(Message card, Map<Long, SettlementAdjustmentProposal> proposals,
                                      Map<Long, SettlementAdjustment> adjustments) {
        MessageCardPayload p = MessageCardPayload.parse(card.getCardPayload());
        MessageCardType type = card.getCardType();
        MessageCardPayload.Adjustment snapshot = p.adjustment();
        SettlementAdjustment adjustment = snapshot == null || snapshot.adjustmentId() == null ? null
                : adjustments.get(snapshot.adjustmentId());
        SettlementAdjustmentProposal proposal = card.getRefType() == MessageRefType.SETTLEMENT_ADJUSTMENT_PROPOSAL
                ? proposals.get(card.getRefId()) : null;
        MessageCardActionState state = null;
        String resultLabel = null;
        if (type.isAdjustmentProposal()) {
            if (proposal == null || proposal.getStatus() == ProposalStatus.CLOSED
                    || (proposal.getStatus() == ProposalStatus.PENDING && adjustment != null
                    && adjustment.getStatus().isClosed())) {
                state = MessageCardActionState.CLOSED;
                // 철회 · 만료는 제안 행이 같다(CLOSED) — 협의 상태로 문구를 고른다(55 계획서 S4).
                resultLabel = ProposalStatus.closedLabel(adjustment == null ? null : adjustment.getStatus());
            } else if (proposal.getStatus() == ProposalStatus.PENDING) {
                state = MessageCardActionState.PENDING;
            } else {
                state = MessageCardActionState.DONE;
                resultLabel = proposal.getStatus().getLabel();
            }
        }
        AdjustmentCard view = new AdjustmentCard(snapshot, adjustment == null ? null : adjustment.getStatus(),
                proposal == null ? null : proposal.getId(), proposal == null ? null : proposal.getSeq(),
                proposal == null ? null : proposal.getStatus(),
                proposal == null || proposal.getResponderType() == null ? null : proposal.getResponderType().name(),
                proposal == null ? null : proposal.getRespondedAt(), state, resultLabel);
        return new CardView(type, type.getTitle(), MessageCardTone.NEUTRAL, p.contractId(), p.contractNumber(),
                p.groupBuyTitle(), null, null, null, null, null, null, null, null, null, null, view, null, null, null, null, null, null);
    }

    /**
     * 알림 전에 계약이 서명 단계를 벗어났으면 닫힌 카드다 — 버튼이 남아 있으면 운영자가 「다시 보냈다」는
     * 거짓 안내를 보내게 된다. 요청 행이 사라진 카드도 같다.
     */
    private static MessageCardActionState actionState(ContractResendRequest resend) {
        if (resend == null) {
            return MessageCardActionState.CLOSED;
        }
        if (resend.isHandled()) {
            return MessageCardActionState.DONE;
        }
        return resend.getContract().getStatus() == ContractStatus.SIGNING
                ? MessageCardActionState.PENDING
                : MessageCardActionState.CLOSED;
    }
}
