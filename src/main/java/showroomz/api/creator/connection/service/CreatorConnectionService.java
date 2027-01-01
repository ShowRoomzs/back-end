package showroomz.api.creator.connection.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.creator.connection.dto.ConnectionCodeResponse;
import showroomz.api.creator.connection.dto.ConnectionRequestItem;
import showroomz.api.creator.connection.type.ConnectionRequestStatusFilter;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.service.ConnectionRequestService;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.ConnectionCodeGenerator;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CreatorConnectionService {

    private final ConnectionRequestService connectionRequestService;
    private final ConnectionRepository connectionRepository;
    private final UserRepository userRepository;
    private final CreatorRepository creatorRepository;

    /**
     * §14-3 요청함 탭 — 받은 연결 요청 목록(브랜드가 발신 주체, §13-6).
     * status=REQUESTED면 미처리만, ALL이면 요청·수락·거절을 모두 내려준다.
     * keyword는 좌측 목록 상단의 "브랜드명 검색"(S12·S13) — 비어 있으면 전체.
     */
    public PageResponse<ConnectionRequestItem> getRequests(String creatorEmail,
                                                           ConnectionRequestStatusFilter status,
                                                           String keyword,
                                                           PagingRequest pagingRequest) {
        Creator creator = getMyCreator(creatorEmail);

        Page<ConnectionRequestItem> page = connectionRepository
                .findRequestsByCreator(creator, status.getStatuses(), normalizeKeyword(keyword),
                        pagingRequest.toPageable())
                .map(c -> new ConnectionRequestItem(
                        c.getId(),
                        c.getMarket().getId(),
                        c.getMarket().getMarketName(),
                        c.getMarket().getMarketImageUrl(),
                        c.getStatus(),
                        c.getRequestedAt(),
                        !c.getMarket().isSuspended()));
        return PageResponse.of(page);
    }

    private static String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    /** 옛 수락 경로(7-6 별칭 — 쌍 id) — 그 쌍의 기다리는 요청을 찾아 새 요청 서비스로 넘긴다(연결만 수락). */
    @Transactional
    public void accept(String creatorEmail, Long connectionId) {
        Creator creator = getMyCreator(creatorEmail);
        Long requestId = connectionRequestService.findPendingRequestId(creator, connectionId);
        connectionRequestService.accept(creator, requestId, false, null, java.time.LocalDateTime.now());
    }

    /** 옛 거절 경로(7-6 별칭 — 쌍 id). */
    @Transactional
    public void reject(String creatorEmail, Long connectionId) {
        Creator creator = getMyCreator(creatorEmail);
        Long requestId = connectionRequestService.findPendingRequestId(creator, connectionId);
        connectionRequestService.reject(creator, requestId, java.time.LocalDateTime.now());
    }

    public ConnectionCodeResponse getMyConnectionCode(String creatorEmail) {
        Creator creator = getMyCreator(creatorEmail);
        return new ConnectionCodeResponse(creator.getConnectionCode(), creator.getConnectionCodeIssuedAt());
    }

    /** §13-6 — 인플루언서가 원하면 재발급 가능(쇼룸 스튜디오 UI는 §14-8 미결, BE 선행 구현). */
    @Transactional
    public ConnectionCodeResponse reissueConnectionCode(String creatorEmail) {
        Creator creator = getMyCreator(creatorEmail);
        String newCode = ConnectionCodeGenerator.generateUnique(creatorRepository::existsByConnectionCode);
        creator.reissueConnectionCode(newCode);
        return new ConnectionCodeResponse(creator.getConnectionCode(), creator.getConnectionCodeIssuedAt());
    }

    private Creator getMyCreator(String creatorEmail) {
        Users user = userRepository.findByUsername(creatorEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return creatorRepository.findByUser(user)
                .orElseThrow(() -> new BusinessException(ErrorCode.CREATOR_NOT_FOUND));
    }
}
