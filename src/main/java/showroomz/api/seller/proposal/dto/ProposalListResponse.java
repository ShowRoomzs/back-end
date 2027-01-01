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
            @Schema(example = "겨울 보습 라인 공구 제안", description = "제목 — 브랜드만 보는 메모") String title,
            @Schema(description = "상품 썸네일 앞 3개") List<String> thumbnails,
            @Schema(example = "3") int productCount,
            @Schema(description = "수락 인원 — 사람마다 최신 건 + 링크에서 연락처로 수락한 사람(지운 연락처 포함)", example = "2") long acceptCount,
            @Schema(description = "거절 인원 — 사람마다 최신 건(링크에서 이름 없이 거절한 사람은 세지 않는다)", example = "1") long rejectCount,
            LocalDateTime modifiedAt,
            @Schema(description = "오늘 보낼 수 있는가 — OK 가 아니면 고칠 상품이 있다") ProposalSendability sendability) {
    }
}
