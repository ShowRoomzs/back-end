package showroomz.api.admin.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 브랜드 · 인플루언서 상세의 목록 줄(1226 AF-33 · 36 · 39) — 상대는 브랜드 상세에서 인플루언서, 인플루언서 상세에서 브랜드다. */
public final class AdminMemberRows {

    private AdminMemberRows() {
    }

    @Schema(name = "AdminMemberOngoingGroupBuy", description = "진행 중 공구 — 끝나는 날이 가까운 순")
    public record OngoingGroupBuy(Long groupBuyId, @Schema(example = "여름 세럼 공구") String title,
                                  @Schema(description = "상대 회원 — creatorId 또는 marketId") Long partnerId, String partnerName,
                                  LocalDateTime startAt, LocalDateTime endAt,
                                  @Schema(description = "IN_PROGRESS · SUSPENSION_SCHEDULED", example = "IN_PROGRESS") String status,
                                  @Schema(example = "진행중") String statusLabel) {
    }

    @Schema(name = "AdminMemberPreContract", description = "체결 전 계약 — 검토 대기 · 서명 진행중 · 검토 반려")
    public record PreContract(Long contractId, String contractNumber, String title, Long partnerId, String partnerName,
                              @Schema(example = "SIGNING") String status, @Schema(example = "서명 진행중") String statusLabel,
                              @Schema(description = "검토 대기는 접수 + 3영업일 · 서명 진행중은 서명 기한 · 검토 반려는 null", nullable = true)
                              LocalDateTime dueAt) {
    }

    @Schema(name = "AdminMemberUnpaidSettlement", description = "아직 지급하지 않은 정산 — 금액의 합이 미정산액과 같다")
    public record UnpaidSettlement(Long settlementId, String settlementNumber, String title, Long partnerId, String partnerName,
                                   @Schema(example = "PAYOUT_SCHEDULED") String status, @Schema(example = "지급 예정") String statusLabel,
                                   @Schema(description = "이 회원 몫의 지급 상태", example = "SCHEDULED") String payoutStatus,
                                   String payoutStatusLabel,
                                   @Schema(description = "지급 예정일 — 확정 전이면 null", nullable = true) LocalDate payoutDueDate,
                                   @Schema(description = "이 회원 몫의 금액") long amount) {
    }
}
