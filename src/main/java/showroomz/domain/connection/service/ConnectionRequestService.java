package showroomz.domain.connection.service;

import showroomz.global.utils.KoreanJosa;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.type.ConnectionRequestOrigin;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.CreatorSanctionGuard;
import showroomz.domain.member.creator.type.CreatorStatus;
import showroomz.domain.member.user.type.UserStatus;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 연결 요청 상태 전이의 한 곳(61 설계서 0-1 · 4-1 · 5-1 · 5-3 · 6-7). 요청 · 수락 · 거절 · 취소 · 마감 · 탈퇴 정리가 모두 여기를 지난다.
 *
 * <p><b>잠금 순서</b>(4-4) — 쌍 {@link Connection} 행을 {@code PESSIMISTIC_WRITE} 로 먼저 잡고, 그 뒤 요청 행을 잠가 읽어 상태 · 기한을
 * <b>잠근 뒤에</b> 다시 판정한다. 그래서 「배치가 마감하는 순간 인플루언서가 수락」이 겹쳐도 먼저 잠근 쪽 하나만 이긴다. 제안서(P2)가 붙으면
 * {@code connection → proposal → proposal_send} 순서를 지킨다.
 *
 * <p>불변식 — 쌍이 {@code REQUESTED} 면 그 쌍의 {@code PENDING} 요청이 정확히 1건이다. 홈 할 일 · 대화방 요약의 「요청 수」가 쌍 수를
 * 세어도 같은 값이 나오는 이유다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConnectionRequestService {

    private final jakarta.persistence.EntityManager entityManager;

    private final ConnectionRepository connectionRepository;
    private final ConnectionRequestRepository requestRepository;
    private final ConnectionRequestAttachmentService attachmentService;
    private final BrandSanctionGuard brandSanctionGuard;
    private final CreatorSanctionGuard creatorSanctionGuard;
    private final MessageThreadService messageThreadService;
    private final NotificationPublisher notificationPublisher;
    /** 붙는 쪽(P2 제안서)이 없을 수도 있어 목록 주입 대신 공급자로 받는다. */
    private final ObjectProvider<ConnectionRequestListener> listenerProvider;

    /** 수락 결과 — 연결된 대화방으로 바로 보낼 수 있게 스레드 id 를 함께 돌려준다. */
    public record AcceptResult(ConnectionRequest request, Long threadId) {
    }

    /**
     * 연결 요청(4-1 · B1 ~ B3) — 정지 브랜드 · 연결할 수 없는 상대를 막고, 쌍 행을 잠가 「이미 연결됨(409 {@code CONNECTION_ALREADY_CONNECTED})
     * · 이미 요청 중(409 {@code CONNECTION_ALREADY_EXISTS})」을 판정한 뒤 새 요청 1건을 만든다. 거절 · 해제 · 마감됐던 쌍은 같은 행을 되살린다.
     */
    @Transactional
    public ConnectionRequest request(Market market, Creator target, String message, List<Long> attachmentIds,
                                     LocalDateTime now) {
        return request(market, target, message, attachmentIds, ConnectionRequestOrigin.BRAND, null, now);
    }

    /**
     * 요청 만들기 — 제안서를 붙이는 쪽(4-1)은 {@code beforeNotify} 에서 붙인다: 쌍 잠금을 잡은 뒤 · 알림을 만들기 전이라
     * 잠금 순서(connection → proposal → proposal_send)가 지켜지고 알림 보조 줄 · 할 일 기한이 붙은 건에서 나온다.
     * 초대 승인(origin INVITE · 6-5)은 정지 판정을 부른 쪽이 먼저 하고 건너뛴다 — 브랜드가 정지 전에 보낸 초대다.
     */
    @Transactional
    public ConnectionRequest request(Market market, Creator target, String message, List<Long> attachmentIds,
                                     ConnectionRequestOrigin origin, java.util.function.Consumer<ConnectionRequest> beforeNotify,
                                     LocalDateTime now) {
        if (origin != ConnectionRequestOrigin.INVITE) {
            brandSanctionGuard.requireNotSuspended(market, BrandBlockedAction.CONNECTION_REQUEST);
        }
        requireConnectable(target);
        String normalizedMessage = normalizeMessage(message);
        // 잘못된 첨부는 잠금 전에 돌려보낸다.
        attachmentService.loadAttachable(market.getId(), attachmentIds);

        ConnectionRequest request = open(market, target, origin, normalizedMessage, now);
        attachmentService.attach(request, market.getId(), attachmentIds);
        if (beforeNotify != null) {
            beforeNotify.accept(request);
        }
        listeners().forEach(l -> l.onRequested(request, now));

        notifyRequested(request);
        return request;
    }

    /** 쌍을 잠그고 기다리는 요청 한 건을 연다. */
    private ConnectionRequest open(Market market, Creator target, ConnectionRequestOrigin origin, String message, LocalDateTime now) {
        Connection connection = lockOrCreatePair(market, target);
        if (connection.getStatus() == ConnectionStatus.CONNECTED) {
            throw new BusinessException(ErrorCode.CONNECTION_ALREADY_CONNECTED);
        }
        if (connection.getStatus() == ConnectionStatus.REQUESTED) {
            throw new BusinessException(ErrorCode.CONNECTION_ALREADY_EXISTS);
        }
        connection.markRequested();
        return requestRepository.save(ConnectionRequest.pending(connection, origin, message, now));
    }

    /**
     * 제안 링크에서 수락(69 계획 3-8) — 요청을 열고 그 자리에서 연결과 제안을 함께 수락한다. 인플루언서가 스스로 한 일이라 「연결을 요청했어요」 ·
     * 「연결을 수락했어요」 알림은 보내지 않는다(브랜드에는 제안 수락 알림 하나만).
     *
     * @param attachProposal 쌍을 잠근 뒤 제안서를 붙인다(잠금 순서 connection → proposal → proposal_send)
     */
    @Transactional
    public AcceptResult connectFromLink(Market market, Creator creator, java.util.function.Consumer<ConnectionRequest> attachProposal,
                                        LocalDateTime now) {
        requireConnectable(creator);
        ConnectionRequest request = open(market, creator, ConnectionRequestOrigin.INVITE, null, now);
        attachProposal.accept(request);
        listeners().forEach(l -> l.onRequested(request, now));
        return accept(request, creator, true, null, false, now);
    }

    /** 제안 링크에서 수락했는데 기다리던 요청이 있음 — 그 요청을 수락한다. 알림은 {@link #connectFromLink} 와 같다. */
    @Transactional
    public AcceptResult acceptFromLink(Creator creator, Long requestId, boolean acceptProposal, LocalDateTime now) {
        return accept(lockForCreator(creator, requestId), creator, acceptProposal, null, false, now);
    }

    /**
     * 수락(5-1 · S12b ~ S12d) — 요청 ACCEPTED · 쌍 CONNECTED · 대화방 활성 · 첫 카드 {@code CONNECTION_REQUEST_ACCEPTED} · 브랜드 알림.
     * {@code acceptProposal} 은 붙은 제안서를 함께 수락할지다 — 붙은 것이 없으면 400. {@code seenSnapshotId} 는 화면에서 본 제안서 사본이다
     * (함께 수락할 때만 보고, null 이면 보지 않는다).
     */
    @Transactional
    public AcceptResult accept(Creator creator, Long requestId, boolean acceptProposal, Long seenSnapshotId, LocalDateTime now) {
        return accept(lockForCreator(creator, requestId), creator, acceptProposal, seenSnapshotId, true, now);
    }

    private AcceptResult accept(ConnectionRequest request, Creator creator, boolean acceptProposal, Long seenSnapshotId, boolean notifyBrand,
                                LocalDateTime now) {
        if (request.isPastDeadline(now)) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_EXPIRED);
        }
        if (acceptProposal && request.getProposalSendId() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "함께 수락할 제안서가 없어요.");
        }
        creatorSanctionGuard.requireCanAcceptConnection(creator);
        Connection connection = request.getConnection();
        if (connection.getMarket().isSuspended()) {
            throw new BusinessException(ErrorCode.BRAND_COUNTERPARTY_SUSPENDED);
        }
        for (ConnectionRequestListener l : listeners()) {
            l.beforeAccept(request, acceptProposal, seenSnapshotId, now);
        }
        request.accept(acceptProposal, now);
        connection.markConnected();
        MessageThread thread = messageThreadService.activateThread(connection);
        postAcceptedCard(thread, request, now);
        for (ConnectionRequestListener l : listeners()) {
            l.onAccepted(request, acceptProposal, thread, now);
        }

        if (!notifyBrand) {
            return new AcceptResult(request, thread.getId());
        }
        String showroom = creator.getShowroomName();
        notificationPublisher.publish(NotificationCommand.toSeller(connection.getMarket().getId(), NotificationType.CONNECTION_ACCEPTED)
                .actorType(NotificationActorType.CREATOR).actorName(showroom)
                .title(KoreanJosa.iGa(showroom) + " 연결을 수락했어요").body("이제 대화하고 계약을 보낼 수 있어요").emphasis(showroom)
                .targetType(NotificationTargetType.THREAD).targetId(thread.getId())
                .dedupKey("connection-answered:" + request.getId()).build());
        return new AcceptResult(request, thread.getId());
    }

    /** 거절(5-1) — 요청 REJECTED · 쌍 REJECTED · 브랜드 알림(→ 보낸 요청 그 줄). 정지 · 탈퇴 심사 중에도 거절은 된다(6-6). */
    @Transactional
    public ConnectionRequest reject(Creator creator, Long requestId, LocalDateTime now) {
        ConnectionRequest request = lockForCreator(creator, requestId);
        request.reject(now);
        request.getConnection().markRejected();
        listeners().forEach(l -> l.onRejected(request, now));

        String showroom = creator.getShowroomName();
        notificationPublisher.publish(NotificationCommand.toSeller(request.getMarket().getId(), NotificationType.CONNECTION_REJECTED)
                .actorType(NotificationActorType.CREATOR).actorName(showroom)
                .title(KoreanJosa.iGa(showroom) + " 연결을 거절했어요").body("보낸 요청에서 다시 요청할 수 있어요").emphasis(showroom)
                .targetType(NotificationTargetType.CONNECTION_REQUESTS).targetId(request.getId())
                .dedupKey("connection-answered:" + request.getId()).build());
        return request;
    }

    /** 브랜드 [요청 취소](5-3 · B7b) — 요청 CANCELED · 쌍 CLOSED. 알림 없음. 정지 중에도 취소는 된다(6-6). */
    @Transactional
    public ConnectionRequest cancel(Market market, Long requestId, LocalDateTime now) {
        ConnectionRequest request = lock(requestId);
        if (!request.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND);
        }
        if (!request.isPending()) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_PENDING);
        }
        cancelLocked(request, now);
        return request;
    }

    /**
     * 요청 마감(5-5 — 붙은 제안서의 회신 기한 경과) — 이미 처리됐으면 아무것도 하지 않는다(배치는 건너뛴다).
     *
     * @return 이번에 마감했는가
     */
    @Transactional
    public boolean expire(Long requestId, LocalDateTime now) {
        ConnectionRequest request = lock(requestId);
        if (!request.isPending() || !request.isPastDeadline(now)) {
            return false;
        }
        expireLocked(request, now);
        return true;
    }

    /** 날짜를 보지 않는 마감 — 「링크를 닫을 때까지」로 보낸 제안이 붙은 요청(69 계획 3-7). 이미 처리됐으면 아무것도 하지 않는다. */
    @Transactional
    public boolean expireNow(Long requestId, LocalDateTime now) {
        ConnectionRequest request = lock(requestId);
        if (!request.isPending()) {
            return false;
        }
        expireLocked(request, now);
        return true;
    }

    private void expireLocked(ConnectionRequest request, LocalDateTime now) {
        request.expire(now);
        request.getConnection().markClosed();
        listeners().forEach(l -> l.onExpired(request, now));
    }

    /** 제안서 삭제 연쇄(0-12 ③) — 쌍 잠금은 호출한 쪽이 이미 잡았다고 보지 않는다. 이미 처리된 요청이면 건너뛴다. */
    @Transactional
    public void cancelIfPending(Long requestId, LocalDateTime now) {
        ConnectionRequest request = lock(requestId);
        if (request.isPending()) {
            cancelLocked(request, now);
        }
    }

    /**
     * 브랜드 탈퇴(6-7) — 기다리는 요청 전부 CANCELED · 쌍 CLOSED. 지금까지 탈퇴 정리는 연결된 쌍만 끊어, 요청 중인 쌍이 스튜디오 요청함에 남았다.
     *
     * @return 취소한 요청 수
     */
    @Transactional
    public int cancelAllForWithdrawnMarket(Long marketId, LocalDateTime now) {
        int count = 0;
        for (ConnectionRequest pending : requestRepository.findByMarket_IdAndStatus(marketId, ConnectionRequestStatus.PENDING)) {
            ConnectionRequest request = lock(pending.getId());
            if (request.isPending()) {
                cancelLocked(request, now);
                count++;
            }
        }
        return count;
    }

    /**
     * 인플루언서 탈퇴 승인(6-7) — 기다리는 요청 전부 EXPIRED. 쌍은 바꾸지 않는다 — 탈퇴 승인이 이어서 열린 쌍을 모두 DISCONNECTED 로 바꾼다.
     *
     * @return 마감한 요청 수
     */
    @Transactional
    public int expireAllForWithdrawnCreator(Long creatorId, LocalDateTime now) {
        int count = 0;
        for (ConnectionRequest pending : requestRepository.findByCreator_IdAndStatus(creatorId, ConnectionRequestStatus.PENDING)) {
            ConnectionRequest request = lock(pending.getId());
            if (request.isPending()) {
                request.expire(now);
                listeners().forEach(l -> l.onExpired(request, now));
                count++;
            }
        }
        return count;
    }

    /**
     * 옛 경로(쌍 id 로 수락 · 거절 · 7-6 별칭) — 그 쌍의 기다리는 요청 id.
     *
     * <p>쌍이 {@code REQUESTED} 인데 기다리는 요청 행이 없으면(V242 이관 뒤 코드만 롤백했다 다시 올린 사이에 생긴 요청 · 13절) 그 자리에서
     * 이관 SQL 과 같은 모양의 행을 채운다 — 「쌍이 REQUESTED 면 PENDING 요청 1건」 불변식을 되살린다.
     */
    @Transactional
    public Long findPendingRequestId(Creator creator, Long connectionId) {
        Connection connection = connectionRepository.findByIdForUpdate(connectionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_FOUND));
        if (!connection.isPair() || !connection.getCreator().getId().equals(creator.getId())) {
            throw new BusinessException(ErrorCode.CONNECTION_ACCESS_DENIED);
        }
        if (connection.getStatus() != ConnectionStatus.REQUESTED) {
            throw new BusinessException(ErrorCode.CONNECTION_INVALID_STATUS);
        }
        return requestRepository.findPendingByConnectionId(connectionId)
                .map(ConnectionRequest::getId)
                .orElseGet(() -> requestRepository.save(ConnectionRequest.pending(connection, ConnectionRequestOrigin.BRAND,
                        null, connection.getRequestedAt())).getId());
    }

    /** 연결할 수 있는 상대인가 — 탈퇴(소비자 계정 · 스튜디오 자격 둘 다)면 400, 정지면 409(정지 사실은 밝히지 않는다 · 1017 설계서 8-6). */
    public static boolean isConnectable(Creator creator) {
        return creator.getUser() != null && creator.getUser().getStatus() != UserStatus.WITHDRAWN && !creator.isWithdrawn();
    }

    private List<ConnectionRequestListener> listeners() {
        return listenerProvider.orderedStream().toList();
    }

    static String normalizeMessage(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        String stripped = message.strip();
        if (stripped.codePointCount(0, stripped.length()) > ConnectionRequest.MESSAGE_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "메시지는 200자까지 쓸 수 있어요.");
        }
        return stripped;
    }

    private void requireConnectable(Creator target) {
        if (!isConnectable(target)) {
            throw new BusinessException(ErrorCode.CONNECTION_TARGET_NOT_CONNECTABLE);
        }
        if (target.getStatus() == CreatorStatus.SUSPENDED) {
            throw new BusinessException(ErrorCode.CREATOR_COUNTERPARTY_SUSPENDED, "현재 연결 요청을 받을 수 없는 쇼룸입니다.");
        }
    }

    private void cancelLocked(ConnectionRequest request, LocalDateTime now) {
        request.cancel(now);
        request.getConnection().markClosed();
        listeners().forEach(l -> l.onCanceled(request, now));
    }

    private Connection lockOrCreatePair(Market market, Creator target) {
        return connectionRepository.findPairForUpdate(market.getId(), target.getId())
                .orElseGet(() -> {
                    Connection created = connectionRepository.save(Connection.requestPair(market, target));
                    // 새 행은 REQUESTED 로 태어나므로 아래 판정에서 "이미 요청 중"으로 보이지 않게 직전 상태(마감)로 둔다.
                    created.markClosedForNewRequest();
                    return created;
                });
    }

    /** 쌍 → 요청 순서로 잠가 읽는다. 요청 행을 영속성 컨텍스트에 먼저 올리면 잠금 뒤에도 옛 상태를 보게 되므로 쌍 id 만 먼저 읽는다. */
    private ConnectionRequest lock(Long requestId) {
        Long connectionId = requestRepository.findConnectionIdById(requestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND));
        Connection connection = connectionRepository.findByIdForUpdate(connectionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND));
        // 같은 트랜잭션에서 먼저 읽힌 행일 수 있다(목록을 훑은 뒤 하나씩 잠그는 정리 경로) — 잠그며 다시 읽어 지금 상태를 본다.
        entityManager.refresh(connection);
        ConnectionRequest request = entityManager.find(ConnectionRequest.class, requestId);
        if (request == null) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND);
        }
        entityManager.refresh(request, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return request;
    }

    private ConnectionRequest lockForCreator(Creator creator, Long requestId) {
        ConnectionRequest request = lock(requestId);
        if (!request.getCreator().getId().equals(creator.getId())) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND);
        }
        if (request.isCanceled()) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_CANCELED);
        }
        if (!request.isPending()) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_PENDING);
        }
        return request;
    }

    private void postAcceptedCard(MessageThread thread, ConnectionRequest request, LocalDateTime now) {
        List<MessageCardPayload.RequestAttachment> attachments = new ArrayList<>();
        for (ConnectionRequestAttachment a : attachmentService.findByRequest(request.getId())) {
            attachments.add(new MessageCardPayload.RequestAttachment(a.getId(), a.getOriginalName(), a.getSizeBytes(),
                    a.getContentType()));
        }
        MessageCardPayload payload = MessageCardPayload.connectionRequest(new MessageCardPayload.ConnectionRequestCard(
                request.getId(), request.getMessage(), attachments, request.getRequestedAt(), now,
                request.getMarket().getMarketName(), request.getCreator().getShowroomName(), attachedProposalCard(request)));
        messageThreadService.postSystemCard(thread, ParticipantType.CREATOR, request.getCreator().getId(),
                "connection-request-" + request.getId(), MessageCardType.CONNECTION_REQUEST_ACCEPTED,
                MessageRefType.CONNECTION_REQUEST, request.getId(), payload);
    }

    private MessageCardPayload.ProposalSendCard attachedProposalCard(ConnectionRequest request) {
        if (request.getProposalSendId() == null) {
            return null;
        }
        for (ConnectionRequestListener l : listeners()) {
            MessageCardPayload.ProposalSendCard card = l.attachedProposalCard(request);
            if (card != null) {
                return card;
            }
        }
        return null;
    }

    /** 스튜디오 알림 「퓨어랩이 연결을 요청했어요」(14 H1a · 10-1) — 요청함 그 줄로 간다. 제안서가 붙으면 보조 줄 · 할 일 기한(P2). */
    public void notifyRequested(ConnectionRequest request) {
        String brand = request.getMarket().getMarketName();
        NotificationCommand.NotificationCommandBuilder command = NotificationCommand
                .toCreator(request.getCreator().getId(), NotificationType.CONNECTION_REQUESTED)
                .actorType(NotificationActorType.BRAND).actorName(brand)
                .title(KoreanJosa.iGa(brand) + " 연결을 요청했어요").emphasis(brand)
                .targetType(NotificationTargetType.CONNECTION_REQUESTS).targetId(request.getId())
                .dedupKey("connection-requested:" + request.getId());
        for (ConnectionRequestListener l : listeners()) {
            l.decorateRequestedNotification(request, command);
        }
        notificationPublisher.publish(command.build());
    }
}
