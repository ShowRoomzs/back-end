package showroomz.api.admin.groupbuy.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.groupbuy.type.AdminGroupBuyQueue;
import showroomz.domain.groupbuy.type.GroupBuyStatus;

import java.time.LocalDateTime;

/** 공구 관리 「처리할 일」 한 줄(68 계획 · AG-27 · ui-admin-17-groupbuys A1). */
@Schema(description = "공구 처리할 일 — 기한이 이른 순. 한 공구에 일이 둘이면 두 줄이다")
public record AdminGroupBuyTodoItem(

        @Schema(example = "41") Long groupBuyId,

        @Schema(example = "GB-20260814-041") String groupBuyNumber,

        @Schema(description = "공구명", example = "가을 톤업 크림 공구") String title,

        @Schema(example = "무드코스메틱") String brandName,

        @Schema(description = "인플루언서(쇼룸명)", example = "다은의 화장대") String creatorName,

        @Schema(description = "할 일 종류", example = "OPEN_REVIEW") AdminGroupBuyQueue kind,

        @Schema(description = "종류 이름 — 오픈 승인 · 의견 검토 · 중단 요청 · 조기 마감 요청 · 게시물 수정 확인", example = "오픈 승인") String kindLabel,

        @Schema(description = "처리 기한 — 오픈 승인은 게시물 등록 + 3영업일, 요청은 접수 + 3영업일, 수정 확인은 고친 날 + 3영업일, "
                + "의견 검토는 예고한 중단 시각", nullable = true) LocalDateTime dueAt,

        @Schema(description = "기한이 지났는가", example = "false") boolean overdue,

        @Schema(example = "PREPARING") GroupBuyStatus status,

        @Schema(description = "판매 시작 — 시작 전 공구의 「08.20 시작」") LocalDateTime startAt,

        @Schema(description = "판매 수량(취소 · 반품 반영)", example = "163") int soldQuantity,

        @Schema(description = "계약의 최소 준비 물량 합", example = "300") int minQuantity
) {
}
