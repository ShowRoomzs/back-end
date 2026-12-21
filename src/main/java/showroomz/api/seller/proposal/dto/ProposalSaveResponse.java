package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "제안서 저장 결과 — 다음 고침에 version 을 그대로 보낸다")
public record ProposalSaveResponse(@Schema(example = "12") Long proposalId, @Schema(example = "4") Long version) {
}
