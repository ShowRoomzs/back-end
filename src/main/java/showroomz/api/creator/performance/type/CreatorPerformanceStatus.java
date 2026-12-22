package showroomz.api.creator.performance.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import showroomz.domain.performance.type.PerformanceStatus;
import showroomz.domain.performance.type.PerformanceTone;

/**
 * 스튜디오 성과 상태 3종(49 스튜디오 성과 설계서 0-3 · 1220 T-2 · Z-8 ⑤) — 공통 상태({@link PerformanceStatus})를 접은 것이다. 저장하지 않는다.
 *
 * <p>정산이 <b>확정되면</b> 「정산 완료」다 — 지급 예정 · 지급 완료 · 지급 실패를 나누지 않는다(지급 여부는 정산 관리에서만 · 스튜디오 09 rev.5).
 * 접는 기준은 파트너센터({@link showroomz.domain.performance.type.PerformanceStage})와 같다.
 */
@Getter
@RequiredArgsConstructor
public enum CreatorPerformanceStatus {
    COLLECTING("집계 중", PerformanceTone.NEUTRAL),
    ADJUSTING("조정 협의", PerformanceTone.WARNING),
    SETTLED("정산 완료", PerformanceTone.SUCCESS);

    private final String label;
    private final PerformanceTone tone;

    public static CreatorPerformanceStatus of(PerformanceStatus status) {
        return switch (status) {
            case AGGREGATING, REVIEWING -> COLLECTING;
            case ADJUSTING -> ADJUSTING;
            case PAYOUT_SCHEDULED, PAID, PAYOUT_FAILED -> SETTLED;
        };
    }
}
