package showroomz.api.seller.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 보낸 뒤 화면은 「보낸 요청」 탭의 그 줄을 연다(B2). */
public record ConnectionRequestCreateResponse(
        @Schema(example = "31") Long requestId,
        @Schema(example = "12") Long connectionId,
        @Schema(description = "붙인 제안서 보낸 건 id — 제안서를 붙였을 때만", nullable = true) Long proposalSendId) {
}
