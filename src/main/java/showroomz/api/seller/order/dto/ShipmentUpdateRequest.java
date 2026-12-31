package showroomz.api.seller.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import showroomz.domain.order.type.DeliveryCarrier;

/** 송장 수정(§34-6) — 배송완료 전까지 · 반송중 불가 · 수정 이력 기록. 형식은 맞지만 다른 주문의 송장을 붙여넣은 경우가 남는다. */
public record ShipmentUpdateRequest(
        @Schema(description = "택배사 — 11종", example = "HANJIN") @NotNull DeliveryCarrier carrier,
        @Schema(description = "송장번호 — 숫자 외 문자는 제거 후 판정한다", example = "512345678901") @NotNull String trackingNumber,
        @Schema(description = "고칠 송장 id(`shipments[].shipmentId`) — 하위주문의 송장이 한 장이면 비워도 된다(AH-15)",
                example = "88") Long shipmentId,
        @Schema(description = "옮길 항목 번호 — 한 송장에 항목이 2개 이상일 때 고른 항목만 새 송장으로 옮긴다. 비우면 송장 전체(AH-15 · 요청서 8번)",
                example = "[2]") java.util.List<Integer> itemNos
) {
    public ShipmentUpdateRequest(DeliveryCarrier carrier, String trackingNumber) {
        this(carrier, trackingNumber, null, null);
    }
}
