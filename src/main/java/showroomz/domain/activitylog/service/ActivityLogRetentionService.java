package showroomz.domain.activitylog.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import showroomz.domain.activitylog.entity.ActivityLogRetentionState;
import showroomz.domain.activitylog.repository.ActivityLogRetentionStateRepository;
import showroomz.domain.performance.repository.GroupBuyTrafficSnapshotRepository;
import showroomz.domain.performance.service.GroupBuyTrafficSnapshotService;
import showroomz.domain.post.repository.PostImpressionRepository;
import showroomz.domain.post.service.PostDailyMetricRollup;
import showroomz.domain.product.repository.ProductDetailViewRepository;
import showroomz.domain.showroom.repository.ShowroomVisitRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.stream.Stream;

/**
 * 활동 로그 1년 보관 정리(12-03new 수정요청 I-3 · 처리방침 「방문자 식별값 · 게시물 노출 · 쇼룸 방문 · 상품 상세 조회 기록 — 수집일부터 1년」).
 *
 * <ol>
 *     <li>기간이 끝난 공구의 유입 숫자를 확정값으로 저장한다(I-5 · {@link GroupBuyTrafficSnapshotService}). 일별 · 시간대 값도 같이 남긴다(61 수정계획 8-2).
 *     이 기능 전에 확정값만 저장된 공구는 원본이 남아 있는 동안 나눠 채운다(백필).</li>
 *     <li>지울 경계 = 오늘 − 1년의 0시. 확정값이 아직 없는 공구가 그 전에 시작했으면 그 공구 시작일 0시로 당긴다 — 그 공구 성과에 필요한 로그를 남긴다.</li>
 *     <li>경계 전까지 하루씩: 게시물 일자별 집계(I-5) → 그날까지 원본 로그 삭제 → 진행 상태({@code raw_floor}) 갱신을 한 트랜잭션으로 한다.</li>
 * </ol>
 * 쇼룸 통계는 가장 긴 기간이 「최근 1년」이라 경계(1년 전 0시) 이후 로그만으로 계산된다 — 별도 집계가 없다.
 */
@Slf4j
@Service
public class ActivityLogRetentionService {

    /** 보관 기간 — 수집일부터 1년. */
    public static final int RETENTION_YEARS = 1;
    /** 한 번에 처리하는 최대 일수 — 처음 켜거나 밀렸을 때 한 번에 몰리지 않게 한다. */
    static final int MAX_DAYS_PER_RUN = 31;
    /** 확정값 저장 반복 상한 — 50건 × 40회. */
    private static final int MAX_SNAPSHOT_ROUNDS = 40;

    private final GroupBuyTrafficSnapshotService snapshotService;
    private final GroupBuyTrafficSnapshotRepository snapshotRepository;
    private final PostDailyMetricRollup rollup;
    private final PostImpressionRepository impressionRepository;
    private final ShowroomVisitRepository visitRepository;
    private final ProductDetailViewRepository productDetailViewRepository;
    private final ActivityLogRetentionStateRepository stateRepository;
    private final TransactionTemplate tx;

    public ActivityLogRetentionService(GroupBuyTrafficSnapshotService snapshotService,
                                       GroupBuyTrafficSnapshotRepository snapshotRepository,
                                       PostDailyMetricRollup rollup,
                                       PostImpressionRepository impressionRepository,
                                       ShowroomVisitRepository visitRepository,
                                       ProductDetailViewRepository productDetailViewRepository,
                                       ActivityLogRetentionStateRepository stateRepository,
                                       PlatformTransactionManager transactionManager) {
        this.snapshotService = snapshotService;
        this.snapshotRepository = snapshotRepository;
        this.rollup = rollup;
        this.impressionRepository = impressionRepository;
        this.visitRepository = visitRepository;
        this.productDetailViewRepository = productDetailViewRepository;
        this.stateRepository = stateRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public record Result(int snapshots, int breakdowns, int days, long deletedRows, LocalDateTime rawFloor) {
    }

    public Result run(LocalDateTime now) {
        int snapshots = 0;
        for (int round = 0; round < MAX_SNAPSHOT_ROUNDS; round++) {
            int saved = snapshotService.captureClosed(now);
            snapshots += saved;
            if (saved < GroupBuyTrafficSnapshotService.BATCH_SIZE) {
                break;
            }
        }

        LocalDateTime kept = stateRepository.findById(ActivityLogRetentionState.KEY)
                .map(ActivityLogRetentionState::getRawFloor)
                .orElse(LocalDateTime.of(2000, 1, 1, 0, 0));
        int breakdowns = 0;
        for (int round = 0; round < MAX_SNAPSHOT_ROUNDS; round++) {
            int saved = snapshotService.backfillBreakdown(kept, now);
            breakdowns += saved;
            if (saved < GroupBuyTrafficSnapshotService.BATCH_SIZE) {
                break;
            }
        }

        LocalDateTime target = now.minusYears(RETENTION_YEARS).toLocalDate().atStartOfDay();
        LocalDateTime pending = snapshotRepository.findEarliestStartWithoutSnapshot(target);
        if (pending != null && pending.toLocalDate().atStartOfDay().isBefore(target)) {
            target = pending.toLocalDate().atStartOfDay();
        }

        LocalDateTime floor = stateRepository.findById(ActivityLogRetentionState.KEY)
                .map(ActivityLogRetentionState::getRawFloor)
                .orElseGet(this::earliestLogDay);
        if (floor == null) {
            return new Result(snapshots, breakdowns, 0, 0, null);
        }
        int days = 0;
        long deleted = 0;
        while (floor.isBefore(target) && days < MAX_DAYS_PER_RUN) {
            LocalDate day = floor.toLocalDate();
            Long rows = tx.execute(status -> closeDay(day, now));
            deleted += rows == null ? 0 : rows;
            floor = floor.plusDays(1);
            days++;
        }
        return new Result(snapshots, breakdowns, days, deleted, days > 0 ? floor : null);
    }

    private long closeDay(LocalDate day, LocalDateTime now) {
        rollup.rollUp(day);
        LocalDateTime next = day.plusDays(1).atStartOfDay();
        long deleted = (long) impressionRepository.deleteOlderThan(next)
                + visitRepository.deleteOlderThan(next)
                + productDetailViewRepository.deleteOlderThan(next);
        ActivityLogRetentionState state = stateRepository.findById(ActivityLogRetentionState.KEY).orElse(null);
        if (state == null) {
            stateRepository.save(new ActivityLogRetentionState(next, now));
        } else {
            state.advanceTo(next, now);
        }
        return deleted;
    }

    /** 처음 돌 때의 시작점 — 세 원본 로그 중 가장 이른 날의 0시. 로그가 없으면 null. */
    private LocalDateTime earliestLogDay() {
        return Stream.of(impressionRepository.findEarliestViewedAt(), visitRepository.findEarliestVisitedAt(),
                        productDetailViewRepository.findEarliestViewedAt())
                .filter(java.util.Objects::nonNull)
                .min(LocalDateTime::compareTo)
                .map(at -> at.toLocalDate().atStartOfDay())
                .orElse(null);
    }
}
