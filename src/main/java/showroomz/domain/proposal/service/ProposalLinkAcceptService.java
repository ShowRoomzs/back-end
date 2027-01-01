package showroomz.domain.proposal.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.service.CreatorSanctionGuard;
import showroomz.domain.member.creator.type.CreatorBlockedAction;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 제안 링크에서 수락 — 연결과 제안 수락을 한 번에(69 계획 3-8). 이미 입점한 사람은 로그인한 때, 처음인 사람은 가입이 승인된 때 부른다.
 *
 * <p>잠금 순서는 다른 경로와 같다: connection → proposal → 링크 · proposal_send.
 */
@Service
@RequiredArgsConstructor
class ProposalLinkAcceptService {

    private final ProposalSendService sendService;
    private final ProposalLinkResolver linkResolver;
    private final ProposalSendRepository sendRepository;
    private final ConnectionRepository connectionRepository;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final ConnectionRequestService connectionRequestService;
    private final MessageThreadRepository threadRepository;
    private final CreatorSanctionGuard creatorSanctionGuard;
    private final EntityManager entityManager;

    record Accepted(Long sendId, Long threadId, Long messageId) {
    }

    /** 무엇을 수락하는가 — {@code requireOpen} 이면 잠근 뒤 링크가 아직 열려 있는지 다시 본다(가입 승인은 닫혔어도 수락한다).
     *
     * @param seenSnapshotId 화면에서 본 사본 — 잠근 뒤의 링크 내용과 다르면 409. null 이면 보지 않는다
     */
    record Target(Proposal proposal, Market market, Long snapshotId, Long linkId, boolean requireOpen, Long seenSnapshotId) {
    }

    @Transactional
    public Accepted accept(Target target, Creator creator, LocalDateTime now) {
        creatorSanctionGuard.requireCanAcceptConnection(creator);
        creatorSanctionGuard.requireNotSuspended(creator, CreatorBlockedAction.PROPOSAL_ACCEPT);
        Connection pair = connectionRepository.findPairForUpdate(target.market().getId(), creator.getId()).orElse(null);
        if (pair != null) {
            entityManager.refresh(pair);
            if (pair.getStatus() == ConnectionStatus.REQUESTED) {
                Optional<Accepted> done = acceptPendingRequest(pair, target, creator, now);
                if (done.isPresent()) {
                    return done.get();
                }
            }
            if (pair.getStatus() == ConnectionStatus.CONNECTED) {
                return acceptInThread(pair, target, creator, now);
            }
        }
        return connectAndAccept(target, creator, now);
    }

    /** 이미 이 제안을 수락했고 지금도 연결돼 있으면 그 결과 — 링크가 닫혀도 자기 결과는 본다. */
    @Transactional(readOnly = true)
    public Optional<ProposalSend> findAccepted(Long proposalId, Long marketId, Creator creator) {
        return connectionRepository.findConnectedPair(marketId, creator.getId())
                .flatMap(pair -> latest(proposalId, creator, List.of(ProposalSendStatus.ACCEPTED)));
    }

    /**
     * 기다리는 연결 요청이 있음 — 이 제안서가 붙어 있으면 함께 수락하고 끝낸다. 다른 요청이면 연결만 수락하고(붙은 제안서는 스레드 카드로 남는다)
     * 비운 채 돌려준다. 붙은 제안의 기한이 지났으면 요청을 마감하고 비운 채 돌려준다.
     */
    private Optional<Accepted> acceptPendingRequest(Connection pair, Target target, Creator creator, LocalDateTime now) {
        Long requestId = connectionRequestService.findPendingRequestId(creator, pair.getId());
        if (connectionRequestService.expire(requestId, now)) {
            return Optional.empty();
        }
        ConnectionRequest request = connectionRequestRepository.findById(requestId).orElseThrow();
        ProposalSend attached = request.getProposalSendId() == null ? null
                : sendRepository.findById(request.getProposalSendId()).orElse(null);
        boolean thisProposal = attached != null && attached.isWaiting()
                && attached.getProposalId().equals(target.proposal().getId());
        if (thisProposal) {
            Long snapshotId = requireOpen(target, now);
            ProposalSendService.requireSeen(target.seenSnapshotId(), snapshotId);
            showSeen(sendService.lockSend(attached.getId()), snapshotId, now);
        }
        ConnectionRequestService.AcceptResult result = connectionRequestService.acceptFromLink(creator, requestId, thisProposal, now);
        return thisProposal ? Optional.of(new Accepted(attached.getId(), result.threadId(), null)) : Optional.empty();
    }

    private Accepted acceptInThread(Connection pair, Target target, Creator creator, LocalDateTime now) {
        MessageThread thread = threadRepository.findByConnectionAndKind(pair, ThreadKind.CONNECTION)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED));
        Long snapshotId = requireOpen(target, now);
        ProposalSend send = waiting(target, creator, now);
        if (send == null) {
            Optional<ProposalSend> accepted = latest(target.proposal().getId(), creator, List.of(ProposalSendStatus.ACCEPTED));
            if (accepted.isPresent()) {
                return new Accepted(accepted.get().getId(), thread.getId(), accepted.get().getThreadMessageId());
            }
            ProposalSendService.requireSeen(target.seenSnapshotId(), snapshotId);
            send = newSend(target, snapshotId, creator, now);
        } else {
            ProposalSendService.requireSeen(target.seenSnapshotId(), snapshotId);
            showSeen(send, snapshotId, now);
        }
        if (send.getThreadId() == null) {
            sendService.postProposalCard(thread, send, target.market().getId());
        }
        sendService.acceptInThread(send, creator, now);
        return new Accepted(send.getId(), thread.getId(), send.getThreadMessageId());
    }

    private Accepted connectAndAccept(Target target, Creator creator, LocalDateTime now) {
        ProposalSend[] holder = new ProposalSend[1];
        ConnectionRequestService.AcceptResult result = connectionRequestService.connectFromLink(target.market(), creator, request -> {
            Long snapshotId = requireOpen(target, now);
            ProposalSendService.requireSeen(target.seenSnapshotId(), snapshotId);
            ProposalSend send = waiting(target, creator, now);
            if (send == null) {
                send = newSend(target, snapshotId, creator, now);
            } else {
                showSeen(send, snapshotId, now);
            }
            send.linkToRequest(request.getId());
            request.attachProposal(send.getId(), null);
            holder[0] = send;
        }, now);
        return new Accepted(holder[0].getId(), result.threadId(), null);
    }

    /** 기다리던 건의 내용을 링크에서 본 것으로 맞춘다 — 계약으로 가져오는 값이 본 것과 같아야 한다. 수락하며 건을 다시 읽으므로 바로 쓴다. */
    private void showSeen(ProposalSend send, Long snapshotId, LocalDateTime now) {
        if (send.replaceContent(snapshotId, now)) {
            entityManager.flush();
        }
    }

    /** @return 수락할 사본 — 잠근 뒤의 링크 내용 */
    private Long requireOpen(Target target, LocalDateTime now) {
        return target.requireOpen() ? linkResolver.lockOpen(target.linkId(), now).link().getSnapshotId() : target.snapshotId();
    }

    /** 이미 받아 기다리던 같은 제안서 건 — 기한이 지난 것은 마감하고 새로 만든다. */
    private ProposalSend waiting(Target target, Creator creator, LocalDateTime now) {
        ProposalSend pre = latest(target.proposal().getId(), creator, ProposalSendStatus.WAITING).orElse(null);
        if (pre == null || sendService.expire(pre.getId(), now)) {
            return null;
        }
        ProposalSend send = sendService.lockSend(pre.getId());
        return send.isWaiting() ? send : null;
    }

    private Optional<ProposalSend> latest(Long proposalId, Creator creator, java.util.Collection<ProposalSendStatus> statuses) {
        return sendRepository.findFirstByProposalIdAndRecipientKeyAndStatusInOrderByIdDesc(proposalId,
                ProposalSend.creatorKey(creator.getId()), statuses);
    }

    private ProposalSend newSend(Target target, Long snapshotId, Creator creator, LocalDateTime now) {
        ProposalSend send = sendRepository.save(ProposalSend.toCreator(target.proposal(), snapshotId, creator.getId(),
                ProposalSendChannel.PUBLIC_LINK, null, now));
        send.linkToInvite(target.linkId());
        return send;
    }
}
