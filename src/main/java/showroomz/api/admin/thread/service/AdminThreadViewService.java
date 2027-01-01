package showroomz.api.admin.thread.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.thread.dto.AdminThreadDto.ThreadView;
import showroomz.api.admin.thread.dto.AdminThreadDto.ViewSession;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.entity.ThreadViewLog;
import showroomz.domain.message.repository.ThreadViewLogRepository;
import showroomz.domain.message.type.ThreadViewReason;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 브랜드 · 인플루언서 스레드 열람(68 계획 · AJ-48 · AJ-56) — 사유를 고르면 기록 한 줄이 남고 그 운영자에게 10분 동안 열린다. 메시지와 첨부는
 * {@link AdminThreadAccess#requireContentReadable}이 이 기록을 보고 막는다.
 */
@Service
@RequiredArgsConstructor
public class AdminThreadViewService {

    private final AdminThreadAccess access;
    private final AdminOperatorResolver operators;
    private final ThreadViewLogRepository logs;

    @Transactional
    public ViewSession open(Long threadId, Long operatorId, ThreadViewReason reason, String ipAddress) {
        operators.operatorName(operatorId);
        MessageThread thread = access.requirePairThread(threadId);
        // 금액 사실 확인 · 문의 응대는 이슈에서 여는 사유다 — 이슈가 없었던 두 사람에게는 쓸 수 없다.
        if (!reason.isFromSearch() && !access.hadIssue(thread)) {
            throw new BusinessException(ErrorCode.THREAD_VIEW_REASON_INVALID);
        }
        LocalDateTime now = LocalDateTime.now();
        ThreadViewLog log = logs.findFirstByOperatorIdAndThreadIdAndExpiresAtAfterOrderByIdDesc(operatorId, threadId, now)
                .filter(open -> open.getReason() == reason)
                .orElseGet(() -> logs.save(ThreadViewLog.open(threadId, operatorId, reason, now, ipAddress)));
        return new ViewSession(threadId, log.getExpiresAt(), viewsOf(threadId));
    }

    /** [스레드 닫기] — 열려 있지 않아도 성공이다. */
    @Transactional
    public void close(Long threadId, Long operatorId) {
        operators.operatorName(operatorId);
        logs.close(operatorId, threadId, LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public List<ThreadView> viewsOf(Long threadId) {
        List<ThreadViewLog> rows = logs.findByThreadIdOrderByIdDesc(threadId);
        Map<Long, String> names = operators.namesOf(rows.stream().map(ThreadViewLog::getOperatorId).distinct().toList());
        return rows.stream().map(row -> toView(row, names)).toList();
    }

    static ThreadView toView(ThreadViewLog log, Map<Long, String> names) {
        return new ThreadView(names.get(log.getOperatorId()), log.getReason(), log.getReason().getLabel(), log.getViewedAt());
    }
}
