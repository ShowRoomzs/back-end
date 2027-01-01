package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.market.entity.Market;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.ParticipantType;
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
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.global.utils.KoreanJosa;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 보낸 제안서를 고침(71 계획 3-10 · AK-120) — 열린 링크와 답을 기다리는 건의 내용을 새 사본으로 바꾸고 알린다.
 * 답한 건 · 끝난 건 · 가입 심사 중인 신청 · 회신 기한 · 메시지 · 첨부는 그대로다.
 *
 * <p>잠금은 {@code proposal → 링크 · proposal_send} 만 잡는다(쌍은 잡지 않는다) — 수락(쌍 → 건)과 서로 기다리지 않는다.
 */
@Service
@RequiredArgsConstructor
class ProposalRevisionService {

    private final ProposalSnapshotFactory snapshotFactory;
    private final ProposalInviteLinkRepository linkRepository;
    private final ProposalSendRepository sendRepository;
    private final MessageThreadRepository threadRepository;
    private final MessageThreadService messageThreadService;
    private final NotificationPublisher notificationPublisher;

    /** 제안서를 잠그고 새 내용을 옮긴 뒤 부른다 — 받는 사람에게 보이는 값이 바뀐 때만. */
    @Transactional
    public void spread(Proposal lockedProposal, Market market, Map<Long, Product> products, LocalDateTime now) {
        List<ProposalInviteLink> links = linkRepository.findOpenForUpdate(lockedProposal.getId());
        List<ProposalSend> sends = sendRepository.findWaitingForUpdate(lockedProposal.getId()).stream()
                .filter(s -> !s.isPastDeadline(now)).toList();
        if (links.isEmpty() && sends.isEmpty()) {
            return;
        }
        ProposalSnapshot snapshot = snapshotFactory.obtain(lockedProposal, market, products, now);
        links.forEach(link -> link.replaceContent(snapshot.getId()));
        ProposalSnapshotContent content = ProposalSnapshotFactory.read(snapshot);
        for (ProposalSend send : sends) {
            if (send.replaceContent(snapshot.getId(), now)) {
                postModifiedLine(send, content, market, now);
                notifyModified(send, content, market, now);
            }
        }
    }

    /** 스레드의 회색 한 줄 — 건마다 하루 하나. 연결 요청에 붙어 아직 스레드가 없는 건은 알림만 간다. */
    private void postModifiedLine(ProposalSend send, ProposalSnapshotContent content, Market market, LocalDateTime now) {
        if (send.getThreadId() == null) {
            return;
        }
        threadRepository.findById(send.getThreadId()).ifPresent(thread -> messageThreadService.postSystemCard(thread,
                ParticipantType.SELLER, market.getId(), "proposal-modified-" + send.getId() + "-" + KstDates.today(now),
                MessageCardType.PROPOSAL_MODIFIED, MessageRefType.PROPOSAL_SEND, send.getId(),
                MessageCardPayload.proposalSend(ProposalCards.card(send, content, market.getMarketName()))));
    }

    private void notifyModified(ProposalSend send, ProposalSnapshotContent content, Market market, LocalDateTime now) {
        String brand = market.getMarketName();
        LocalDate today = KstDates.today(now);
        NotificationCommand.NotificationCommandBuilder command = NotificationCommand
                .toCreator(send.getCreatorId(), NotificationType.PROPOSAL_MODIFIED)
                .actorType(NotificationActorType.BRAND).actorName(brand).emphasis(brand)
                .title(KoreanJosa.iGa(brand) + " 제안서를 수정했어요")
                .body(content.name() + " · " + ProposalSendService.answerBy(send.getReplyDeadlineAt()))
                .dedupKey("PROPOSAL_MODIFIED:" + send.getId() + ":" + today);
        if (send.getThreadId() != null) {
            command.targetType(NotificationTargetType.THREAD).targetId(send.getThreadId()).targetSub("proposalSend:" + send.getId());
        } else {
            command.targetType(NotificationTargetType.CONNECTION_REQUESTS).targetId(send.getConnectionRequestId());
        }
        notificationPublisher.publish(command.build());
    }
}
