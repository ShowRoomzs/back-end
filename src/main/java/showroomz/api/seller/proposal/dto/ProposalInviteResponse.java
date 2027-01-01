package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "공용 링크(69 계획 3-5) — [링크 복사]는 url, [안내문 복사]는 guideText.text")
public record ProposalInviteResponse(
        @Schema(example = "7KQ2M9XA") String code,
        @Schema(example = "https://studio.showroomz.co.kr/invite/7KQ2M9XA") String url,
        @Schema(description = "회신 기한 — 복사한 날 + N일(KST 23:59:59) · 「링크를 닫을 때까지」거나 새로 만들고 아직 복사하지 않은 링크면 null", nullable = true) LocalDateTime replyDeadlineAt,
        ProposalGuideTextView guideText) {
}
