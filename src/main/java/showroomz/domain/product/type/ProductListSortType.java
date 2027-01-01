package showroomz.domain.product.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ProductListSortType {
    CREATED_AT("등록일순"),
    MODIFIED_AT("수정일순"),
    STOCK_ASC("재고 적은순"),
    /** 어드민 전용(1226 AF-56) — 재검토 기한이 이른 순 → 미진열 → 진열(최근 등록순) → 삭제됨. 브랜드 목록은 등록일순으로 본다. */
    REVIEW_FIRST("처리할 일 먼저");

    private final String description;
}
