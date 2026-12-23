package showroomz.api.common.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.service.ProposalCards;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** 보낸 건 응답 조립 — 파트너센터 · 스튜디오가 같은 모양을 쓴다(뷰어마다 칸만 다름). */
@Component
@RequiredArgsConstructor
public class ProposalSendViews {

    private final ProposalSnapshotRepository snapshotRepository;
    private final ConnectionRequestRepository connectionRequestRepository;
    private final ConnectionRequestAttachmentService attachmentService;

    public ProposalSnapshotContent content(ProposalSend send) {
        return snapshotRepository.findById(send.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new IllegalStateException("사본이 없습니다 - sendId=" + send.getId()));
    }

    public boolean isAttachedToPendingRequest(ProposalSend send) {
        return send.getConnectionRequestId() != null && connectionRequestRepository.findById(send.getConnectionRequestId())
                .map(r -> r.isPending()).orElse(false);
    }

    /**
     * @param forCreator 스튜디오 판 — 담당자 칸을 뺀다
     */
    public ProposalSendDetailResponse detail(ProposalSend send, boolean forCreator, ProposalSendDetailResponse.Party recipient,
                                             ProposalSendDetailResponse.Party brand) {
        LocalDateTime now = LocalDateTime.now();
        ProposalSnapshotContent content = content(send);
        if (forCreator) {
            content = withoutContact(content);
        }
        ProposalSendStatus status = send.displayStatus(now);
        boolean inInbox = isAttachedToPendingRequest(send);
        List<ConnectionRequestAttachmentItem> attachments = send.getConnectionRequestId() == null ? List.of()
                : attachmentService.findByRequest(send.getConnectionRequestId()).stream().map(ConnectionRequestAttachmentItem::of).toList();
        ProposalSendDetailResponse.Actions actions = new ProposalSendDetailResponse.Actions(
                forCreator && status == ProposalSendStatus.PENDING && !inInbox && send.getThreadId() != null,
                forCreator && status == ProposalSendStatus.PENDING && inInbox,
                !forCreator && status.isWaiting() && !inInbox,
                !forCreator && status == ProposalSendStatus.ACCEPTED);
        return new ProposalSendDetailResponse(send.getId(), send.getProposalId(), status, send.getChannel(), send.getSentAt(),
                send.getReplyDeadlineAt(), send.getStatusAt(), recipient, brand, send.getThreadId(), send.getConnectionRequestId(),
                attachments, content, actions);
    }

    public List<ProposalSendSummaryItem> summaries(List<ProposalSend> sends) {
        LocalDateTime now = LocalDateTime.now();
        Map<Long, ProposalSnapshotContent> contents = snapshotRepository.findAllById(sends.stream().map(ProposalSend::getSnapshotId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(ProposalSnapshot::getId, ProposalSnapshotFactory::read));
        return sends.stream().map(s -> {
            ProposalSnapshotContent c = contents.get(s.getSnapshotId());
            List<ProposalSnapshotContent.Item> items = c == null || c.items() == null ? List.of() : c.items();
            Integer minPrice = items.stream().map(ProposalSnapshotContent.Item::groupBuyPrice).filter(Objects::nonNull)
                    .min(Integer::compare).orElse(null);
            Integer maxDiscount = items.stream().map(ProposalSnapshotContent.Item::discountRate).filter(Objects::nonNull)
                    .max(Integer::compare).orElse(null);
            ProposalSnapshotContent.Conditions cond = c == null ? null : c.conditions();
            return new ProposalSendSummaryItem(s.getId(), s.getProposalId(), c == null ? null : c.title(), s.getSentAt(),
                    s.getChannel(), s.displayStatus(now), s.getReplyDeadlineAt(), s.getStatusAt(), items.size(), minPrice,
                    maxDiscount, cond == null ? null : cond.rewardRateMin(), cond == null ? null : cond.rewardRateMax(),
                    cond == null ? null : cond.fixedFeeAmount(), c == null ? null : ProposalCards.periodText(c),
                    cond == null || cond.sample() == null ? null : cond.sample().type(),
                    c == null || c.shipping() == null ? null : c.shipping().deliveryFee());
        }).toList();
    }

    static ProposalSnapshotContent withoutContact(ProposalSnapshotContent c) {
        return new ProposalSnapshotContent(c.schemaVersion(), c.proposalId(), c.title(), c.replyDays(), null, c.brand(), c.items(),
                c.priceNegotiable(), c.consumerBenefit(), c.conditions(), c.schedule(), c.content(), c.shipping(), c.note());
    }
}
