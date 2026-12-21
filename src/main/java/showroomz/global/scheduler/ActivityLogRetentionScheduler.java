package showroomz.global.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.domain.activitylog.service.ActivityLogRetentionService;

import java.time.LocalDateTime;

/**
 * 활동 로그 1년 보관 정리 배치(12-03new 수정요청 I-3 · I-5) — 매일 04:40. 공구 유입 확정값 저장 → 게시물 일자별 집계 → 수집일 + 1년 지난
 * 게시물 노출 · 쇼룸 방문 · 상품 상세 조회 로그 삭제. 기존 노출 로그 정리 배치({@code post.impression-retention-days} · 기본 미삭제)를 대체한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "activity-log", name = "retention-scheduler-enabled", havingValue = "true",
        matchIfMissing = true)
public class ActivityLogRetentionScheduler {

    private final ActivityLogRetentionService retentionService;

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Seoul")
    public void tick() {
        try {
            ActivityLogRetentionService.Result result = retentionService.run(LocalDateTime.now());
            if (result.snapshots() > 0 || result.breakdowns() > 0 || result.days() > 0) {
                log.info("활동 로그 보관 정리 - 공구 확정값 {}건 · 일별 · 시간대 백필 {}건 · 집계 {}일 · 원본 삭제 {}행 · 경계 {}",
                        result.snapshots(), result.breakdowns(), result.days(), result.deletedRows(), result.rawFloor());
            }
        } catch (Exception e) {
            log.error("활동 로그 보관 정리 실패", e);
        }
    }
}
