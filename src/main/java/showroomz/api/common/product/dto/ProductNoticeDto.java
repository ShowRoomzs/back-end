package showroomz.api.common.product.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.product.type.ProductNoticeExtraRule;
import showroomz.domain.product.type.ProductNoticeType;

import java.util.List;

/** 상품 정보 제공 고시 응답(수정요청 AE · 64 설계서 5절). */
public final class ProductNoticeDto {

    private ProductNoticeDto() {
    }

    @Schema(name = "ProductNoticeItem", description = "고시 한 줄 — 적은 칸만 양식 순서대로")
    public record Item(
            @Schema(description = "칸 키", example = "productMaterial") String key,
            @Schema(description = "칸 이름", example = "제품 소재") String label,
            @Schema(description = "적은 내용", example = "울 50%, 아크릴 50%") String value) {
    }

    @Schema(name = "ProductNoticeForm", description = "고시 양식 한 종")
    public record Form(
            @Schema(description = "양식 코드", example = "CLOTHING") ProductNoticeType type,
            @Schema(description = "양식 이름", example = "의류") String label,
            @Schema(description = "칸 — 이 순서대로 그린다") List<Field> fields,
            @Schema(description = "소분류에 추가 칸 규칙(`noticeExtraRule`)이 있을 때의 칸 — 규칙에 맞는 것이 있으면 `fields` 대신 쓴다")
            List<RuleFields> ruleFields) {
    }

    @Schema(name = "ProductNoticeRuleFields", description = "추가 칸 규칙이 걸린 소분류의 칸 전체")
    public record RuleFields(
            @Schema(description = "규칙", example = "KC_REQUIRED") ProductNoticeExtraRule rule,
            List<Field> fields) {
    }

    @Schema(name = "ProductNoticeField", description = "고시 칸 — 모두 글 입력")
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Field(
            @Schema(description = "칸 키 — `productNotice` 에 이 키로 보낸다", example = "productMaterial") String key,
            @Schema(description = "칸 이름", example = "제품 소재") String label,
            @Schema(description = "필수 칸", example = "true") boolean required,
            @Schema(description = "여러 줄 입력", example = "false") boolean multiline,
            @Schema(description = "입력칸 안 회색 예시", nullable = true) String placeholder) {
    }
}
