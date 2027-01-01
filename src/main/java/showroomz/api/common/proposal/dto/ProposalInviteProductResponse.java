package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.product.dto.ProductNoticeDto;

import java.util.List;

@Schema(description = "제안 링크의 상품 상세(01m I1c) — 가격 · 리워드 · 소개 · 옵션은 제안서 값, 사진 · 설명 · 고시는 상품의 지금 값")
public record ProposalInviteProductResponse(
        @Schema(example = "87") Long productId,
        @Schema(example = "퓨어랩") String brandName,
        @Schema(example = "수분 크림 60ml") String name,
        @Schema(description = "사진 — 대표가 맨 앞") List<String> imageUrls,
        @Schema(example = "28000") Integer regularPrice,
        @Schema(example = "22400") Integer groupBuyPrice,
        @Schema(description = "할인율(%)", example = "20", nullable = true) Integer discountRate,
        @Schema(description = "1개당 리워드(원) — 옵션 중 가장 낮은 금액", example = "3360", nullable = true) Long unitRewardMin,
        @Schema(description = "1개당 리워드(원) — 옵션 중 가장 높은 금액", example = "11010", nullable = true) Long unitRewardMax,
        @Schema(description = "상품 소개 — 제안서에 적은 글", nullable = true) String introduction,
        @Schema(description = "옵션 — 1개면 「옵션」을 그리지 않는다") List<Option> options,
        @Schema(description = "상품 설명(HTML)", nullable = true) String description,
        @Schema(description = "상품 정보 제공 고시 — 적은 칸만") List<ProductNoticeDto.Item> notice) {

    @Schema(name = "ProposalInviteProductOption")
    public record Option(@Schema(example = "2개 세트") String name, @Schema(example = "48400") Integer groupBuyPrice,
                         @Schema(description = "1개당 리워드(원)", example = "7260") Long unitReward) {
    }
}
