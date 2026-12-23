package showroomz.api.creator.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 요청함 [수락](S12b) — 기본은 연결만. */
public record ConnectionRequestAcceptRequest(
        @Schema(description = "붙어 온 제안서도 함께 수락 — 붙은 것이 없으면 400", example = "false") Boolean acceptProposal) {

    public boolean withProposal() {
        return Boolean.TRUE.equals(acceptProposal);
    }
}
