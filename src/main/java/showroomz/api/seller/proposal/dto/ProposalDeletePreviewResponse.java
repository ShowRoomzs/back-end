package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "삭제 확인(P1b) — 「답을 기다리는 사람이 N명 있어요」")
public record ProposalDeletePreviewResponse(List<String> titles,
                                            @Schema(description = "기다리는 중인 받는 사람 수(사람 기준)", example = "4") long pendingRecipientCount) {
}
