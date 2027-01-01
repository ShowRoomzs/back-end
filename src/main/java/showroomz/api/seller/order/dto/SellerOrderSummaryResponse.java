package showroomz.api.seller.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * 처리 대기 요약 바 5칸 + 탭 카운트 9종(§34-2) — 한 응답이라 동시 갱신이 저절로 된다.
 * 「배송완료 처리」 칸은 없다 — 자동 전환이라 상시 대기 항목이 아니다.
 */
public record SellerOrderSummaryResponse(
        ActionBar actionBar,
        @Schema(description = "탭 코드 9종 → 건수. 0건도 0으로 항상 모두 들어 있다(키 순서 = OrderTab 선언 순서)",
                example = "{\"ALL\": 128, \"NEW\": 12, \"PREPARING\": 7, \"CANCEL_REQUESTED\": 2, \"SHIPPING\": 21, "
                        + "\"RETURNING\": 1, \"DELIVERED\": 15, \"CONFIRMED\": 64, \"CANCELLED\": 6}")
        Map<String, Long> tabCounts
) {

    @Schema(name = "SellerOrderActionBar")
    public record ActionBar(
            @Schema(description = "준비 시작 — 신규(취소 요청 걸린 건 제외)", example = "12") long prepareStart,
            @Schema(description = "송장 등록 — 상품준비중(〃)", example = "7") long invoiceRegister,
            @Schema(description = "배송 이상 — 택배 수거 확인 필요 + 배송 조회 멈춤 + 반송 중 합산", example = "3") long deliveryIssue,
            @Schema(description = "입고 확인 — 반품·교환의 검수 단계(브랜드 도착 · 입고 확인 후 검수 대기) 클레임 건수", example = "4")
            long incomingCheck,
            @Schema(description = "재발송·교환 — 재발송 송장을 기다리는(재발송 대기) 클레임 건수. 교환 새 상품 + 거절 반송", example = "2")
            long reshipExchange,
            @Schema(description = "발송 기한 지남 — 신규 · 상품준비중 중 발송기한이 지난 건(취소 요청 건 포함). 준비 시작 · 송장 등록 칸에 이미 든 건이라 "
                    + "따로 더하지 않는다. 0이면 경고 톤을 뺀다 · 진입 `tab=ALL&shipOverdue=true`", example = "1")
            long shipOverdue
    ) {
    }
}
