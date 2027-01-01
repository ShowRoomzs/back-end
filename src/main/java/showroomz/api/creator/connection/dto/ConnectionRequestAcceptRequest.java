package showroomz.api.creator.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 요청함 [수락](S12b) — 기본은 연결만. */
public record ConnectionRequestAcceptRequest(
        @Schema(description = "붙어 온 제안서도 함께 수락 — 붙은 것이 없으면 400", example = "false") Boolean acceptProposal,
        @Schema(description = "[acceptProposal=true] 화면에서 본 제안서 사본 — 상세의 proposal.snapshotId. 그 사이 브랜드가 고쳤으면 409 PROPOSAL_CONTENT_CHANGED",
                example = "512", nullable = true) Long snapshotId) {

    public boolean withProposal() {
        return Boolean.TRUE.equals(acceptProposal);
    }
}
