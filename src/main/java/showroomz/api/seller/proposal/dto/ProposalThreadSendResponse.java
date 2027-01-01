package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "스레드 보내기 결과 — 화면은 그 스레드의 카드로 간다")
public record ProposalThreadSendResponse(@Schema(example = "90") Long sendId, @Schema(example = "17") Long threadId,
                                         @Schema(description = "제안서 카드 메시지 id") Long messageId,
                                         @Schema(description = "false = 같은 멱등키로 이미 보낸 것") boolean created) {
}
