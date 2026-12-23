package showroomz.domain.performance.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * 성과 화면의 상태 3종(1220 T-2) — {@link PerformanceStatus} 6종을 접은 것이다. 저장하지 않는다. 지급 여부는 정산 관리에서만 보이므로
 * 정산 확정 이후(지급 예정 · 지급 완료 · 지급 실패)는 모두 「정산 완료」다.
 */
@Getter
@RequiredArgsConstructor
public enum PerformanceStage {
    AGGREGATING("집계 중", PerformanceTone.NEUTRAL),
    ADJUSTING("조정 협의", PerformanceTone.WARNING),
    SETTLED("정산 완료", PerformanceTone.SUCCESS);

    private final String label;
    private final PerformanceTone tone;

    public static PerformanceStage of(PerformanceStatus status) {
        return switch (status) {
            case AGGREGATING, REVIEWING -> AGGREGATING;
            case ADJUSTING -> ADJUSTING;
            case PAYOUT_SCHEDULED, PAID, PAYOUT_FAILED -> SETTLED;
        };
    }

    /** 이 묶음에 드는 상태들 — 목록 필터가 쓴다. */
    public static Set<PerformanceStatus> statusesOf(Collection<PerformanceStage> stages) {
        Set<PerformanceStatus> result = EnumSet.noneOf(PerformanceStatus.class);
        for (PerformanceStatus status : PerformanceStatus.values()) {
            if (stages.contains(of(status))) {
                result.add(status);
            }
        }
        return result;
    }
}
