package showroomz.api.admin.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 입점 신청 상세의 「이전 반려 이력 있음」(12-03 수정요청 A-2) — 같은 연락처(인플루언서) · 사업자등록번호(브랜드) 해시로 찾은 이전 반려.
 * <b>참고용</b>이다 — 신청을 막거나 자동 반려하지 않는다. 해시는 반려 + 1년에 지워지므로(A-3) 그보다 오래된 반려는 나오지 않는다.
 */
@Schema(name = "PreviousRejection", description = "이전 반려 이력 1건 — 참고용(신청을 막지 않는다)")
public record PreviousRejection(
        @Schema(description = "이전 신청 id", example = "41") Long applicationId,
        @Schema(description = "반려일시(UTC)", example = "2026-03-02T05:10:00Z") LocalDateTime rejectedAt,
        @Schema(description = "반려 사유 코드", example = "SUSPECTED_FAKE_FOLLOWERS", nullable = true) String reasonType,
        @Schema(description = "반려 사유 표시명(운영자용)", example = "허위 팔로워 의심", nullable = true) String reasonLabel,
        @Schema(description = "상세 사유", example = "팔로워 대비 반응 수치가 비정상", nullable = true) String reasonDetail
) {
}
