package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalSendability;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "내 제안서 목록(P1) — 살아 있는 것 전부(≤ 10) · 최근 고친 순")
public record ProposalListResponse(List<Item> items, @Schema(example = "3") int total, @Schema(example = "10") int limit) {

    @Schema(name = "ProposalListItem")
    public record Item(
            @Schema(example = "12") Long proposalId,
            @Schema(example = "겨울 보습 라인 공구 제안") String title,
            @Schema(description = "상품 썸네일 앞 3개") List<String> thumbnails,
            @Schema(example = "3") int productCount,
            @Schema(description = "수락 — 사람 기준(그 사람에게 보낸 최신 건 · 0-3)", example = "2") long acceptCount,
            @Schema(description = "거절 — 사람 기준", example = "1") long rejectCount,
            LocalDateTime modifiedAt,
            @Schema(description = "오늘 보낼 수 있는가 — OK 가 아니면 목록에 「기간 지남」 회색") ProposalSendability sendability) {
    }
}
