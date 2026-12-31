package showroomz.api.admin.product.DTO;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 미진열한 순간과 지금의 상품 정보 차이(1226 AF-55) — 어드민 상품 상세의 재검토 비교. */
public final class ProductChangeDto {

    private ProductChangeDto() {
    }

    @Schema(name = "AdminProductChange", description = "달라진 칸 하나 — 칸에 따라 before · after, rows, images 중 필요한 것만 채워진다")
    public record Change(
            @Schema(description = "NAME · REGULAR_PRICE · CATEGORY · IMAGES · OPTIONS · DESCRIPTION · NOTICE · WITHDRAWAL_RESTRICTION",
                    example = "NAME") String field,
            @Schema(example = "상품명") String label,
            @Schema(description = "미진열한 때의 값. 상품 설명은 HTML 원문이라 화면에서 꼭 걸러서 보여 준다", nullable = true) String before,
            @Schema(description = "지금 값", nullable = true) String after,
            @Schema(description = "옵션 · 고시의 달라진 줄") List<Row> rows,
            @Schema(description = "빠지거나 더해진 이미지(상품 이미지 · 설명 이미지)") List<Image> images
    ) {
    }

    @Schema(name = "AdminProductChangeRow")
    public record Row(
            @Schema(example = "용량 · 50ml") String label,
            @Schema(description = "없던 줄이면 null", example = "12,000원", nullable = true) String before,
            @Schema(description = "지운 줄이면 null", example = "15,000원", nullable = true) String after
    ) {
    }

    @Schema(name = "AdminProductChangeImage")
    public record Image(@Schema(description = "REMOVED · ADDED", example = "REMOVED") String type, String url) {
    }
}
