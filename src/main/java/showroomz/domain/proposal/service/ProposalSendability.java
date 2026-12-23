package showroomz.domain.proposal.service;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 오늘 보낼 수 있는가(61 설계서 3-4 · P3j). 목록 · 상세가 실어 화면이 [보내기] 창을 열 때 먼저 막고, 모든 보내기 API 가 같은 판정으로 409 를 던진다.
 *
 * @param code PERIOD_PASSED · DEADLINE_AFTER_START · ITEMS_INVALID · OK
 */
@Schema(description = "보내기 가능 판정")
public record ProposalSendability(
        @Schema(description = "OK · PERIOD_PASSED(공구 기간이 지남) · DEADLINE_AFTER_START(오늘 보내면 회신 기한이 공구 시작보다 늦음) · "
                + "ITEMS_INVALID(저장 뒤 상품이 바뀜 — 진열 내림 · 정가가 공구가 아래로)", example = "OK") String code,
        @Schema(description = "오늘 보내면 회신 기한(KST 23:59:59를 서버 시각으로)") LocalDateTime replyDeadlineIfSentToday,
        @Schema(description = "오늘 보내면 회신 기한 날짜(KST)") LocalDate replyDeadlineDateIfSentToday,
        @Schema(description = "[ITEMS_INVALID] 고쳐야 할 상품", nullable = true) List<InvalidItem> invalidItems) {

    public static final String OK = "OK";
    public static final String PERIOD_PASSED = "PERIOD_PASSED";
    public static final String DEADLINE_AFTER_START = "DEADLINE_AFTER_START";
    public static final String ITEMS_INVALID = "ITEMS_INVALID";

    public boolean isOk() {
        return OK.equals(code);
    }

    public record InvalidItem(Long productId, String name,
                              @Schema(description = "NOT_DISPLAYED · PRICE_ABOVE_REGULAR · PRODUCT_NOT_FOUND") String reason) {
    }
}
