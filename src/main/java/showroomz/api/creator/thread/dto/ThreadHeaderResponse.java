package showroomz.api.creator.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.message.type.ThreadKind;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 연결·소통 대화 헤더(쇼룸 스튜디오 개편정리 2026-12-09 2-3) — 「브랜드명 ▾」 드롭다운의 브랜드 정보와 보조 버튼 [계약 보기] · [공구 보기]
 * 노출 판단. 버튼은 해당 id 가 있을 때만 그린다. 운영팀 채널은 {@code brand = null} · 목록은 빈 배열이다.
 * 브랜드 활동 이력은 {@code GET …/connections/threads/{threadId}/activity-history} 가 따로 내린다(1220 Y-5).
 */
@Schema(description = "대화 헤더 — 브랜드 정보 · 진행 중 계약 · 공구")
public record ThreadHeaderResponse(
        Long threadId,
        @Schema(description = "CONNECTION · SETTLEMENT_ADJUSTMENT · GROUP_BUY_ISSUE · GROUP_BUY_FULFILLMENT") ThreadKind kind,
        @Schema(description = "운영팀 채널이면 true — brand = null") boolean operatorChannel,
        @Schema(description = "브랜드 정보 — 운영팀 채널이면 null", nullable = true) Brand brand,
        @Schema(description = "이 브랜드와의 진행 중 계약(서명 진행중) id · 최근 순 — 비어 있으면 [계약 보기]를 그리지 않는다",
                example = "[41]") List<Long> activeContractIds,
        @Schema(description = "이 브랜드와의 진행 중 공구(오픈 준비 ~ 주문 처리 중 · 정산 생성 전) id · 최근 순 — 비어 있으면 [공구 보기]를 그리지 않는다",
                example = "[88, 72]") List<Long> activeGroupBuyIds
) {

    @Schema(name = "CreatorThreadHeaderBrand", description = "브랜드 정보 — 상호 · 연결일")
    public record Brand(
            Long marketId,
            @Schema(description = "브랜드명(쇼룸 표시명)", example = "데일리랩") String brandName,
            @Schema(description = "상호(사업자등록증) — 없으면 브랜드명", example = "주식회사 데일리랩") String companyName,
            @Schema(description = "연결일 — 연결 요청이 수락된 시각", nullable = true, example = "2026-08-02T10:15:00Z")
            LocalDateTime connectedAt,
            @Schema(description = "브랜드 사이트 링크 — 「브랜드 사이트 [바로가기 ↗]」. 없으면 null", nullable = true,
                    example = "https://dailylab.example") String brandSiteUrl
    ) {
    }
}
