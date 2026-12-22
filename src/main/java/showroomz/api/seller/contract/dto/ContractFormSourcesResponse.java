package showroomz.api.seller.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 작성 폼의 드롭다운 선택지(설계서 4-1).
 *
 * <p>기존 {@code /v1/seller/connections}·{@code /v1/seller/products}를 쓰지 않는 이유:
 * 둘은 목록용이라 페이징·필터가 계약 폼과 다르다. 드롭다운은 「연결됨 상대 전량 +
 * 진열 상품 전량」이 한 번에 필요하다.
 */
@Schema(description = "계약 작성 폼 선택지")
public record ContractFormSourcesResponse(

        @Schema(description = "연결됨(CONNECTED) 상태인 계약 상대 전량")
        List<Counterparty> counterparties,

        @Schema(description = "진열(DISPLAY) 상태인 내 상품 전량 — 정가를 동봉해 공구가 입력 즉시 "
                + "할인율·H1(공구가 > 정가)을 화면에서 먼저 비출 수 있게 한다")
        List<ProductOption> products,

        @Schema(description = "「제안서에서 가져오기」(B1) — 내 마켓 · 수락 · 인플루언서와 지금 연결된 건 · 수락한 날이 가까운 순. 없으면 빈 배열(화면이 줄째 숨김)")
        List<AcceptedProposal> acceptedProposals
) {

    @Schema(description = "가져올 수 있는 수락한 제안")
    public record AcceptedProposal(
            @Schema(example = "88") Long proposalSendId,
            @Schema(example = "겨울 보습 라인 공구 제안") String title,
            Long creatorId,
            @Schema(example = "뷰티 소연") String showroomName,
            @Schema(description = "수락한 시각") LocalDateTime acceptedAt
    ) {
    }

    @Schema(description = "선택 가능한 계약 상대")
    public record Counterparty(
            Long creatorId,
            @Schema(example = "글로우 지민") String showroomName,
            @Schema(description = "연결 ID — 계약 생성 시 함께 보내면 「스레드 열기」 딥링크의 출처가 된다")
            Long connectionId,
            @Schema(nullable = true) String profileImageUrl
    ) {
    }

    @Schema(description = "선택 가능한 상품")
    public record ProductOption(
            Long productId,
            String productName,
            @Schema(description = "현재 정가 — 계약 항목에는 이 값이 스냅샷으로 복사된다") Integer regularPrice,
            @Schema(nullable = true) String thumbnailUrl,
            @Schema(description = "옵션 전량 — 상품을 고르면 이 목록이 옵션 행이 된다. 옵션은 최소 물량만 입력한다")
            List<Variant> options
    ) {
    }

    @Schema(description = "상품 옵션(variant) — 옵션 없는 상품도 1행이 있다")
    public record Variant(
            @Schema(example = "301") Long variantId,
            @Schema(description = "옵션명 — 옵션 없는 상품은 null", example = "2개 세트", nullable = true) String variantName,
            @Schema(description = "옵션 정가(옵션가 포함). 옵션가 = 이 값 − 상품 정가", example = "60000") Integer regularPrice,
            @Schema(description = "현재 재고 — 참고값이다. 서버는 최소 물량 ≤ 재고를 판정하지 않는다", example = "180")
            Integer stock,
            @Schema(description = "대표 옵션 여부", example = "false") boolean isRepresentative
    ) {
    }
}
