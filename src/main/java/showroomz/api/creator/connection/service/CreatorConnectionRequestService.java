package showroomz.api.creator.connection.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.api.creator.connection.dto.ConnectionRequestAcceptResponse;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestDetail;
import showroomz.api.creator.connection.dto.ReceivedConnectionRequestItem;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 쇼룸 스튜디오 받은 연결 요청(S12 ~ S12d · 61 설계서 7-4). 취소된 요청은 목록에서 빠지고, 상세는 410 {@code CONNECTION_REQUEST_CANCELED}
 * (「브랜드가 요청을 취소했어요」).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorConnectionRequestService {

    private final UserRepository userRepository;
    private final CreatorRepository creatorRepository;
    private final ConnectionRequestRepository requestRepository;
    private final ConnectionRequestService connectionRequestService;
    private final ConnectionRequestAttachmentService attachmentService;
    private final MessageThreadRepository threadRepository;
    private final CreatorConnectionRequestProposalPort proposalPort;

    public PageResponse<ReceivedConnectionRequestItem> list(String creatorEmail, ConnectionRequestBox box, String keyword,
                                                            PagingRequest paging) {
        Creator creator = getMyCreator(creatorEmail);
        Set<ConnectionRequestStatus> statuses = EnumSet.copyOf((box == null ? ConnectionRequestBox.PENDING : box).getStatuses());
        statuses.remove(ConnectionRequestStatus.CANCELED);
        Page<ConnectionRequest> page = requestRepository.findReceivedByCreator(creator.getId(), statuses,
                keyword == null || keyword.isBlank() ? null : keyword.strip(), paging.toPageable());
        java.util.Map<Long, String> titles = proposalPort.proposalNames(page.getContent());
        return PageResponse.of(page.map(r -> new ReceivedConnectionRequestItem(r.getId(), r.getStatus(), brandOf(r.getMarket()),
                titles.get(r.getId()), r.getRequestedAt(), r.getReplyDeadlineAt(), r.getClosedAt())));
    }

    public ReceivedConnectionRequestDetail detail(String creatorEmail, Long requestId) {
        Creator creator = getMyCreator(creatorEmail);
        ConnectionRequest r = getMine(creator, requestId);
        Market m = r.getMarket();
        List<ConnectionRequestAttachmentItem> attachments = attachmentService.findByRequest(r.getId()).stream()
                .map(ConnectionRequestAttachmentItem::of).toList();
        Long threadId = r.getStatus() == ConnectionRequestStatus.ACCEPTED
                ? threadRepository.findByConnectionAndKind(r.getConnection(), ThreadKind.CONNECTION).map(t -> t.getId()).orElse(null)
                : null;
        boolean open = r.isPending() && !r.isPastDeadline(LocalDateTime.now());
        ReceivedConnectionRequestDetail.Proposal proposal = proposalPort.proposalSummaryForCreator(r);
        boolean proposalOpen = open && proposalPort.canAcceptWithProposal(r);
        return new ReceivedConnectionRequestDetail(r.getId(), displayStatus(r), r.getOrigin(), r.getRequestedAt(),
                r.getReplyDeadlineAt(), r.getClosedAt(),
                new ReceivedConnectionRequestDetail.Brand(m.getId(), m.getMarketName(), m.getMarketImageUrl(),
                        m.getMarketDescription(), m.getBrandSiteUrl()),
                r.getMessage(), attachments, proposal, threadId,
                new ReceivedConnectionRequestDetail.Actions(open && !m.isSuspended(), open, proposalOpen && !m.isSuspended()));
    }

    /** 쌍을 잠근 뒤에 읽는 사본이 먼저 끝난 「제안서 수정」의 것이어야 한다 — 그래서 {@code READ_COMMITTED}. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConnectionRequestAcceptResponse accept(String creatorEmail, Long requestId, boolean acceptProposal, Long seenSnapshotId) {
        Creator creator = getMyCreator(creatorEmail);
        ConnectionRequestService.AcceptResult result = connectionRequestService.accept(creator, requestId, acceptProposal, seenSnapshotId,
                LocalDateTime.now());
        return new ConnectionRequestAcceptResponse(result.request().getId(), result.threadId());
    }

    @Transactional
    public void reject(String creatorEmail, Long requestId) {
        Creator creator = getMyCreator(creatorEmail);
        connectionRequestService.reject(creator, requestId, LocalDateTime.now());
    }

    /** 옛 경로 별칭(7-6) — 쌍 id 로 들어온 수락 · 거절을 그 쌍의 기다리는 요청으로 넘긴다. */
    @Transactional
    public void acceptByConnection(String creatorEmail, Long connectionId) {
        Creator creator = getMyCreator(creatorEmail);
        Long requestId = connectionRequestService.findPendingRequestId(creator, connectionId);
        connectionRequestService.accept(creator, requestId, false, null, LocalDateTime.now());
    }

    @Transactional
    public void rejectByConnection(String creatorEmail, Long connectionId) {
        Creator creator = getMyCreator(creatorEmail);
        Long requestId = connectionRequestService.findPendingRequestId(creator, connectionId);
        connectionRequestService.reject(creator, requestId, LocalDateTime.now());
    }

    /** 스튜디오는 자기에게 온 · 취소되지 않은 요청의 첨부만 받는다(2-6). */
    public ConnectionRequestAttachmentService.DownloadResult download(String creatorEmail, Long attachmentId) {
        Creator creator = getMyCreator(creatorEmail);
        ConnectionRequestAttachment a = attachmentService.get(attachmentId);
        ConnectionRequest r = a.getRequest();
        if (r == null || !r.getCreator().getId().equals(creator.getId()) || r.isCanceled()) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
        return attachmentService.download(a);
    }

    /** 기한이 지났는데 배치가 아직이면 EXPIRED 로 보인다(0-5 ①). */
    private static ConnectionRequestStatus displayStatus(ConnectionRequest r) {
        return r.isPending() && r.isPastDeadline(LocalDateTime.now()) ? ConnectionRequestStatus.EXPIRED : r.getStatus();
    }

    static ReceivedConnectionRequestItem.BrandSummary brandOf(Market m) {
        return new ReceivedConnectionRequestItem.BrandSummary(m.getId(), m.getMarketName(), m.getMarketImageUrl(), !m.isSuspended());
    }

    private ConnectionRequest getMine(Creator creator, Long requestId) {
        ConnectionRequest r = requestRepository.findDetailById(requestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND));
        if (!r.getCreator().getId().equals(creator.getId())) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND);
        }
        if (r.isCanceled()) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_CANCELED);
        }
        return r;
    }

    private Creator getMyCreator(String creatorEmail) {
        Users user = userRepository.findByUsername(creatorEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return creatorRepository.findByUser(user)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }
}
