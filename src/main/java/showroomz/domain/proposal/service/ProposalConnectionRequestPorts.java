package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestDetail;
import showroomz.api.creator.connection.service.CreatorConnectionRequestProposalPort;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateRequest;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateResponse;
import showroomz.api.seller.connection.dto.SentConnectionRequestDetail;
import showroomz.api.seller.connection.service.SellerConnectionRequestProposalPort;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 연결 요청 화면 ↔ 제안서(61 설계서 4-1 · 7-3 · 7-4) — 요청함이 붙은 제안서를 사본에서 읽는다(기다리는 동안 브랜드가 고치면 사본도 바뀐다).
 */
@Component
@RequiredArgsConstructor
public class ProposalConnectionRequestPorts implements SellerConnectionRequestProposalPort, CreatorConnectionRequestProposalPort {

    private final ProposalSendService sendService;
    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;

    @Override
    public ConnectionRequestCreateResponse requestWithProposal(Market market, Creator target, ConnectionRequestCreateRequest body,
                                                               LocalDateTime now) {
        ProposalSendService.RequestResult r = sendService.requestWithProposal(market, target, body.proposalId(), body.message(),
                body.attachmentIds(), now);
        return new ConnectionRequestCreateResponse(r.requestId(), r.connectionId(), r.sendId());
    }

    @Override
    public Map<Long, String> proposalNames(Collection<ConnectionRequest> requests) {
        return textsOf(requests, ProposalSnapshotContent::name);
    }

    @Override
    public Map<Long, String> proposalPeriodTexts(Collection<ConnectionRequest> requests) {
        return textsOf(requests, ProposalCards::periodText);
    }

    private Map<Long, String> textsOf(Collection<ConnectionRequest> requests,
                                      java.util.function.Function<ProposalSnapshotContent, String> text) {
        List<Long> ids = requests.stream().filter(r -> r.getProposalSendId() != null).map(ConnectionRequest::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<ProposalSend> sends = sendRepository.findByConnectionRequestIdIn(ids);
        Map<Long, ProposalSnapshotContent> contents = contents(sends);
        Map<Long, String> texts = new HashMap<>();
        for (ProposalSend s : sends) {
            ProposalSnapshotContent c = contents.get(s.getSnapshotId());
            if (c != null && text.apply(c) != null) {
                texts.put(s.getConnectionRequestId(), text.apply(c));
            }
        }
        return texts;
    }

    @Override
    public SentConnectionRequestDetail.ProposalSummary proposalSummary(ConnectionRequest request) {
        return attached(request).map(a -> new SentConnectionRequestDetail.ProposalSummary(a.send().getId(),
                a.send().getProposalId(), a.content().name(), a.content().productCount(),
                ProposalCards.periodText(a.content()), a.send().displayStatus(LocalDateTime.now()).name())).orElse(null);
    }

    @Override
    public ReceivedConnectionRequestDetail.Proposal proposalSummaryForCreator(ConnectionRequest request) {
        return attached(request).map(a -> new ReceivedConnectionRequestDetail.Proposal(a.send().getId(), a.send().getSnapshotId(),
                a.content().name(), a.content().productCount(), ProposalCards.periodText(a.content()), a.content().saleMethod(),
                a.send().isReplyUntilClosed(), a.content().conditions() == null ? null : a.content().conditions().unitRewardMin(),
                a.content().conditions() == null ? null : a.content().conditions().unitRewardMax(),
                a.send().getContentModifiedAt())).orElse(null);
    }

    @Override
    public boolean canAcceptWithProposal(ConnectionRequest request) {
        if (request.getProposalSendId() == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        return sendRepository.findById(request.getProposalSendId())
                .map(s -> s.isWaiting() && !s.isPastDeadline(now)).orElse(false);
    }

    private record Attached(ProposalSend send, ProposalSnapshotContent content) {
    }

    private java.util.Optional<Attached> attached(ConnectionRequest request) {
        if (request.getProposalSendId() == null) {
            return java.util.Optional.empty();
        }
        return sendRepository.findById(request.getProposalSendId())
                .flatMap(s -> snapshotRepository.findById(s.getSnapshotId())
                        .map(snap -> new Attached(s, ProposalSnapshotFactory.read(snap))));
    }

    private Map<Long, ProposalSnapshotContent> contents(List<ProposalSend> sends) {
        List<Long> snapshotIds = sends.stream().map(ProposalSend::getSnapshotId).filter(Objects::nonNull).distinct().toList();
        return snapshotRepository.findAllById(snapshotIds).stream()
                .collect(Collectors.toMap(ProposalSnapshot::getId, ProposalSnapshotFactory::read));
    }
}
