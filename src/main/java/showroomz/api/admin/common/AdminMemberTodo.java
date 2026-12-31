package showroomz.api.admin.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

@Schema(name = "AdminMemberTodo", description = "회원의 할 일 한 종류 — 1건 이상인 것만. 목록의 대표 할 일과 상세의 할 일이 같은 값이다")
public record AdminMemberTodo(
        @Schema(description = "종류", example = "GROUP_BUY_OPEN_REVIEW") String key,
        @Schema(example = "공구 오픈 승인") String label,
        @Schema(description = "누가 할 일 — OPERATOR(운영팀) · MEMBER(그 회원. 소비자 화면에서는 브랜드)", example = "OPERATOR") String actor,
        @Schema(description = "WARNING · NEUTRAL", example = "WARNING") String tone,
        @Schema(example = "1") long count,
        @Schema(description = "가장 이른 기한 — 운영팀이 할 일만. 기한이 없는 일(지급 실패 · 채널 안 읽음)과 회원이 할 일은 null", nullable = true)
        LocalDateTime dueAt,
        @Schema(description = "기한이 지났는가") boolean overdue,
        @Schema(description = "이동할 화면 — MEMBER(이 회원 상세) · GROUP_BUYS · POSTS · CONTRACTS · CHANGE_REQUESTS · PRODUCTS · PRODUCT_INQUIRIES · "
                + "SETTLEMENTS · THREAD · ORDERS · CLAIMS · INQUIRIES · REFUNDS", example = "GROUP_BUYS") String target,
        @Schema(description = "1건이면 바로 열 id(공구 · 계약 · 변경 요청 · 상품 · 문의 · 정산 …), 2건 이상이면 null — 아래 query 로 목록을 연다. "
                + "THREAD 는 건수와 관계없이 채널 id", nullable = true) Long targetId,
        @Schema(description = "그 목록 API 에 그대로 붙일 쿼리 — 이 회원 조건 포함", example = "{\"queue\": \"OPEN_REVIEW\", \"marketId\": \"1042\"}")
        Map<String, String> query,
        @Schema(description = "THREAD 일 때 운영팀 채널", nullable = true) Long threadId) {
}
