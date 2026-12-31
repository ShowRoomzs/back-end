package showroomz.api.admin.faq.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.cs.type.CsCategory;

@Getter
@NoArgsConstructor
public class AdminFaqRegisterRequest {

    @Schema(description = "카테고리 (1:1 문의 유형과 동일한 5종)", example = "DELIVERY",
            allowableValues = {"DELIVERY", "CANCEL_EXCHANGE_RETURN", "ORDER_PAYMENT", "SERVICE", "ACCOUNT"})
    @NotNull(message = "카테고리를 선택해주세요.")
    private CsCategory category;

    @Schema(description = "질문", example = "배송은 얼마나 걸리나요?")
    @NotBlank(message = "질문 내용을 입력해주세요.")
    @jakarta.validation.constraints.Size(max = 100, message = "질문은 100자까지 쓸 수 있어요.")
    private String question;

    @Schema(description = "답변", example = "평균 2~3일 소요됩니다.")
    @NotBlank(message = "답변 내용을 입력해주세요.")
    @jakarta.validation.constraints.Size(max = 1000, message = "답변은 1,000자까지 쓸 수 있어요.")
    private String answer;
}

