package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.service.MarketDescriptionPolicy;

@Schema(description = "[1 브랜드 소개] 읽기 전용 칸 + 소개(= 프로필 값)")
public record ProposalBrandView(
        @Schema(example = "3") Long marketId,
        @Schema(example = "퓨어랩") String name,
        @Schema(nullable = true) String logoUrl,
        @Schema(description = "공식 채널 — 없으면 줄째 빠짐", nullable = true) String siteUrl,
        @Schema(description = "브랜드 소개(프로필) 1,000자", nullable = true) String intro,
        @Schema(description = "소개 해시 — 소개를 고쳐 저장할 때 brandIntroBase 로 그대로 보낸다(3-5)", example = "9f2c1a7b3e4d5f60") String introHash) {

    public static ProposalBrandView of(Market m) {
        String intro = MarketDescriptionPolicy.normalize(m.getMarketDescription());
        return new ProposalBrandView(m.getId(), m.getMarketName(), m.getMarketImageUrl(), m.getBrandSiteUrl(), intro,
                MarketDescriptionPolicy.hash(intro));
    }
}
