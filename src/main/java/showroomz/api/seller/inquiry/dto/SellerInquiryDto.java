package showroomz.api.seller.inquiry.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Getter;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.inquiry.entity.ProductInquiry;
import showroomz.domain.inquiry.service.ProductInquiryDuePolicy;
import showroomz.domain.inquiry.support.ProductInquiryStatusLabel;
import showroomz.domain.inquiry.type.InquiryExposureStatus;
import showroomz.domain.inquiry.type.InquiryStatus;
import showroomz.domain.inquiry.type.ProductInquiryType;

import java.time.LocalDateTime;

/** 목록 행 (§23-2 컬럼 7종) — 상태는 맨 뒷열, 관리 열은 없고 행 전체 클릭으로 상세에 들어간다. */
@Getter
@Builder
@Schema(description = "파트너센터 문의 목록 행")
public class SellerInquiryDto {

    @Schema(description = "문의 ID", example = "71")
    private Long inquiryId;

    @Schema(description = "문의 유형 코드", example = "INGREDIENT_USAGE")
    private ProductInquiryType type;

    @Schema(description = "문의 유형 명 — 점 없는 중립 배지(분류)", example = "성분·사용법")
    private String typeName;

    @Schema(description = "질문 — 목록은 한 줄 말줄임으로 표시한다")
    private String content;

    @Schema(description = "상품명", example = "수분진정 세럼 30ml")
    private String productName;

    @Schema(description = "비밀글 여부", example = "false")
    private boolean secret;

    @Schema(description = "공개여부 명 — 점 없는 중립 배지(분류)", example = "공개")
    private String visibilityName;

    @Schema(description = "등록일 — 날짜 + 시:분까지 표기한다", example = "2026-08-11T09:12:00")
    private LocalDateTime createdAt;

    @Schema(description = "답변일 — 답변 대기이면 null", example = "2026-08-11T14:20:00")
    private LocalDateTime answeredAt;

    @Schema(description = "답변 축", example = "WAITING")
    private InquiryStatus status;

    @Schema(description = "노출 축", example = "NORMAL")
    private InquiryExposureStatus exposureStatus;

    @Schema(description = "두 축을 합친 표시 상태", example = "답변 대기")
    private String statusLabel;

    @Schema(description = "답변 기한(68 계획 · AJ-30) — 문의한 날(삭제 요청이 반려됐으면 반려된 날) + 3영업일 23:59:59. 답변 대기가 아니거나 삭제 요청 검토 중이면 null", nullable = true)
    private LocalDateTime dueAt;

    @Schema(description = "답변 기한이 지났는가", example = "false")
    private boolean overdue;

    @Schema(description = "기한이 다음 영업일까지인가(지난 것은 아님) — 주황 표시", example = "true")
    private boolean dueSoon;

    @Schema(description = "기한이 지난 영업일 수 — 안 지났으면 null. 「1영업일 지남」", nullable = true, example = "1")
    private Integer overdueBusinessDays;

    public static SellerInquiryDto from(ProductInquiry inquiry, ProductInquiryDuePolicy duePolicy, LocalDateTime now) {
        LocalDateTime dueAt = duePolicy.dueAt(inquiry);
        return SellerInquiryDto.builder()
                .inquiryId(inquiry.getId())
                .type(inquiry.getType())
                .typeName(inquiry.getType().getDescription())
                .content(inquiry.getContent())
                .productName(inquiry.getProduct().getName())
                .secret(inquiry.isSecret())
                .visibilityName(inquiry.isSecret() ? "비밀글" : "공개")
                .createdAt(inquiry.getCreatedAt())
                .answeredAt(inquiry.getAnsweredAt())
                .status(inquiry.getStatus())
                .exposureStatus(inquiry.getExposureStatus())
                .statusLabel(ProductInquiryStatusLabel.of(inquiry.getStatus(), inquiry.getExposureStatus()))
                .dueAt(dueAt)
                .overdue(AdminDuePolicy.isOverdue(dueAt, now))
                .dueSoon(duePolicy.isDueSoon(dueAt, now))
                .overdueBusinessDays(duePolicy.overdueBusinessDays(dueAt, now))
                .build();
    }
}
