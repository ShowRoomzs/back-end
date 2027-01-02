package showroomz.api.creator.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.utils.LockConflictRetry;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 심사 중인 신청자는 로그인 토큰을 받지 못해 초대 수락 API 를 부를 수 없다 — 로그인에 실어 보낸 초대 코드를 여기서 그 신청에 묶는다(승인된 때
 * 수락된다). 로그인 트랜잭션은 403 으로 되돌아가므로 그 <b>바깥</b>(컨트롤러)에서 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingApplicantInviteBinder {

    private final ProposalInviteService inviteService;
    private final UserRepository userRepository;

    /** @return 그대로 던질 403 — 초대를 처리했으면 {@code inviteOutcome} 이 붙는다. 초대가 실패해도 로그인 응답은 바뀌지 않는다 */
    public BusinessException bind(PendingApplicantLoginException login, String inviteCode, String visitorToken) {
        if (!StringUtils.hasText(inviteCode)) {
            return login;
        }
        try {
            ProposalInviteService.ClaimResult result = userRepository.findById(login.getUserId())
                    .map(user -> LockConflictRetry.call(
                            () -> inviteService.claim(inviteCode.trim(), user, null, visitorToken, LocalDateTime.now())))
                    .orElse(null);
            return result == null ? login
                    : new DetailedBusinessException(login.getErrorCode(), Map.of("inviteOutcome", result.outcome().name()));
        } catch (RuntimeException e) {
            log.warn("심사 중 로그인의 초대 연결 실패: userId={}, cause={}", login.getUserId(), e.toString());
            return login;
        }
    }
}
