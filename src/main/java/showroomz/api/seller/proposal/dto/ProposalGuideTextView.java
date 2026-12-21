package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalGuideTextRenderer;

@Schema(description = "안내문(61 설계서 8-3) — 글자 수가 DM 한도 1,000자를 넘으면 overLimit=true(막지 않음)")
public record ProposalGuideTextView(String text, int length, boolean overLimit, int limit) {

    public static ProposalGuideTextView of(ProposalGuideTextRenderer.GuideText g) {
        return g == null ? null : new ProposalGuideTextView(g.text(), g.length(), g.overLimit(), ProposalGuideTextRenderer.DM_LIMIT);
    }
}
