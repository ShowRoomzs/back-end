package showroomz.domain.proposal.service;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 오늘 보낼 수 있는가(61 설계서 3-4 · P3j). 목록 · 상세가 실어 화면이 [보내기] 창을 열 때 먼저 막고, 모든 보내기 API 가 같은 판정으로 409 를 던진다.
 *
 * @param code ITEMS_INVALID · OK
 */
@Schema(description = "보내기 가능 판정")
public record ProposalSendability(
        @Schema(description = "OK · ITEMS_INVALID(저장 뒤 상품이 바뀜 — 진열 내림 · 정가가 공구가 아래로 · 옵션이 생김)", example = "OK") String code,
        @Schema(description = "오늘 보내면 회신 기한(KST 23:59:59를 서버 시각으로) — 「링크를 닫을 때까지」면 null", nullable = true) LocalDateTime replyDeadlineIfSentToday,
        @Schema(description = "오늘 보내면 회신 기한 날짜(KST)", nullable = true) LocalDate replyDeadlineDateIfSentToday,
        @Schema(description = "[ITEMS_INVALID] 고쳐야 할 상품", nullable = true) List<InvalidItem> invalidItems) {

    public static final String OK = "OK";
    public static final String ITEMS_INVALID = "ITEMS_INVALID";

    public boolean isOk() {
        return OK.equals(code);
    }

    public record InvalidItem(Long productId, String name,
                              @Schema(description = "NOT_DISPLAYED · PRICE_ABOVE_REGULAR · PRODUCT_NOT_FOUND · REWARD_REQUIRED(리워드를 적지 않은 옵션이 있음) · REWARD_UNIT · REWARD_OUT_OF_RANGE(옵션 가격이 바뀌어 90%를 넘음)") String reason) {
    }
}
