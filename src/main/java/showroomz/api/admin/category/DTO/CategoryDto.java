package showroomz.api.admin.category.DTO;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

public class CategoryDto {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "카테고리 생성 요청")
    public static class CreateCategoryRequest {
        @NotBlank(message = "카테고리명은 필수 입력값입니다.")
        @Size(max = 255, message = "카테고리명은 최대 255자까지 입력 가능합니다.")
        @Schema(description = "카테고리명", example = "옷")
        private String name;

        @Min(value = 0, message = "순서는 0 이상이어야 합니다.")
        @Schema(description = "카테고리 순서", example = "1")
        private Integer order;

        @Size(max = 2048, message = "아이콘 URL은 최대 2048자까지 입력 가능합니다.")
        @Schema(description = "아이콘 URL", example = "https://example.com/icon/clothing.png")
        private String iconUrl;

        @Schema(description = "부모 카테고리 ID (2depth 이상 카테고리 생성 시 필수)", example = "2")
        private Long parentId;

        @Schema(description = "기본 고시 양식 — 소분류에 정한다. 생략하면 화장품", example = "COSMETICS", nullable = true)
        private showroomz.domain.product.type.ProductNoticeType noticeType;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "카테고리 생성 응답")
    public static class CreateCategoryResponse {
        @Schema(description = "카테고리 ID", example = "1")
        private Long categoryId;

        @Schema(description = "카테고리명", example = "옷")
        private String name;

        @Schema(description = "카테고리 순서", example = "1")
        private Integer order;

        @Schema(description = "부모 카테고리 ID", example = "2")
        private Long parentId;

        @Schema(description = "응답 메시지", example = "카테고리가 성공적으로 생성되었습니다.")
        private String message;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "카테고리 수정 요청")
    public static class UpdateCategoryRequest {
        @Size(max = 255, message = "카테고리명은 최대 255자까지 입력 가능합니다.")
        @Schema(description = "카테고리명", example = "옷")
        private String name;

        @Min(value = 0, message = "순서는 0 이상이어야 합니다.")
        @Schema(description = "카테고리 순서", example = "1")
        private Integer order;

        @Size(max = 2048, message = "아이콘 URL은 최대 2048자까지 입력 가능합니다.")
        @Schema(description = "아이콘 URL", example = "https://example.com/icon/clothing.png")
        private String iconUrl;

        @Schema(description = "카테고리 필터 매핑")
        private java.util.List<FilterMappingRequest> filters;

        @Schema(description = "기본 고시 양식 — 소분류에 정한다. 생략하면 그대로 · 이미 등록된 상품의 양식은 바뀌지 않는다", example = "COSMETICS", nullable = true)
        private showroomz.domain.product.type.ProductNoticeType noticeType;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "필터 매핑 요청")
    public static class FilterMappingRequest {
        @Schema(description = "필터 ID", example = "1")
        private Long filterId;

        @Schema(description = "선택된 값 ID 목록 (비어 있으면 전체 활성 값)", example = "[1,2]")
        private java.util.List<Long> selectedValueIds;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "카테고리 조회 응답")
    public static class CategoryResponse {
        @Schema(description = "카테고리 ID", example = "1")
        private Long categoryId;

        @Schema(description = "카테고리명", example = "옷")
        private String name;

        @Schema(description = "카테고리 순서", example = "1")
        private Integer order;

        @Schema(description = "아이콘 URL", example = "https://example.com/icon/clothing.png")
        private String iconUrl;

        @Schema(description = "부모 카테고리 ID", example = "1")
        private Long parentId;

        @Schema(description = "연결된 필터 목록")
        private java.util.List<FilterInfo> filters;

        @Schema(description = "옛 카테고리인가 — 상품이 남아 있는 동안만 목록에 나온다", example = "false")
        private boolean legacy;

        @Schema(description = "고시 양식 — 소분류에만 있다(하위가 있는 카테고리는 null)", nullable = true)
        private NoticeInfo notice;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "소분류의 고시 양식")
    public static class NoticeInfo {

        /** 소분류의 지금 양식 — 지정하지 않은 소분류는 기본 양식(화장품). */
        public static NoticeInfo of(showroomz.domain.category.entity.Category category) {
            return new NoticeInfo(category.noticeTypeOrDefault(), category.noticeTypeOrDefault().getLabel(),
                    category.getAlternativeNoticeType(), category.getNoticeGuide(), category.getNoticeExtraRule());
        }

        @Schema(description = "기본 양식 — 소분류를 고르면 바로 적용한다", example = "PROCESSED_FOOD")
        private showroomz.domain.product.type.ProductNoticeType type;

        @Schema(description = "기본 양식 이름", example = "가공식품")
        private String label;

        @Schema(description = "품목에 따라 바뀔 수 있는 양식 — 있으면 「이 품목은 양식이 바뀔 수 있어요」", example = "AGRICULTURAL", nullable = true)
        private showroomz.domain.product.type.ProductNoticeType alternativeType;

        @Schema(description = "바뀌는 경우 안내 문구", example = "손질 · 냉동만 한 원물이면 농수축산물 양식을 써요.", nullable = true)
        private String guide;

        @Schema(description = "추가 칸 규칙 — 있으면 양식의 `ruleFields` 에서 이 규칙의 칸을 쓴다", example = "KC_REQUIRED", nullable = true)
        private showroomz.domain.product.type.ProductNoticeExtraRule extraRule;
    }

    @Schema(description = "카테고리 상품 이동 요청")
    public record MoveProductsRequest(
            @jakarta.validation.constraints.NotNull(message = "옮길 소분류를 골라 주세요.")
            @Schema(description = "옮길 새 소분류 ID", example = "412") Long targetCategoryId) {
    }

    @Schema(description = "카테고리 상품 이동 결과")
    public record MoveProductsResponse(
            @Schema(description = "원래 카테고리 ID", example = "7") Long categoryId,
            @Schema(description = "옮긴 소분류 ID", example = "412") Long targetCategoryId,
            @Schema(description = "옮긴 상품 수(삭제한 상품 포함)", example = "12") int movedCount) {
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "필터 정보")
    public static class FilterInfo {
        @Schema(description = "필터 ID", example = "1")
        private Long id;

        @Schema(description = "필터 키", example = "gender")
        private String filterKey;

        @Schema(description = "노출명", example = "성별")
        private String label;

        @Schema(description = "필터 타입", example = "CHECKBOX")
        private showroomz.domain.filter.type.FilterType filterType;

        @Schema(description = "조건", example = "OR")
        private showroomz.domain.filter.type.FilterCondition condition;

        @Schema(description = "정렬 순서", example = "1")
        private Integer sortOrder;

        @Schema(description = "활성화 여부", example = "true")
        private Boolean isActive;

        @Schema(description = "필터 값 목록")
        private java.util.List<FilterValueInfo> values;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "필터 값 정보")
    public static class FilterValueInfo {
        @Schema(description = "값 ID", example = "1")
        private Long id;

        @Schema(description = "검색 값", example = "MALE")
        private String value;

        @Schema(description = "노출명", example = "남성")
        private String label;

        @Schema(description = "추가 정보", example = "#FFFFFF")
        private String extra;

        @Schema(description = "정렬 순서", example = "1")
        private Integer sortOrder;

        @Schema(description = "활성화 여부", example = "true")
        private Boolean isActive;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "카테고리 수정 응답")
    public static class UpdateCategoryResponse {
        @Schema(description = "카테고리 ID", example = "1")
        private Long categoryId;

        @Schema(description = "카테고리명", example = "옷")
        private String name;

        @Schema(description = "카테고리 순서", example = "1")
        private Integer order;

        @Schema(description = "아이콘 URL", example = "https://example.com/icon/clothing.png")
        private String iconUrl;

        @Schema(description = "부모 카테고리 ID", example = "1")
        private Long parentId;

        @Schema(description = "응답 메시지", example = "카테고리가 성공적으로 수정되었습니다.")
        private String message;
    }
}

