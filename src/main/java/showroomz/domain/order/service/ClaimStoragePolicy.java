package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.type.StoragePhase;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.utils.KstDates;

import java.time.LocalDateTime;

/**
 * 거절 보류 상품의 보관 기한(35 설계서 1-9) — <b>저장하지 않는 계산값</b>이다. 고지가 N회(2) 이상 쌓였을 때
 * 최종 고지일 + M개월(3)의 끝. 고지가 더해지면 기한이 밀린다(「최종 고지일 = 마지막 고지」 잠정 · §35-9 B-7 ③).
 * 목록 · 상세 · 폐기 가드 · 앱 · 어드민이 같은 값을 읽도록 여기 한 곳에 모은다.
 */
@Component
@RequiredArgsConstructor
public class ClaimStoragePolicy {

    private final OrderProperties orderProperties;

    /**
     * 클레임의 보관 기한 — 고지가 모자라면 null. 이의로 멈췄던 날수를 더한다(1220 수정계획 4-2). 지금 멈춰 있으면 멈추기 전 값이다 —
     * 화면은 {@link OrderClaim#isDeadlinePaused()}로 멈춤을 표시한다.
     */
    public LocalDateTime storageDueAt(OrderClaim claim) {
        LocalDateTime dueAt = storageDueAt(claim.getNoticeCount(), claim.getLastNoticeAt());
        return dueAt == null ? null : dueAt.plusDays(claim.getDisputePausedDays());
    }

    /** 클레임의 보관 단계 — 이의 처리로 멈춘 동안에는 기한이 지나지 않는다(폐기할 수 없다). */
    public StoragePhase phase(OrderClaim claim, LocalDateTime now) {
        LocalDateTime dueAt = storageDueAt(claim);
        if (dueAt == null) {
            return StoragePhase.NOTICE_PENDING;
        }
        return !claim.isDeadlinePaused() && now.isAfter(dueAt) ? StoragePhase.EXPIRED : StoragePhase.STORING;
    }

    /** 고지가 모자라면 null — 기한 미정. */
    public LocalDateTime storageDueAt(int noticeCount, LocalDateTime lastNoticeAt) {
        OrderProperties.Claim claim = orderProperties.getClaim();
        if (lastNoticeAt == null || noticeCount < claim.getStorageRequiredNotices()) {
            return null;
        }
        return KstDates.endOfDay(KstDates.toKstDate(lastNoticeAt).plusMonths(claim.getStorageMonths()));
    }

    public StoragePhase phase(int noticeCount, LocalDateTime lastNoticeAt, LocalDateTime now) {
        LocalDateTime dueAt = storageDueAt(noticeCount, lastNoticeAt);
        if (dueAt == null) {
            return StoragePhase.NOTICE_PENDING;
        }
        return now.isAfter(dueAt) ? StoragePhase.EXPIRED : StoragePhase.STORING;
    }
}
