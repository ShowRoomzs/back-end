package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.api.admin.broadcast.service.AdminBroadcastAttachmentService;
import showroomz.api.admin.broadcast.service.AdminBroadcastSender;

import java.time.LocalDateTime;

/** 운영팀 전체 메시지(68 계획 · AJ-52) — 보내다 멈춘 것을 잇고(1분), 올리고 보내지 않은 첨부를 지운다(매일 04:35). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "message", name = "broadcast-scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class OperatorBroadcastScheduler {

    private static final int MAX_PER_RUN = 1000;

    private final AdminBroadcastSender sender;
    private final AdminBroadcastAttachmentService attachments;

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void resume() {
        sender.resume(LocalDateTime.now());
    }

    @Scheduled(cron = "0 35 4 * * *", zone = "Asia/Seoul")
    public void purgeUnsentAttachments() {
        int deleted = attachments.purgeUnsent(LocalDateTime.now(), MAX_PER_RUN);
        if (deleted > 0) {
            log.info("전체 메시지의 보내지 않은 첨부 정리 - {}건", deleted);
        }
    }
}
