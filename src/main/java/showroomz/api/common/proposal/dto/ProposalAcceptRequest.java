package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "제안 수락 — 화면에서 본 내용(71 계획 3-10)")
public record ProposalAcceptRequest(
        @Schema(description = "화면에서 본 제안서의 사본 번호 — 조회 · 상세 · 카드의 snapshotId 를 그대로. 그 사이 브랜드가 고쳤으면 409 `PROPOSAL_CONTENT_CHANGED`. "
                + "없으면 검사하지 않는다", example = "512", nullable = true) Long snapshotId) {

    /** 본문 없이 부르는 옛 화면도 받는다. */
    public static Long snapshotIdOf(ProposalAcceptRequest request) {
        return request == null ? null : request.snapshotId();
    }
}
