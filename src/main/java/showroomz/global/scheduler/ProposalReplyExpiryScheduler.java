package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.service.ProposalSendService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 제안 회신 기한 자동 마감(61 설계서 5-5) — 10분마다 · 한 번에 500건 · 건마다 따로 트랜잭션(한 건 실패가 나머지를 막지 않음).
 * 붙은 연결 요청도 같이 마감되고 쌍은 CLOSED. 가입 심사 중(APPLIED)은 대상이 아니다. 알림 없음.
 * 응답 경로도 기한을 다시 보므로 배치가 늦어도 기한 지난 수락은 막힌다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "proposal", name = "reply-expiry-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class ProposalReplyExpiryScheduler {

    static final int BATCH_SIZE = 500;

    private final ProposalSendRepository sendRepository;
    private final ProposalSendService sendService;

    @Scheduled(cron = "0 */10 * * * *", zone = "Asia/Seoul")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        List<Long> ids = sendRepository.findIdsDueForExpiry(now, PageRequest.of(0, BATCH_SIZE));
        int expired = 0;
        for (Long id : ids) {
            try {
                if (sendService.expire(id, now)) {
                    expired++;
                }
            } catch (Exception e) {
                log.warn("제안 자동 마감 실패 - sendId: {}", id, e);
            }
        }
        if (expired > 0) {
            log.info("제안 자동 마감 완료 - {}건", expired);
        }
    }
}
