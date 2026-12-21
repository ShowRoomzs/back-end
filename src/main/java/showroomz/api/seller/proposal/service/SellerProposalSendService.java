package showroomz.api.seller.proposal.service;

import showroomz.api.common.proposal.service.ProposalPdfService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.attachment.service.MessageAttachmentService;
import showroomz.api.common.proposal.dto.ProposalSendDetailResponse;
import showroomz.api.common.proposal.dto.ProposalSendSummaryItem;
import showroomz.api.common.proposal.service.ProposalSendViews;
import showroomz.api.seller.proposal.dto.ProposalDeletePreviewResponse;
import showroomz.api.seller.proposal.dto.ProposalDeleteResponse;
import showroomz.api.seller.proposal.dto.ProposalRecipientItem;
import showroomz.api.seller.proposal.dto.ProposalThreadSendRequest;
import showroomz.api.seller.proposal.dto.ProposalThreadSendResponse;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.market.entity.Market;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageAttachment;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageAttachmentRepository;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.proposal.entity.Proposal;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.service.ProposalSendService;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** 파트너센터 보내기 · 보낸 건(61 설계서 7-1 · 7-2) — 상태 전이는 {@link ProposalSendService}. 남의 건은 404. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerProposalSendService {

    /** 대화방으로 보내는 첨부는 연결 요청 첨부와 같은 규칙(4-2) — 대화방 기본(20개 · 500MB)보다 좁다. */
    static final int THREAD_ATTACHMENT_MAX = 3;
    static final Set<String> THREAD_ATTACHMENT_EXTENSIONS = Set.of("pdf", "jpg", "jpeg", "png");

    private final SellerProposalService sellerProposalService;
    private final ProposalPdfService pdfService;
    private final ProposalSendService sendService;
    private final ProposalSendViews views;
    private final ProposalRecipientReader recipientReader;
    private final ProposalRepository proposalRepository;
    private final ProposalSendRepository sendRepository;
    private final ConnectionRepository connectionRepository;
    private final MessageThreadRepository threadRepository;
    private final MessageRepository messageRepository;
    private final MessageAttachmentRepository messageAttachmentRepository;
    private final MessageAttachmentService messageAttachmentService;
    private final ConnectionRequestAttachmentService requestAttachmentService;

    @Transactional
    public ProposalThreadSendResponse sendToThread(String sellerEmail, Long proposalId, ProposalThreadSendRequest body) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        boolean staged = body.stagedAttachmentIds() != null && !body.stagedAttachmentIds().isEmpty();
        boolean direct = body.attachmentIds() != null && !body.attachmentIds().isEmpty();
        if (staged && direct) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "첨부는 한 가지 방법으로만 보낼 수 있어요.");
        }
        Connection connection = connectionRepository.findConnectedPair(market.getId(), body.creatorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED));
        MessageThread thread = threadRepository.findByConnectionAndKind(connection, ThreadKind.CONNECTION)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_NOT_CONNECTED));
        // 다시 보낸 요청이면 대기 첨부는 이미 옮겨졌다 — 옮기기 전에 같은 카드를 돌려준다.
        Optional<Message> existing = messageRepository.findByThreadAndClientMessageId(thread, body.clientMessageId() + ":proposal");
        if (existing.isPresent()) {
            return new ProposalThreadSendResponse(existing.get().getRefId(), thread.getId(), existing.get().getId(), false);
        }
        List<Long> attachmentIds = staged ? adopt(market, thread, body.stagedAttachmentIds())
                : direct ? checkThreadAttachments(body.attachmentIds()) : List.of();
        ProposalSendService.ThreadSendResult r = sendService.sendToThread(market, proposalId, body.creatorId(), body.message(),
                attachmentIds, body.clientMessageId(), LocalDateTime.now());
        return new ProposalThreadSendResponse(r.sendId(), r.threadId(), r.messageId(), r.created());
    }

    public ProposalSendDetailResponse detail(String sellerEmail, Long sendId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        ProposalSend send = getMine(market, sendId);
        ProposalRecipientItem item = recipientReader.toItems(List.of(send), null, LocalDateTime.now()).get(0);
        ProposalSendDetailResponse.Party recipient = new ProposalSendDetailResponse.Party(item.recipient().type(),
                item.recipient().creatorId(), item.recipient().name(), item.recipient().profileImageUrl(), item.recipient().withdrawn());
        return views.detail(send, false, recipient, null);
    }

    @Transactional
    public ProposalSendDetailResponse cancel(String sellerEmail, Long sendId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        sendService.cancel(market, sendId, LocalDateTime.now());
        return detail(sellerEmail, sendId);
    }

    /** 대화방 제안 패널(A13) — 이 인플루언서에게 보낸 건 전부(보낸 길과 무관) · 최신 순. */
    public List<ProposalSendSummaryItem> threadProposals(String sellerEmail, Long threadId) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        MessageThread thread = threadRepository.findById(threadId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THREAD_NOT_FOUND));
        Connection c = thread.getConnection();
        if (c.getMarket() == null || !c.getMarket().getId().equals(market.getId()) || c.getCreator() == null) {
            throw new BusinessException(ErrorCode.THREAD_ACCESS_DENIED);
        }
        return views.summaries(sendRepository.findByMarketIdAndCreatorIdOrderByIdDesc(market.getId(), c.getCreator().getId()));
    }

    public ProposalDeletePreviewResponse deletePreview(String sellerEmail, List<Long> ids) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        List<Proposal> proposals = mine(market, ids);
        LocalDateTime now = LocalDateTime.now();
        long pending = recipientReader.latestPerRecipient(proposals.stream().map(Proposal::getId).toList()).values().stream()
                .flatMap(List::stream).filter(s -> s.displayStatus(now).isWaiting()).count();
        return new ProposalDeletePreviewResponse(proposals.stream().map(Proposal::getTitle).toList(), pending);
    }

    @Transactional
    public ProposalDeleteResponse delete(String sellerEmail, List<Long> ids) {
        Market market = sellerProposalService.getMyMarket(sellerEmail);
        List<Proposal> proposals = mine(market, ids);
        LocalDateTime now = LocalDateTime.now();
        int canceled = 0;
        for (Proposal p : proposals) {
            canceled += sendService.deleteProposal(market, p.getId(), now);
        }
        return new ProposalDeleteResponse(proposals.size(), canceled);
    }

    private List<Proposal> mine(Market market, List<Long> ids) {
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(ids));
        List<Proposal> proposals = proposalRepository.findByIdInAndMarketIdAndDeletedAtIsNull(distinct, market.getId());
        if (proposals.size() != distinct.size()) {
            throw new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND);
        }
        return proposals;
    }

    private ProposalSend getMine(Market market, Long sendId) {
        return sendRepository.findById(sendId).filter(s -> Objects.equals(s.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND));
    }

    /** 03a 창의 대기 첨부 → 대화방 첨부(2-6). 같은 S3 객체를 가리키고 대기 행은 MOVED. */
    private List<Long> adopt(Market market, MessageThread thread, List<Long> stagedIds) {
        List<Long> ids = new ArrayList<>();
        for (ConnectionRequestAttachment a : requestAttachmentService.loadAttachable(market.getId(), stagedIds)) {
            MessageAttachment adopted = messageAttachmentService.adoptUploaded(thread, ParticipantType.SELLER, market.getId(),
                    a.getS3Key(), a.getOriginalName(), a.getExtension(), a.getContentType(), a.getSizeBytes());
            a.markMoved();
            ids.add(adopted.getId());
        }
        return ids;
    }

    private List<Long> checkThreadAttachments(List<Long> attachmentIds) {
        if (attachmentIds.size() > THREAD_ATTACHMENT_MAX) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "첨부는 3개까지 보낼 수 있어요.");
        }
        for (MessageAttachment a : messageAttachmentRepository.findAllByIdIn(attachmentIds)) {
            String ext = a.getExtension() == null ? "" : a.getExtension().toLowerCase(Locale.ROOT);
            if (!THREAD_ATTACHMENT_EXTENSIONS.contains(ext)) {
                throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "PDF · JPG · PNG 파일만 보낼 수 있어요.");
            }
            if (a.getSizeBytes() != null && a.getSizeBytes() > ConnectionRequestAttachmentService.MAX_SIZE_BYTES) {
                throw new BusinessException(ErrorCode.CONNECTION_REQUEST_ATTACHMENT_INVALID, "파일 하나는 20MB까지 보낼 수 있어요.");
            }
        }
        return attachmentIds;
    }


    @Transactional(readOnly = true)
    public ProposalPdfService.PdfFile pdf(String sellerEmail, Long sendId) {
        return pdfService.sellerSendPdf(sellerProposalService.getMyMarket(sellerEmail), sendId);
    }
}
