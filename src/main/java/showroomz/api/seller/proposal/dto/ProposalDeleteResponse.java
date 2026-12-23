package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "삭제 결과")
public record ProposalDeleteResponse(@Schema(example = "2") int deletedCount,
                                     @Schema(description = "함께 취소한 보낸 건 수", example = "4") int canceledSendCount) {
}
