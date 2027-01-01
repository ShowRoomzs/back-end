package showroomz.api.common.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 연결된 상대의 활동 이력(1220 Y-5 · 파트너 약관 v1.2 제12조④ · 스튜디오 약관 v1.2 제15조⑤) — 상대 계정 전체의 건수다. 금액 · 매출 · 상대방
 * 이름(누구와 있었던 일인지)은 내리지 않는다.
 */
@Schema(name = "ThreadActivityHistory", description = "연결된 상대의 활동 이력 — 건수 · 최근 시각 · 최근 결과만. 금액 · 매출 · 거래 상대는 없다")
public record ActivityHistoryResponse(
        @Schema(description = "[스튜디오] 브랜드 입점 시각(「2026.05」) — 파트너센터 응답은 null", nullable = true) LocalDateTime joinedAt,
        @Schema(description = "연결된 시각(연결 요청을 수락한 때)", nullable = true) LocalDateTime connectedAt,
        @Schema(description = "[파트너센터] 인플루언서 인스타그램 주소 — 등록하지 않았으면 null. 스튜디오 응답은 null",
                example = "https://instagram.com/beauty_soyeon", nullable = true) String instagramUrl,
        @Schema(description = "정산 조정 협의") Entry settlementAdjustment,
        @Schema(description = "운영팀 중재 이슈 — 정산 조정과 별개로 운영팀이 중재한 이슈") Entry operatorMediation,
        @Schema(description = "공구 중단 이력 — 요청 중단 · 운영팀 중단. 조기 마감 · 계약 해지는 세지 않는다") Entry groupBuySuspension) {

    @Schema(name = "ThreadActivityHistoryEntry", description = "0건이면 「없음」으로 그린다")
    public record Entry(
            @Schema(example = "1") long count,
            @Schema(description = "가장 최근 건의 시각 — 0건이면 null", nullable = true) LocalDateTime latestAt,
            @Schema(description = "가장 최근 건의 결과 — 정산 조정만(협의 중 · 합의 완료 · 기한 만료 · 요청 철회)", example = "합의 완료",
                    nullable = true) String latestResultLabel) {
    }
}
