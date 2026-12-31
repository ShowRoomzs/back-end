package showroomz.api.seller.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import org.springframework.data.domain.Page;
import showroomz.global.dto.PageResponse;

@Getter
@Schema(description = "답변 템플릿 목록 — 저장한 수와 최대 수를 함께 내려 준다")
public class AnswerTemplateListResponse extends PageResponse<AnswerTemplateDto> {

    @Schema(description = "브랜드가 저장한 템플릿 수 — 검색 · 카테고리와 무관하다", example = "12")
    private final long templateCount;

    @Schema(description = "브랜드마다 저장할 수 있는 수", example = "50")
    private final int maxTemplateCount;

    public AnswerTemplateListResponse(Page<AnswerTemplateDto> page, long templateCount, int maxTemplateCount) {
        super(page);
        this.templateCount = templateCount;
        this.maxTemplateCount = maxTemplateCount;
    }
}
