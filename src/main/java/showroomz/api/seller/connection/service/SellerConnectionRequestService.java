package showroomz.api.seller.connection.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateRequest;
import showroomz.api.seller.connection.dto.ConnectionRequestCreateResponse;
import showroomz.api.seller.connection.dto.SentConnectionRequestDetail;
import showroomz.api.seller.connection.dto.SentConnectionRequestItem;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.entity.ConnectionRequestAttachment;
import showroomz.domain.connection.repository.ConnectionRequestRepository;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.type.ConnectionRequestBox;
import showroomz.domain.connection.type.ConnectionRequestStatus;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ThreadKind;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 파트너센터 보낸 연결 요청(04 B1 ~ B7c · 61 설계서 7-3). 상태 전이는 {@link ConnectionRequestService}, 여기는 소유 판정과 응답 조립만.
 * 남의 요청 id 는 404 다(존재를 드러내지 않음 · 12-3).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerConnectionRequestService {

    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final CreatorRepository creatorRepository;
    private final ConnectionRequestRepository requestRepository;
    private final ConnectionRequestService connectionRequestService;
    private final ConnectionRequestAttachmentService attachmentService;
    private final MessageThreadRepository threadRepository;
    private final SellerConnectionRequestProposalPort proposalPort;

    @Transactional
    public ConnectionRequestCreateResponse create(String sellerEmail, ConnectionRequestCreateRequest body) {
        Market market = getMyMarket(sellerEmail);
        Creator target = creatorRepository.findById(body.creatorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now();
        if (body.proposalId() != null) {
            return proposalPort.requestWithProposal(market, target, body, now);
        }
        ConnectionRequest request = connectionRequestService.request(market, target, body.message(),
                body.attachmentIds(), now);
        return new ConnectionRequestCreateResponse(request.getId(), request.getConnection().getId(), null);
    }

    public PageResponse<SentConnectionRequestItem> list(String sellerEmail, ConnectionRequestBox box, String keyword,
                                                        PagingRequest paging) {
        Market market = getMyMarket(sellerEmail);
        Page<ConnectionRequest> page = requestRepository.findSentByMarket(market.getId(),
                (box == null ? ConnectionRequestBox.PENDING : box).getStatuses(), blankToNull(keyword), paging.toPageable());
        java.util.Map<Long, String> titles = proposalPort.proposalNames(page.getContent());
        java.util.Map<Long, String> periods = proposalPort.proposalPeriodTexts(page.getContent());
        return PageResponse.of(page.map(r -> new SentConnectionRequestItem(r.getId(), r.getStatus(), creatorOf(r.getCreator()),
                titles.get(r.getId()), periods.get(r.getId()), r.getRequestedAt(), r.getReplyDeadlineAt(), r.getClosedAt())));
    }

    public SentConnectionRequestDetail detail(String sellerEmail, Long requestId) {
        Market market = getMyMarket(sellerEmail);
        ConnectionRequest r = getMine(market, requestId);
        List<ConnectionRequestAttachmentItem> attachments = attachmentService.findByRequest(r.getId()).stream()
                .map(ConnectionRequestAttachmentItem::of).toList();
        Long threadId = r.getStatus() == ConnectionRequestStatus.ACCEPTED
                ? threadRepository.findByConnectionAndKind(r.getConnection(), ThreadKind.CONNECTION).map(t -> t.getId()).orElse(null)
                : null;
        ConnectionStatus pair = r.getConnection().getStatus();
        boolean canRequestAgain = !r.isPending() && r.getStatus() != ConnectionRequestStatus.ACCEPTED
                && pair != ConnectionStatus.REQUESTED && pair != ConnectionStatus.CONNECTED
                && ConnectionRequestService.isConnectable(r.getCreator());
        return new SentConnectionRequestDetail(r.getId(), r.getStatus(), r.getOrigin(), creatorOf(r.getCreator()),
                r.getMessage(), attachments, proposalPort.proposalSummary(r), r.getRequestedAt(), r.getReplyDeadlineAt(),
                r.getClosedAt(), threadId, r.isPending(), canRequestAgain);
    }

    @Transactional
    public SentConnectionRequestDetail cancel(String sellerEmail, Long requestId) {
        Market market = getMyMarket(sellerEmail);
        connectionRequestService.cancel(market, requestId, LocalDateTime.now());
        return detail(sellerEmail, requestId);
    }

    @Transactional
    public ConnectionRequestAttachmentService.PresignResult presign(String sellerEmail, String fileName, String contentType,
                                                                   Long sizeBytes) {
        Market market = getMyMarket(sellerEmail);
        return attachmentService.presign(market.getId(), fileName, contentType, sizeBytes, LocalDateTime.now());
    }

    @Transactional
    public ConnectionRequestAttachmentItem complete(String sellerEmail, Long attachmentId) {
        Market market = getMyMarket(sellerEmail);
        return ConnectionRequestAttachmentItem.of(attachmentService.complete(market.getId(), attachmentId, LocalDateTime.now()));
    }

    /** 브랜드는 자기가 올린 첨부만 받는다(요청 상태 무관 — 처리함도 남는다 · Y-6). */
    public ConnectionRequestAttachmentService.DownloadResult download(String sellerEmail, Long attachmentId) {
        Market market = getMyMarket(sellerEmail);
        ConnectionRequestAttachment a = attachmentService.get(attachmentId);
        if (!a.getMarketId().equals(market.getId()) || !a.isUploaded()) {
            throw new BusinessException(ErrorCode.ATTACHMENT_ACCESS_DENIED);
        }
        return attachmentService.download(a);
    }

    static SentConnectionRequestItem.CreatorSummary creatorOf(Creator c) {
        String image = c.getProfileImageUrl() != null ? c.getProfileImageUrl()
                : c.getUser() == null ? null : c.getUser().getProfileImageUrl();
        return new SentConnectionRequestItem.CreatorSummary(c.getId(), c.getShowroomName(), c.getShowroomAddress(), image,
                c.isWithdrawn() ? null : c.getFollowerCount(), c.isWithdrawn());
    }

    private ConnectionRequest getMine(Market market, Long requestId) {
        ConnectionRequest r = requestRepository.findDetailById(requestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND));
        if (!r.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.CONNECTION_REQUEST_NOT_FOUND);
        }
        return r;
    }

    private static String blankToNull(String keyword) {
        return keyword == null || keyword.isBlank() ? null : keyword.strip();
    }

    private Market getMyMarket(String sellerEmail) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
        return marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
    }
}
