package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalRecipientTab;

import java.util.List;
import java.util.Map;

@Schema(description = "보낸 사람 목록(P4a) — 사람마다 최신 건 · 최근 보낸 순 · 페이지 없음")
public record ProposalRecipientListResponse(
        @Schema(description = "탭 숫자(ALL · WAITING · ACCEPTED · REJECTED · ENDED) — 목록에 보이는 사람 수. 링크에서 이름 없이 거절한 사람 · 보관 기한이 지나 지운 연락처는 세지 않는다") Map<ProposalRecipientTab, Long> tabs,
        List<ProposalRecipientItem> items) {
}
