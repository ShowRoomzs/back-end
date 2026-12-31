package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.domain.proposal.service.ProposalForm;

import java.util.List;

@Schema(description = "제안서 작성 재료(P1a · P2)")
public record ProposalFormSourcesResponse(
        @Schema(description = "진열 상품 전량(이름 순) — 옵션 · 정가와 함께") List<ContractFormSourcesResponse.ProductOption> products,
        ProposalBrandView brand,
        ProposalShippingView shipping,
        @Schema(description = "담당자 기본값 — 판매자 계정 이름 · 이메일 · 연락처") Contact contactDefaults,
        @Schema(description = "새 제안서의 처음 값(AK-74) — 담당자 · 브랜드 소개 · 회신 기한 14일만 채우고 나머지는 비운다") ProposalForm draft,
        @Schema(description = "지금 살아 있는 제안서 수", example = "3") long liveCount,
        @Schema(example = "10") int limit,
        @Schema(description = "「공구 전용 링크로 판매」를 고를 수 있는가 — 링크에서 연락처를 받기 시작하기 전에는 false") boolean externalLinkAvailable) {

    @Schema(name = "ProposalContactDefaults")
    public record Contact(String name, String email, @Schema(nullable = true) String phone) {
    }
}
