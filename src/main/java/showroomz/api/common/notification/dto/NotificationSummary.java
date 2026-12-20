package showroomz.api.common.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 종 배지 — 파트너는 안 읽은 수(숫자 배지), 쇼룸 스튜디오 탑바는 숫자 없이 빨간 점이라 존재 여부만 쓴다(개편정리 2026-12-09 2-4). 60초 폴링.
 */
@Schema(description = "알림 배지")
public record NotificationSummary(
        @Schema(description = "안 읽은 알림 수(보관 기간 안) — 0이면 배지 없음", example = "3") long unreadCount,
        @Schema(description = "안 읽은 알림이 있는가 — 스튜디오 탑바 빨간 점(개수는 쓰지 않는다)", example = "true") boolean hasUnread) {

    public NotificationSummary(long unreadCount) {
        this(unreadCount, unreadCount > 0);
    }
}
