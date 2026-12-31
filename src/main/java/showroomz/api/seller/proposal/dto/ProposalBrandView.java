package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.service.MarketDescriptionPolicy;

@Schema(description = "[1 브랜드 소개] 읽기 전용 칸 + 프로필 소개(새 제안서의 처음 값)")
public record ProposalBrandView(
        @Schema(example = "3") Long marketId,
        @Schema(example = "퓨어랩") String name,
        @Schema(nullable = true) String logoUrl,
        @Schema(description = "공식 채널 — 없으면 줄째 빠짐", nullable = true) String siteUrl,
        @Schema(description = "브랜드 소개(프로필)", nullable = true) String intro) {

    public static ProposalBrandView of(Market m) {
        return new ProposalBrandView(m.getId(), m.getMarketName(), m.getMarketImageUrl(), m.getBrandSiteUrl(),
                MarketDescriptionPolicy.normalize(m.getMarketDescription()));
    }
}
