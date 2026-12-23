package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.market.entity.Market;

@Schema(description = "[7 배송] 배송 설정에서 읽는 값(읽기 전용)")
public record ProposalShippingView(
        @Schema(example = "0") Integer deliveryFee,
        @Schema(nullable = true) Integer freeShippingThreshold,
        @Schema(example = "3000") Integer jejuSurcharge,
        @Schema(example = "3000") Integer remoteAreaSurcharge,
        @Schema(description = "발송 기한 — 공구 마감 후 N영업일 이내", example = "3", nullable = true) Integer shippingLeadDays) {

    public static ProposalShippingView of(Market m) {
        return new ProposalShippingView(m.getDefaultDeliveryFee(), m.getFreeShippingThreshold(), m.getJejuSurcharge(),
                m.getRemoteAreaSurcharge(), m.getShippingLeadDays());
    }
}
