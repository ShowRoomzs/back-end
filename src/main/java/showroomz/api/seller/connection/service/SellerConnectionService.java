package showroomz.api.seller.connection.service;

import lombok.RequiredArgsConstructor;
import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.connection.dto.ConnectRequest;
import showroomz.api.seller.connection.dto.ConnectResponse;
import showroomz.api.seller.connection.dto.ConnectionCodeCheckResponse;
import showroomz.api.seller.connection.dto.ConnectionCreatorSearchItem;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.entity.ConnectionRequest;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.user.type.UserStatus;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerConnectionService {

    private final showroomz.domain.proposal.repository.ProposalRepository proposalRepository;
    private final showroomz.domain.proposal.repository.ProposalSendRepository proposalSendRepository;

    private final ConnectionRequestService connectionRequestService;
    private final ConnectionRepository connectionRepository;
    private final showroomz.domain.connection.repository.ConnectionRequestRepository connectionRequestRepository;
    private final SellerRepository sellerRepository;
    private final MarketRepository marketRepository;
    private final CreatorRepository creatorRepository;

    /**
     * §13-6 쇼룸명 검색 — 결과에 현재 연결 상태를 함께 실어 [요청] 버튼/상태 배지를 애초에 갈라 보여준다.
     * 검색어는 필수다(1021 결정 노트 기-23 — 인플루언서 탐색은 베타 제외 · 연결 요청은 쇼룸명 검색 · 연결코드만). 빈 검색어로
     * 전체 목록을 훑는 길을 닫는다.
     */
    /** 쇼룸 검색 결과 최대 개수(Y-4) — 넘치면 화면 목록 안에서 스크롤한다. 페이지는 없다. */
    static final int SEARCH_LIMIT = 20;
    /** 쇼룸 검색 최소 글자 수(Y-4) — 띄어쓰기 · 밑줄 · 앞의 @를 뺀 뒤 센다. */
    static final int SEARCH_MIN_LENGTH = 2;

    /**
     * 쇼룸 검색(Y-4 · ui-partner-05 B1) — 연결 요청과 제안 보내기가 같이 쓴다. 규칙은
     * {@link ConnectionRepository#searchConnectableCreators} 참고. 응답 모양은 예전과 같은 {@link PageResponse}지만
     * 항상 첫 페이지 하나(최대 20명)이고 {@code pagingRequest}는 보지 않는다.
     */
    public PageResponse<ConnectionCreatorSearchItem> searchCreators(String sellerEmail, String keyword, PagingRequest pagingRequest) {
        return searchCreators(sellerEmail, keyword, null, pagingRequest);
    }

    /** @param proposalId 03a 보내기 창 — 주면 줄마다 「이 제안서의 답을 기다리는 중」을 붙인다(61 설계서 4-5). 남의 제안서면 404 */
    public PageResponse<ConnectionCreatorSearchItem> searchCreators(String sellerEmail, String keyword, Long proposalId,
                                                                    PagingRequest pagingRequest) {
        String normalized = normalizeKeyword(keyword);
        if (normalized.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "검색할 쇼룸명이나 아이디를 입력해 주세요.");
        }
        if (normalized.codePointCount(0, normalized.length()) < SEARCH_MIN_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "2글자부터 찾아요.");
        }
        Market market = getMyMarket(sellerEmail);

        Pageable first = PageRequest.of(0, SEARCH_LIMIT);
        List<ConnectionCreatorSearchItem> rows = connectionRepository.searchConnectableCreators(
                market.getId(), normalized, UserStatus.WITHDRAWN, first);
        attachRequests(market.getId(), rows);
        if (proposalId != null) {
            proposalRepository.findById(proposalId)
                    .filter(p -> !p.isDeleted() && p.getMarketId().equals(market.getId()))
                    .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
            java.util.Set<String> waitingKeys = new java.util.HashSet<>();
            proposalSendRepository.findByProposalIdAndStatusIn(proposalId,
                    showroomz.domain.proposal.type.ProposalSendStatus.WAITING).forEach(s -> waitingKeys.add(s.getRecipientKey()));
            rows.forEach(r -> r.markProposalPending(waitingKeys.contains(
                    showroomz.domain.proposal.entity.ProposalSend.creatorKey(r.getCreatorId()))));
        }
        return PageResponse.of(new PageImpl<>(rows, first, rows.size()));
    }

    /** 기다리는 요청 id · 최근 거절 시각 — 줄마다 따로 읽지 않는다. */
    private void attachRequests(Long marketId, List<ConnectionCreatorSearchItem> rows) {
        if (rows.isEmpty()) {
            return;
        }
        List<Long> creatorIds = rows.stream().map(ConnectionCreatorSearchItem::getCreatorId).toList();
        java.util.Map<Long, Long> pending = new java.util.HashMap<>();
        connectionRequestRepository.findPendingIdsByCreators(marketId, creatorIds)
                .forEach(row -> pending.put((Long) row[0], (Long) row[1]));
        java.util.Map<Long, java.time.LocalDateTime> rejected = new java.util.HashMap<>();
        connectionRequestRepository.findLastRejectedAtByCreators(marketId, creatorIds)
                .forEach(row -> rejected.put((Long) row[0], (java.time.LocalDateTime) row[1]));
        rows.forEach(row -> {
            row.attachRequest(pending.get(row.getCreatorId()));
            row.attachLastRejectedAt(row.getConnectionStatus() == null ? rejected.get(row.getCreatorId()) : null);
        });
    }

    /** 검색어 정규화 — 앞의 @ · 모든 공백 · 밑줄을 빼고 소문자로(리포지토리 비교식과 같은 모양). */
    static String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return "";
        }
        String s = keyword.strip();
        while (s.startsWith("@")) {
            s = s.substring(1);
        }
        return s.replaceAll("[\\s_]", "").toLowerCase(Locale.ROOT);
    }

    /**
     * §13-6 연결코드 확인 — 존재하지 않아도 예외가 아니라 found=false로 응답한다(정상적으로 자주 발생하는 입력 실수).
     * 검색(B1·B4)과 마찬가지로 현재 연결 상태를 함께 내려, 이미 연결됨/요청중인 상대는 [요청 보내기]를
     * 눌러 409를 받는 대신 화면에서 먼저 막을 수 있게 한다.
     */
    public ConnectionCodeCheckResponse checkConnectionCode(String sellerEmail, String code) {
        Market market = getMyMarket(sellerEmail);

        if (code == null || code.isBlank()) {
            return ConnectionCodeCheckResponse.notFound();
        }
        String normalized = code.trim().toUpperCase();

        return creatorRepository.findByConnectionCode(normalized)
                .filter(this::isConnectable)
                .map(creator -> ConnectionCodeCheckResponse.found(
                        creator.getId(),
                        creator.getShowroomName(),
                        creator.getFollowerCount(),
                        creator.getUser() == null ? null : creator.getUser().getProfileImageUrl(),
                        activeStatusOf(market, creator),
                        creator.getStatus() != showroomz.domain.member.creator.type.CreatorStatus.SUSPENDED))
                .orElseGet(ConnectionCodeCheckResponse::notFound);
    }

    /**
     * 중복 요청을 막아야 하는 상태만 돌려준다 — REJECTED/DISCONNECTED 이력은 재요청이 허용되므로
     * (requestConnection이 같은 행을 재사용한다) 화면에는 "이력 없음"과 똑같이 보여야 한다.
     */
    private ConnectionStatus activeStatusOf(Market market, Creator creator) {
        return connectionRepository.findByTypeAndMarketAndCreator(ConnectionType.PAIR, market, creator)
                .map(Connection::getStatus)
                .filter(status -> status == ConnectionStatus.REQUESTED || status == ConnectionStatus.CONNECTED)
                .orElse(null);
    }

    /**
     * 옛 연결 요청 경로(7-6 별칭 · {@code POST /v1/seller/connections}) — creatorId 또는 (숨긴) connectionCode 로 상대를 찾아 새 요청 서비스로 넘긴다.
     * 새 화면은 {@code POST /v1/seller/connection-requests} 를 쓴다. 응답의 connectionId 는 그대로다.
     */
    @Transactional
    public ConnectResponse requestConnection(String sellerEmail, ConnectRequest request) {
        Market market = getMyMarket(sellerEmail);
        Creator target = resolveTarget(request);
        ConnectionRequest created = connectionRequestService.request(market, target, null, List.of(),
                java.time.LocalDateTime.now());
        return new ConnectResponse(created.getConnection().getId(), created.getConnection().getStatus());
    }

    private Creator resolveTarget(ConnectRequest request) {
        boolean hasCreatorId = request.getCreatorId() != null;
        boolean hasCode = request.getConnectionCode() != null && !request.getConnectionCode().isBlank();

        if (hasCreatorId == hasCode) {
            // 둘 다 없거나 둘 다 있으면 안 됨
            throw new BusinessException(hasCreatorId
                    ? ErrorCode.CONNECTION_TARGET_AMBIGUOUS
                    : ErrorCode.CONNECTION_TARGET_REQUIRED);
        }

        if (hasCreatorId) {
            return creatorRepository.findById(request.getCreatorId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
        }
        String normalized = request.getConnectionCode().trim().toUpperCase();
        return creatorRepository.findByConnectionCode(normalized)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }

    private boolean isConnectable(Creator creator) {
        return ConnectionRequestService.isConnectable(creator);
    }

    private Market getMyMarket(String sellerEmail) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.SELLER_NOT_FOUND));
        return marketRepository.findBySeller(seller)
                .orElseThrow(() -> new BusinessException(ErrorCode.MARKET_NOT_FOUND));
    }
}
