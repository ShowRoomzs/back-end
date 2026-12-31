package showroomz.api.admin.user.service;

import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.member.user.entity.UserSanction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.user.dto.AdminUserDto.ReleaseRequest;
import showroomz.api.admin.user.dto.AdminUserDto.StatusResult;
import showroomz.api.admin.user.dto.AdminUserDto.SuspendRequest;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.member.user.service.UserSanctionService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;

/**
 * 소비자 정지 · 해제(51-6 설계서 2절) — 운영자를 확인해 도메인 서비스에 넘기고, 갱신된 상태 카드와 처리 이력 최신 5건으로 답한다(상세 전체를
 * 다시 부르지 않게). 정지 · 해제의 규칙은 {@link UserSanctionService}가 정본이다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminUserCommandService {

    private static final int HISTORY_LIMIT = 5;

    private final UserSanctionService sanctionService;
    static final String RELEASE_ANSWER = "보내 주신 소명을 확인해 계정 이용 정지를 해제했어요. 지금부터 다시 이용하실 수 있어요.";

    private final UserRepository userRepository;
    private final showroomz.domain.inquiry.repository.OneToOneInquiryRepository inquiryRepository;
    private final showroomz.api.admin.inquiry.service.AdminInquiryService inquiryService;
    private final AdminOperatorResolver operators;
    private final AdminUserStatusCardAssembler statusCards;
    private final AdminUserHistoryReader historyReader;
    private final showroomz.domain.member.common.service.SanctionTermPolicy termPolicy;

    public StatusResult suspend(Long userId, Long operatorId, SuspendRequest request) {
        // 종료일 필수(소비자 약관 제31조 · 2026-11-29 수정 요청 2) — 기간 없는 정지는 받지 않는다.
        termPolicy.requireUserEndsOn(request.endsOn(), LocalDateTime.now());
        String operatorName = operators.operatorName(operatorId);
        sanctionService.suspend(userId, request.reason(), request.reasonDetail(), request.endsOn(), operatorId,
                operatorName, LocalDateTime.now());
        return result(userId);
    }

    public StatusResult release(Long userId, Long operatorId, ReleaseRequest request) {
        String operatorName = operators.operatorName(operatorId);
        UserSanction released = sanctionService.release(userId, request == null ? null : request.reason(), operatorId,
                operatorName, LocalDateTime.now());
        // 소명 문의에 결과를 남기고 답변완료로(1226 AJ-2). 기간이 끝나 자동으로 풀릴 때는 답변을 만들지 않는다.
        if (released != null) {
            inquiryRepository.findFirstBySanctionIdAndStatusOrderByIdDesc(released.getId(), InquiryStatus.WAITING)
                    .ifPresent(inquiry -> inquiryService.answerWithResult(inquiry, operatorId, RELEASE_ANSWER));
        }
        return result(userId);
    }

    private StatusResult result(Long userId) {
        Users user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return new StatusResult(statusCards.statusCard(user), historyReader.summary(user, HISTORY_LIMIT));
    }
}
