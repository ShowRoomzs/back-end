package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.service.ProposalSendability;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "제안서 상세(P4)")
public record ProposalDetailResponse(
        @Schema(example = "12") Long proposalId,
        @Schema(description = "고칠 때 그대로 보낸다", example = "4") Long version,
        LocalDateTime createdAt,
        LocalDateTime modifiedAt,
        @Schema(description = "원본 — 폼 모양 그대로(brandIntro · brandIntroBase 는 null · 소개는 brand 에)") ProposalForm form,
        @Schema(description = "담은 상품의 지금 값(정가 · 썸네일 · 옵션) — 담은 순") List<ContractFormSourcesResponse.ProductOption> products,
        ProposalBrandView brand,
        ProposalShippingView shipping,
        ProposalSendability sendability,
        @Schema(description = "수락 · 거절 — 사람 기준") Stats stats,
        @Schema(description = "보낸 사람 앞 8명(최근 보낸 순)") List<ProposalRecipientItem> recentRecipients,
        @Schema(description = "보낸 사람 전체 수", example = "12") long recipientCount,
        PublicLink publicLink) {

    @Schema(name = "ProposalStats")
    public record Stats(long acceptCount, long rejectCount) {
    }

    @Schema(name = "ProposalPublicLinkState")
    public record PublicLink(
            @Schema(description = "NONE(만든 적 없음) · OPEN · CLOSED") String status,
            @Schema(description = "[OPEN] 열린 공용 링크 주소", nullable = true) String url,
            @Schema(description = "공용 링크로 들어온 신청 수") long applicantCount,
            @Schema(description = "[CLOSED] 닫은 때", nullable = true) LocalDateTime closedAt) {
    }
}
