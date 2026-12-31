package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalRecipientTab;

import java.util.List;
import java.util.Map;

@Schema(description = "보낸 사람 목록(P4a) — 사람마다 최신 건 · 최근 보낸 순 · 페이지 없음")
public record ProposalRecipientListResponse(
        @Schema(description = "탭 숫자(ALL · WAITING · ACCEPTED · REJECTED · ENDED) — ALL · REJECTED 는 링크에서 거절한 이름 없는 사람을, ALL · ACCEPTED 는 보관 기한이 지나 지운 연락처를 더한 수") Map<ProposalRecipientTab, Long> tabs,
        List<ProposalRecipientItem> items,
        @Schema(description = "「이름 없음 N명」 — 링크에서 거절한 사람(전체 · 거절 탭의 맨 아래)", example = "6") long anonymousDeclineCount) {
}
