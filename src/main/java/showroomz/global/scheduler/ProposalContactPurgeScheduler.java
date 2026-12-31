package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.service.ProposalContactEraser;

import java.time.LocalDateTime;

/**
 * 제안 링크에서 받은 연락처 파기(69 계획 3-9) — 매일 04:20. 받은 날 + 6개월이 지난 것을 지운다.
 * 연락처 받기({@code proposal.contact-accept-enabled})를 꺼도 이 배치는 켜 둔다 — 이미 받은 것은 기한에 지워져야 한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "proposal", name = "contact-purge-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class ProposalContactPurgeScheduler {

    private static final int MAX_PER_RUN = 1_000;

    private final ProposalContactRepository contactRepository;
    private final ProposalContactEraser eraser;

    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        int purged = 0;
        for (Long id : contactRepository.findIdsDueForPurge(now, PageRequest.of(0, MAX_PER_RUN))) {
            try {
                if (eraser.purgeExpired(id, now)) {
                    purged++;
                }
            } catch (Exception e) {
                log.error("제안 연락처 파기 실패 - contactId: {}", id, e);
            }
        }
        if (purged > 0) {
            log.info("제안 연락처 파기 - {}건", purged);
        }
    }
}
