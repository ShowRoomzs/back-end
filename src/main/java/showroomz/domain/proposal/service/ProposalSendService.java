package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestListener;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.CreatorSanctionGuard;
import showroomz.domain.member.creator.type.CreatorBlockedAction;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.product.entity.Product;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.type.InviteLinkClosedReason;
import showroomz.domain.proposal.type.InviteLinkStatus;
import showroomz.domain.proposal.type.ProposalCancelReason;
import showroomz.domain.proposal.type.ProposalExpireReason;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KoreanJosa;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 보낸 건의 생애(61 설계서 4 · 5절) — 보내기(연결 요청 · 대화방) · 응답 · 취소 · 자동 마감 · 삭제 연쇄 · 탈퇴 정리.
 * 연결 요청에 붙은 건은 {@link ConnectionRequestListener} 로 요청과 같이 움직인다(수락 · 거절 · 취소 · 마감).
 *
 * <p>잠금 순서는 늘 {@code connection → proposal → proposal_send}(4-4). 건을 바꾸는 경로는 쌍을 먼저 잡고, 건을 다시 잠가 읽은 뒤
 * 상태 · 기한을 재판정한다 — 「배치가 마감하는 순간 수락」이 겹쳐도 먼저 잠근 쪽 하나만 이긴다.
 */
@Service
@RequiredArgsConstructor
public class ProposalSendService implements ConnectionRequestListener {

    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM.dd");

    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ProposalInviteLinkRepository inviteLinkRepository;
    private final ProposalService proposalService;
    private final ProposalSnapshotFactory snapshotFactory;
    private final ProposalPublicLinks publicLinks;
    private final ProposalContactEraser contactEraser;
    private final ConnectionRepository connectionRepository;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final ConnectionRequestService connectionRequestService;
    private final MessageThreadRepository threadRepository;
    private final MessageRepository messageRepository;
    private final MessageThreadService messageThreadService;
    private final BrandSanctionGuard brandSanctionGuard;
    private final CreatorSanctionGuard creatorSanctionGuard;
    private final NotificationPublisher notificationPublisher;
    private final jakarta.persistence.EntityManager entityManager;

    public record RequestResult(Long requestId, Long connectionId, Long sendId) {
    }

    public record ThreadSendResult(Long sendId, Long threadId, Long messageId, boolean created) {
    }

    // ── 보내기 ─────────────────────────────────────────────────────────────

    /**
     * 입점 · 연결 안 됨 → 연결 요청에 붙인다(4-1). 판정은 잠금 전에 한 번, 쌍 잠금 · 제안서 잠금 뒤에 겹침을 다시 본다.
     */
    @Transactional
    public RequestResult requestWithProposal(Market market, Creator target, Long proposalId, String message,
                                             List<Long> attachmentIds, LocalDateTime now) {
        brandSanctionGuard.requireNotSuspended(market, BrandBlockedAction.PROPOSAL_SEND);
        Proposal pre = proposalService.getMine(market, proposalId);
        Map<Long, Product> products = proposalService.productsOf(pre);
        ProposalSendabilityPolicy.require(pre, products, now);

        ProposalSend[] holder = new ProposalSend[1];
        ConnectionRequest request = connectionRequestService.request(market, target, message, attachmentIds,
                ConnectionRequestOrigin.BRAND, r -> {
                    Proposal proposal = proposalService.lockMine(market, proposalId);
                    String key = ProposalSend.creatorKey(target.getId());
                    requireNotPending(proposal.getId(), key);
                    ProposalSnapshot snapshot = snapshotFactory.obtain(proposal, market, products, now);
                    keepLinkOpen(proposal, snapshot, now);
                    LocalDateTime deadline = ProposalSendabilityPolicy.replyDeadline(proposal, now);
                    ProposalSend send = sendRepository.save(ProposalSend.toCreator(proposal, snapshot.getId(), target.getId(),
                            ProposalSendChannel.CONNECTION_REQUEST, deadline, now));
                    send.linkToRequest(r.getId());
                    r.attachProposal(send.getId(), deadline);
                    holder[0] = send;
                }, now);
        return new RequestResult(request.getId(), request.getConnection().getId(), holder[0].getId());
    }

    /**
     * 입점 · 이미 연결됨 → 대화방 카드(4-2). 메시지 · 첨부가 있으면 먼저 말풍선. 같은 {@code clientMessageId} 면 같은 카드를 돌려준다.
     *
     * @param attachmentIds 대화방 첨부 id(대기 첨부는 부른 쪽이 이미 대화방 첨부로 옮겼다)
     */
    @Transactional
    public ThreadSendResult sendToThread(Market market, Long proposalId, Long creatorId, String message, List<Long> attachmentIds,
                                         String clientMessageId, LocalDateTime now) {
        brandSanctionGuard.requireNotSuspended(market, BrandBlockedAction.PROPOSAL_SEND);
        Connection connection = connectionRepository.findConnectedPair(market.getId(), creatorId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED));
        MessageThread thread = threadRepository.findByConnectionAndKind(connection, ThreadKind.CONNECTION)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED));
        String cardKey = clientMessageId + ":proposal";
        Optional<Message> existing = messageRepository.findByThreadAndClientMessageId(thread, cardKey);
        if (existing.isPresent()) {
            return new ThreadSendResult(existing.get().getRefId(), thread.getId(), existing.get().getId(), false);
        }

        Proposal proposal = proposalService.lockMine(market, proposalId);
        Map<Long, Product> products = proposalService.productsOf(proposal);
        ProposalSendabilityPolicy.require(proposal, products, now);
        requireNotPending(proposal.getId(), ProposalSend.creatorKey(creatorId));

        boolean hasAttachments = attachmentIds != null && !attachmentIds.isEmpty();
        if ((message != null && !message.isBlank()) || hasAttachments) {
            messageThreadService.sendMessage(thread, ParticipantType.SELLER, market.getId(), clientMessageId,
                    message == null || message.isBlank() ? null : message.strip(), attachmentIds);
        }
        ProposalSnapshot snapshot = snapshotFactory.obtain(proposal, market, products, now);
        keepLinkOpen(proposal, snapshot, now);
        LocalDateTime deadline = ProposalSendabilityPolicy.replyDeadline(proposal, now);
        ProposalSend send = sendRepository.save(ProposalSend.toCreator(proposal, snapshot.getId(), creatorId,
                ProposalSendChannel.THREAD, deadline, now));
        ProposalSnapshotContent content = ProposalSnapshotFactory.read(snapshot);
        MessageThreadService.SendResult card = messageThreadService.postSystemCard(thread, ParticipantType.SELLER, market.getId(),
                cardKey, MessageCardType.PROPOSAL_SENT, MessageRefType.PROPOSAL_SEND, send.getId(),
                MessageCardPayload.proposalSend(ProposalCards.card(send, content, null)));
        send.linkToThread(thread.getId(), card.message().getId());

        String brand = market.getMarketName();
        notificationPublisher.publish(NotificationCommand.toCreator(creatorId, NotificationType.PROPOSAL_RECEIVED)
                .actorType(NotificationActorType.BRAND).actorName(brand)
                .title(KoreanJosa.iGa(brand) + " 제안서를 보냈어요")
                .body(content.name() + " · " + answerBy(deadline)).emphasis(brand)
                .targetType(NotificationTargetType.THREAD).targetId(thread.getId()).targetSub("proposalSend:" + send.getId())
                .todoDueAt(deadline).dedupKey("proposal-received:" + send.getId()).build());
        return new ThreadSendResult(send.getId(), thread.getId(), card.message().getId(), true);
    }

    // ── 응답(스튜디오 · 대화방 건) ─────────────────────────────────────────

    /**
     * 대화방 제안 수락(5-2) — 연결 요청이 아직 기다리는 중이면 요청함에서 답해야 한다.
     *
     * @param seenSnapshotId 화면에서 본 사본 — 그 사이 브랜드가 고쳤으면 409 {@code PROPOSAL_CONTENT_CHANGED}. null 이면 보지 않는다
     */
    @Transactional
    public ProposalSend accept(Creator creator, Long sendId, Long seenSnapshotId, LocalDateTime now) {
        ProposalSend send = lockForCreator(creator, sendId, now);
        requireSeen(seenSnapshotId, send.getSnapshotId());
        creatorSanctionGuard.requireNotSuspended(creator, CreatorBlockedAction.PROPOSAL_ACCEPT);
        acceptInThread(send, creator, now);
        return send;
    }

    /** 본 내용과 지금 내용이 같은가(71 계획 3-10) — 건 · 링크를 잠근 뒤 부른다. 본 사본을 보내지 않는 옛 화면은 그대로 통과시킨다. */
    static void requireSeen(Long seenSnapshotId, Long currentSnapshotId) {
        if (seenSnapshotId != null && !seenSnapshotId.equals(currentSnapshotId)) {
            throw new BusinessException(ErrorCode.PROPOSAL_CONTENT_CHANGED);
        }
    }

    /** 스레드에 카드가 있는 건을 수락한다 — 잠금과 판정은 부른 쪽이 마쳤다. */
    public void acceptInThread(ProposalSend send, Creator creator, LocalDateTime now) {
        send.accept(now);
        postAnswerCard(send, MessageCardType.PROPOSAL_ACCEPTED, creator.getShowroomName(), now);
        notifyAnswered(send, creator, true);
    }

    /** 대화방 제안 거절(5-2) — 정지 중에도 거절은 된다(6-6). 이유는 받지 않는다. */
    @Transactional
    public ProposalSend reject(Creator creator, Long sendId, LocalDateTime now) {
        ProposalSend send = lockForCreator(creator, sendId, now);
        send.reject(now);
        postAnswerCard(send, MessageCardType.PROPOSAL_REJECTED, creator.getShowroomName(), now);
        notifyAnswered(send, creator, false);
        return send;
    }

    // ── 브랜드 취소 · 삭제 ────────────────────────────────────────────────

    /** 「보내기 취소」(5-3 · A17) — 연결 요청이 기다리는 중인 건은 요청 취소로 거둬들인다. 정지 중에도 된다. */
    @Transactional
    public ProposalSend cancel(Market market, Long sendId, LocalDateTime now) {
        ProposalSend send = lockSend(sendId);
        if (!Objects.equals(send.getMarketId(), market.getId())) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND);
        }
        if (!send.isWaiting()) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_PENDING);
        }
        if (isAttachedToPendingRequest(send)) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_PENDING, "연결 요청을 취소하면 제안서도 함께 취소돼요.");
        }
        cancelLocked(send, ProposalCancelReason.SEND_CANCELED, market.getMarketName(), now);
        return send;
    }

    /**
     * 제안서 삭제(5-4) — 기다리는 건 전부 CANCELED(PROPOSAL_DELETED) · 붙은 PENDING 요청은 요청째 취소 · 링크 전부 닫음 · deleted_at.
     * 건(쌍 → 건)을 먼저 정리하고 제안서를 잠근다 — 그 사이에 새로 보낸 건은 잠근 뒤 한 번 더 훑어 정리한다.
     *
     * @return 취소한 건 수
     */
    @Transactional
    public int deleteProposal(Market market, Long proposalId, LocalDateTime now) {
        Proposal pre = proposalService.getMine(market, proposalId);
        int canceled = cancelWaitingOf(pre.getId(), market.getMarketName(), now);
        Proposal proposal = proposalService.lockMine(market, proposalId);
        proposal.delete(now);
        canceled += cancelWaitingOf(proposal.getId(), market.getMarketName(), now);
        for (ProposalInviteLink link : inviteLinkRepository.findByProposalIdAndStatus(proposal.getId(), InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.PROPOSAL_DELETED, now);
        }
        // 더 볼 사람이 없는 연락처는 보관 기한을 기다리지 않고 바로 지운다(69 계획 Q6).
        contactEraser.eraseOfProposal(proposal.getId());
        return canceled;
    }

    private int cancelWaitingOf(Long proposalId, String brandName, LocalDateTime now) {
        int count = 0;
        for (ProposalSend pre : sendRepository.findByProposalIdAndStatusIn(proposalId, ProposalSendStatus.WAITING)) {
            ProposalSend send = lockSend(pre.getId());
            if (!send.isWaiting()) {
                continue;
            }
            Long requestId = send.getConnectionRequestId();
            cancelLocked(send, ProposalCancelReason.PROPOSAL_DELETED, brandName, now);
            if (requestId != null) {
                connectionRequestService.cancelIfPending(requestId, now);
            }
            count++;
        }
        return count;
    }

    // ── 자동 마감 · 탈퇴 ─────────────────────────────────────────────────

    /**
     * 자동 마감 한 건(5-5) — 붙은 요청이 기다리는 중이면 요청째 마감(→ 리스너가 건을 마감). 대화방 건은 줄을 남기지 않는다(A14). 알림 없음.
     *
     * @return 이번에 마감했는가
     */
    @Transactional
    public boolean expire(Long sendId, LocalDateTime now) {
        Long requestId = sendRepository.findConnectionRequestIdById(sendId).orElse(null);
        if (requestId != null && connectionRequestRepository.findById(requestId).map(ConnectionRequest::isPending).orElse(false)) {
            if (connectionRequestService.expire(requestId, now)) {
                return true;
            }
        }
        ProposalSend send = lockSend(sendId);
        if (!send.isWaiting() || !send.isPastDeadline(now)) {
            return false;
        }
        expireLocked(send, ProposalExpireReason.DEADLINE, now);
        return true;
    }

    /**
     * 브랜드 탈퇴(6-7) — 기다리는 건 전부 취소(BRAND_WITHDRAWN · 스튜디오 「브랜드가 제안을 거둬들였어요」) · 링크 전부 닫음 · 제안서 삭제 · 담당자 지움.
     * 휴면될 대화방에는 회색 한 줄을 쓰지 않는다. 연결 요청 정리보다 먼저 부른다.
     */
    @Transactional
    public void closeAllForWithdrawnMarket(Long marketId, LocalDateTime now) {
        for (ProposalSend pre : sendRepository.findByMarketIdAndStatusIn(marketId, ProposalSendStatus.WAITING)) {
            ProposalSend send = lockSend(pre.getId());
            if (send.isWaiting()) {
                send.cancel(ProposalCancelReason.BRAND_WITHDRAWN, now);
                closeDedicatedLinks(send, now);
            }
        }
        for (ProposalInviteLink link : inviteLinkRepository.findByMarketIdAndStatus(marketId, InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.PROPOSAL_DELETED, now);
        }
        for (Proposal proposal : proposalRepository.findByMarketIdAndDeletedAtIsNullOrderByModifiedAtDesc(marketId)) {
            proposal.delete(now);
            proposal.purgeContact();
        }
        contactEraser.eraseOfMarket(marketId);
    }

    /**
     * 공용 링크를 닫음(69 계획 3-7) — 「링크를 닫을 때까지」로 보내고 기다리던 건을 붙은 연결 요청째 마감한다. 날짜 기한으로 보낸 건은 그대로다.
     *
     * @return 이번에 마감한 건 수
     */
    @Transactional
    public int expireUntilClosed(Long proposalId, LocalDateTime now) {
        int count = 0;
        for (ProposalSend pre : sendRepository.findByProposalIdAndReplyUntilClosedTrueAndStatusInOrderByCreatorIdAsc(proposalId,
                ProposalSendStatus.WAITING)) {
            if (pre.getConnectionRequestId() != null && connectionRequestService.expireNow(pre.getConnectionRequestId(), now)) {
                count++;
                continue;
            }
            ProposalSend send = lockSend(pre.getId());
            if (send.isWaiting()) {
                expireLocked(send, ProposalExpireReason.PUBLIC_LINK_CLOSED, now);
                count++;
            }
        }
        return count;
    }

    /** 인플루언서 탈퇴 승인(6-7) — 받은 기다리는 건 전부 기한 지남(COUNTERPARTY_WITHDRAWN). 연결 요청 정리보다 먼저 부른다. */
    @Transactional
    public void closeAllForWithdrawnCreator(Long creatorId, LocalDateTime now) {
        for (ProposalSend pre : sendRepository.findByCreatorIdAndStatusIn(creatorId, ProposalSendStatus.WAITING)) {
            ProposalSend send = lockSend(pre.getId());
            if (send.isWaiting()) {
                expireLocked(send, ProposalExpireReason.COUNTERPARTY_WITHDRAWN, now);
            }
        }
    }

    // ── 연결 요청과 같이 움직이기(ConnectionRequestListener) ──────────────

    @Override
    public void beforeAccept(ConnectionRequest request, boolean acceptProposal, Long seenSnapshotId, LocalDateTime now) {
        if (!acceptProposal || request.getProposalSendId() == null) {
            return;
        }
        ProposalSend send = lockSend(request.getProposalSendId());
        if (!send.isWaiting() || send.isPastDeadline(now)) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_PENDING);
        }
        requireSeen(seenSnapshotId, send.getSnapshotId());
        creatorSanctionGuard.requireNotSuspended(request.getCreator(), CreatorBlockedAction.PROPOSAL_ACCEPT);
    }

    /** 연결 수락 — 함께 수락이면 건도 수락, 아니면 기다리는 중 그대로 대화방(첫 카드)에서 따로 답한다. */
    @Override
    public void onAccepted(ConnectionRequest request, boolean acceptProposal, MessageThread thread, LocalDateTime now) {
        if (request.getProposalSendId() != null) {
            ProposalSend send = lockSend(request.getProposalSendId());
            send.linkToThread(thread.getId(), null);
            if (acceptProposal && send.isWaiting()) {
                send.accept(now);
                notifyAnswered(send, request.getCreator(), true);
            }
        }
        // 요청에는 제안서를 하나만 붙인다 — 같은 쌍에 기다리던 다른 건(초대로 묶인 둘째 건 · 6-5 · Q18)은 대화방 카드로 옮긴다.
        for (ProposalSend other : sendRepository.findByMarketIdAndCreatorIdOrderByIdDesc(request.getMarket().getId(),
                request.getCreator().getId())) {
            if (other.getId().equals(request.getProposalSendId()) || other.getThreadId() != null
                    || other.getConnectionRequestId() != null || !other.isWaiting() || other.isPastDeadline(now)) {
                continue;
            }
            ProposalSend locked = lockSend(other.getId());
            if (locked.isWaiting() && locked.getThreadId() == null) {
                postProposalCard(thread, locked, request.getMarket().getId());
            }
        }
    }

    /** 제안서 카드를 대화방에 붙인다(4-2 · 6-1 I5a) — 멱등키는 건마다 하나. */
    public Long postProposalCard(MessageThread thread, ProposalSend send, Long marketId) {
        ProposalSnapshotContent content = snapshotRepository.findById(send.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new IllegalStateException("사본이 없습니다 - sendId=" + send.getId()));
        MessageThreadService.SendResult card = messageThreadService.postSystemCard(thread, ParticipantType.SELLER, marketId,
                "proposal-send-" + send.getId(), MessageCardType.PROPOSAL_SENT, MessageRefType.PROPOSAL_SEND, send.getId(),
                MessageCardPayload.proposalSend(ProposalCards.card(send, content, null)));
        send.linkToThread(thread.getId(), card.message().getId());
        return card.message().getId();
    }

    @Override
    public void onRejected(ConnectionRequest request, LocalDateTime now) {
        withAttached(request, send -> send.reject(now));
    }

    @Override
    public void onCanceled(ConnectionRequest request, LocalDateTime now) {
        withAttached(request, send -> {
            send.cancel(ProposalCancelReason.REQUEST_CANCELED, now);
            closeDedicatedLinks(send, now);
        });
    }

    @Override
    public void onExpired(ConnectionRequest request, LocalDateTime now) {
        // 「링크를 닫을 때까지」 건은 날짜로 마감되지 않는다 — 상대 탈퇴가 아니면 링크를 닫은 것이다.
        withAttached(request, send -> expireLocked(send, request.getCreator().isWithdrawn()
                ? ProposalExpireReason.COUNTERPARTY_WITHDRAWN
                : send.isReplyUntilClosed() ? ProposalExpireReason.PUBLIC_LINK_CLOSED : ProposalExpireReason.DEADLINE, now));
    }

    @Override
    public void decorateRequestedNotification(ConnectionRequest request, NotificationCommand.NotificationCommandBuilder command) {
        if (request.getProposalSendId() == null) {
            return;
        }
        command.body("제안서가 함께 왔어요 · " + answerBy(request.getReplyDeadlineAt()))
                .todoDueAt(request.getReplyDeadlineAt());
    }

    @Override
    public MessageCardPayload.ProposalSendCard attachedProposalCard(ConnectionRequest request) {
        return sendRepository.findById(request.getProposalSendId())
                .flatMap(send -> snapshotRepository.findById(send.getSnapshotId())
                        .map(snap -> ProposalCards.card(send, ProposalSnapshotFactory.read(snap), null)))
                .orElse(null);
    }

    // ── 내부 ───────────────────────────────────────────────────────────

    private void withAttached(ConnectionRequest request, java.util.function.Consumer<ProposalSend> action) {
        if (request.getProposalSendId() == null) {
            return;
        }
        ProposalSend send = lockSend(request.getProposalSendId());
        if (send.isWaiting()) {
            action.accept(send);
        }
    }

    private void requireNotPending(Long proposalId, String recipientKey) {
        if (sendRepository.existsByProposalIdAndRecipientKeyAndStatusIn(proposalId, recipientKey, ProposalSendStatus.WAITING)) {
            throw new BusinessException(ErrorCode.PROPOSAL_ALREADY_PENDING);
        }
    }

    /** 쌍(있으면)을 먼저 잡고 건을 잠가 읽는다(4-4). 쌍 id 는 스칼라로 읽어 건 엔티티를 잠금 전에 올리지 않는다. */
    public ProposalSend lockSend(Long sendId) {
        ProposalSendRepository.Parties parties = sendRepository.findPartiesById(sendId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND));
        if (parties.getCreatorId() != null) {
            connectionRepository.findPairForUpdate(parties.getMarketId(), parties.getCreatorId());
        }
        // 같은 트랜잭션에서 먼저 읽힌 행일 수 있다 — 잠그며 다시 읽어야 다른 쪽이 바꾼 상태 · 기한을 본다.
        ProposalSend send = entityManager.find(ProposalSend.class, sendId);
        if (send == null) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND);
        }
        entityManager.refresh(send, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return send;
    }

    private ProposalSend lockForCreator(Creator creator, Long sendId, LocalDateTime now) {
        ProposalSend send = lockSend(sendId);
        if (!Objects.equals(send.getCreatorId(), creator.getId())) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND);
        }
        if (!send.isWaiting()) {
            throw new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_PENDING);
        }
        if (send.isPastDeadline(now)) {
            throw new BusinessException(ErrorCode.PROPOSAL_REPLY_EXPIRED);
        }
        if (isAttachedToPendingRequest(send)) {
            throw new BusinessException(ErrorCode.PROPOSAL_ANSWER_IN_REQUEST_INBOX);
        }
        Connection pair = connectionRepository.findPairForUpdate(send.getMarketId(), creator.getId()).orElse(null);
        if (pair == null || pair.getStatus() != ConnectionStatus.CONNECTED || send.getThreadId() == null) {
            throw new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED);
        }
        return send;
    }

    private boolean isAttachedToPendingRequest(ProposalSend send) {
        return send.getConnectionRequestId() != null && connectionRequestRepository.findById(send.getConnectionRequestId())
                .map(ConnectionRequest::isPending).orElse(false);
    }

    private void cancelLocked(ProposalSend send, ProposalCancelReason reason, String brandName, LocalDateTime now) {
        send.cancel(reason, now);
        closeDedicatedLinks(send, now);
        if (send.getThreadId() != null && send.getThreadMessageId() != null) {
            postAnswerCard(send, MessageCardType.PROPOSAL_CANCELED, brandName, now);
        }
    }

    private void expireLocked(ProposalSend send, ProposalExpireReason reason, LocalDateTime now) {
        send.expire(reason, now);
        closeDedicatedLinks(send, now);
    }

    /** 옛 전용 링크는 묶여 있던 건이 끝나면 닫는다. */
    private void closeDedicatedLinks(ProposalSend send, LocalDateTime now) {
        for (ProposalInviteLink link : inviteLinkRepository.findBySendIdAndStatus(send.getId(), InviteLinkStatus.OPEN)) {
            link.close(InviteLinkClosedReason.SEND_ENDED, now);
        }
    }

    /** 회색 한 줄(5-2 · 5-3) — 대화방 건만. 멱등키는 건 · 종류마다 하나. */
    private void postAnswerCard(ProposalSend send, MessageCardType type, String responderName, LocalDateTime now) {
        if (send.getThreadId() == null) {
            return;
        }
        MessageThread thread = threadRepository.findById(send.getThreadId()).orElse(null);
        if (thread == null) {
            return;
        }
        ProposalSnapshotContent content = snapshotRepository.findById(send.getSnapshotId())
                .map(ProposalSnapshotFactory::read).orElse(null);
        MessageCardPayload.ProposalSendCard card = content == null
                ? new MessageCardPayload.ProposalSendCard(send.getId(), send.getProposalId(), null, null, null, null,
                send.getReplyDeadlineAt(), responderName, null)
                : ProposalCards.card(send, content, responderName);
        boolean byCreator = type != MessageCardType.PROPOSAL_CANCELED;
        messageThreadService.postSystemCard(thread, byCreator ? ParticipantType.CREATOR : ParticipantType.SELLER,
                byCreator ? send.getCreatorId() : send.getMarketId(),
                "proposal-" + type.name().toLowerCase() + "-" + send.getId(), type, MessageRefType.PROPOSAL_SEND, send.getId(),
                MessageCardPayload.proposalSend(card));
    }

    private void notifyAnswered(ProposalSend send, Creator creator, boolean accepted) {
        String showroom = creator.getShowroomName();
        ProposalSnapshotContent content = snapshotRepository.findById(send.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new IllegalStateException("사본이 없습니다 - sendId=" + send.getId()));
        String next = content.soldByExternalLink() ? " · 스레드에서 이야기해 보세요" : " · 계약을 작성해 보세요";
        NotificationCommand.NotificationCommandBuilder command = NotificationCommand
                .toSeller(send.getMarketId(), accepted ? NotificationType.PROPOSAL_ACCEPTED : NotificationType.PROPOSAL_REJECTED)
                .actorType(NotificationActorType.CREATOR).actorName(showroom).emphasis(showroom)
                .title(KoreanJosa.iGa(showroom) + (accepted ? " 제안을 수락했어요" : " 제안을 거절했어요"))
                .body(accepted ? content.name() + next : content.name())
                .dedupKey("proposal-answered:" + send.getId());
        if (send.getThreadId() != null) {
            command.targetType(NotificationTargetType.THREAD).targetId(send.getThreadId()).targetSub("proposalSend:" + send.getId());
        } else {
            command.targetType(NotificationTargetType.PROPOSAL).targetId(send.getProposalId());
        }
        notificationPublisher.publish(command.build());
    }

    /** 「12.29까지 답해 주세요」 · 「링크를 닫을 때까지」면 「마감 전까지 답해 주세요」. */
    static String answerBy(LocalDateTime deadline) {
        String when = deadline == null ? "마감 전" : showroomz.global.utils.KstDates.toKstDate(deadline).format(MD);
        return when + "까지 답해 주세요";
    }

    /** 「링크를 닫을 때까지」로 보내면 닫을 링크가 있어야 한다 — 없으면 만들고, 닫은 제안서면 409. */
    private void keepLinkOpen(Proposal proposal, ProposalSnapshot snapshot, LocalDateTime now) {
        if (proposal.isReplyUntilClosed()) {
            publicLinks.keepOpen(proposal, snapshot.getId());
        }
    }

    /** 부른 쪽(목록 · 상세)이 쓰는 묶음 조회. */
    public List<ProposalSend> findByRequestIds(Collection<Long> requestIds) {
        return requestIds.isEmpty() ? List.of() : new ArrayList<>(sendRepository.findByConnectionRequestIdIn(requestIds));
    }
}
