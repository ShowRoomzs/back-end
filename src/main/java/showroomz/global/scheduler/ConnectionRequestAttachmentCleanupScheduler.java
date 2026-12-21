package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService;
import showroomz.domain.connection.service.ConnectionRequestAttachmentService.PurgeChunk;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 연결 요청에 붙지 않은 첨부 정리(61 설계서 12-2) — presign 만 받고 안 올린 것 · 올렸지만 요청을 보내지 않은 것 · 규칙 밖이라 걸러진 것.
 * 24시간이 지나면 S3 객체와 행을 지운다. 요청에 붙은 첨부(처리함 포함)는 건드리지 않는다.
 * 단일 인스턴스 전제라 분산 락은 두지 않는다({@link MessageAttachmentCleanupScheduler} 와 같음).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "proposal", name = "attachment-cleanup-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class ConnectionRequestAttachmentCleanupScheduler {

    static final Duration TTL = Duration.ofHours(24);
    private static final int CHUNK_SIZE = 200;
    private static final int MAX_SCANNED_PER_RUN = 1000;

    private final ConnectionRequestAttachmentService attachmentService;

    @Scheduled(cron = "0 15 * * * *", zone = "Asia/Seoul")
    public void cleanUp() {
        LocalDateTime threshold = LocalDateTime.now().minus(TTL);
        long cursor = 0L;
        int scanned = 0;
        int deleted = 0;
        while (scanned < MAX_SCANNED_PER_RUN) {
            PurgeChunk chunk = attachmentService.purgeOrphanChunk(threshold, cursor, CHUNK_SIZE);
            if (chunk.scanned() == 0) {
                break;
            }
            scanned += chunk.scanned();
            deleted += chunk.deleted();
            cursor = chunk.lastId();
            if (chunk.scanned() < CHUNK_SIZE) {
                break;
            }
        }
        if (deleted > 0) {
            log.info("연결 요청 첨부 정리 완료 - 삭제 {}건", deleted);
        }
    }
}
