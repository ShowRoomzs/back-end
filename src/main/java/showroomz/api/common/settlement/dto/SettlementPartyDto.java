package showroomz.api.common.settlement.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 파트너 13 · 스튜디오 12 정산 응답이 같이 쓰는 조각(44 파트너 · 스튜디오 설계서) — 두 서피스가 같은 모양으로 내린다.
 */
public final class SettlementPartyDto {

    private SettlementPartyDto() {
    }

    @Schema(name = "SettlementUnitReward", description = "1개당 리워드와 정산 반영 수량 — 1개당 금액으로 적은 계약만. 옵션마다 한 줄")
    public record UnitReward(
            @Schema(example = "글로우 세럼 30ml") String productName,
            @Schema(description = "옵션명 — 옵션 없는 상품은 null", example = "2개 세트", nullable = true) String optionName,
            @Schema(description = "1개당 리워드(원)", example = "2000") long unitReward,
            @Schema(description = "정산 반영 수량(개)", example = "220") long quantity
    ) {
    }

    @Schema(name = "SettlementAmountCount", description = "금액 + 건수(분해 행)")
    public record AmountCount(
            @Schema(example = "68000") long amount,
            @Schema(example = "2") int count
    ) {
    }

    @Schema(name = "SettlementKpi", description = "KPI 칸 — 건수 0 이면 amount = null(「0원은 실적처럼 읽힌다」 · FE 「—」)")
    public record Kpi(
            @Schema(nullable = true, example = "4684304") Long amount,
            @Schema(example = "1") long count
    ) {
        public static Kpi of(long amount, long count) {
            return new Kpi(count == 0 ? null : amount, count);
        }
    }

    @Schema(name = "SettlementCashReceiptSummary", description = "목록 행의 현금영수증(1222 S-4) — 「지급(예정)일」 칸에 쓴다. 정산 상태는 "
            + "「지급 완료」 그대로다. 현금영수증 정산이 아니거나 인플루언서 몫 지급 전이면 null")
    public record CashReceiptSummary(
            @Schema(description = "PENDING_INPUT(아직 올리지 않음) · SUBMITTED(브랜드 확인 대기) · REJECTED(반려) · VERIFIED(확인 완료)",
                    example = "PENDING_INPUT") String status,
            @Schema(description = "제출 기한 = 인플루언서 몫 입금일 + 5일(주말 · 공휴일 포함)", example = "2026-10-19", nullable = true)
            java.time.LocalDate submitDueDate,
            @Schema(description = "미제출 — 기한이 지나도록 한 번도 올리지 않았다(PENDING_INPUT 일 때만 true · 반려는 기한이 지나도 false)",
                    example = "false") boolean submitOverdue,
            @Schema(description = "브랜드 확인 기한 = 자동 확인 시각 — SUBMITTED 일 때만(파트너 「10.21까지 확인」)", nullable = true)
            LocalDateTime autoConfirmAt
    ) {
    }

    @Schema(name = "SettlementStatusCounts", description = "상태 칩 숫자 — 목록 상태와 같은 기준(내 몫 지급 결과). 지급 실패는 따로 센다")
    public record StatusCounts(long REVIEWING, long ADJUSTING, long PAYOUT_SCHEDULED, long PAID, long PAYOUT_FAILED) {
    }

    @Schema(name = "SettlementPayoutFailure", description = "내 몫 지급 실패(수정요청 Y-14 · Z-8) — 내 지급 행이 실패일 때만 · 그 밖 null. "
            + "운영팀이 다시 보낸다(재지급 예정)")
    public record PayoutFailure(
            @Schema(description = "실패 시각 — 「MM.DD 입금이 은행에서 돌아왔어요」") LocalDateTime failedAt,
            @Schema(description = "보내지 못한 금액", example = "1250000") long amount,
            @Schema(description = "ACCOUNT_HOLDER_MISMATCH(예금주와 계좌가 맞지 않음) · ACCOUNT_UNAVAILABLE(계좌를 사용할 수 없음) · "
                    + "OTHER(은행에서 입금이 돌아옴)", example = "ACCOUNT_HOLDER_MISMATCH") String reasonCode,
            @Schema(example = "예금주와 계좌가 맞지 않음") String reasonLabel
    ) {
    }

    @Schema(name = "SettlementPayoutForecast", description = "지급 예정일과 그 기준 문장(수정요청 Z-11 · AA-10) — 「2026.10.12 · 자동 확정일 + 3영업일」. "
            + "지급 완료 · 지급 실패 · 지급 대상 아님이면 null")
    public record PayoutForecast(
            @Schema(description = "지급 예정일 — 확인 중이면 자동 확정일 + N영업일로 미리 계산한 날 · 조정 협의 · 증빙 확인 전은 아직 모름(null)",
                    nullable = true) java.time.LocalDate date,
            @Schema(description = "AUTO_CONFIRMED(자동 확정일) · AGREED(합의로 확정된 날) · CONFIRMED(확정된 날 — 기한 만료 · 철회) · "
                    + "TAX_INVOICE_VERIFIED(발행 확인일) · CASH_RECEIPT_CONFIRMED(폐기 — 옛 규칙으로 보류된 건만)", example = "AUTO_CONFIRMED") String basis,
            @Schema(example = "자동 확정일 + 3영업일") String sentence
    ) {
    }

    @Schema(name = "SettlementAdjustmentBlock",
            description = "조정 내역(44 이슈 설계서 1-7 AdjustmentSummary) — 조정 협의가 열린 뒤 항상(종료 뒤에도 이력으로) · 없으면 null")
    public record AdjustmentBlock(
            Long adjustmentId,
            @Schema(description = "3자 이슈 — 연결·소통 화면으로 이동") Long threadId,
            @Schema(description = "OPEN · AGREED · EXPIRED · WITHDRAWN") String status,
            @Schema(example = "협의 중") String statusLabel,
            @Schema(description = "처음 요청한 쪽 — SELLER · CREATOR") String requesterType,
            LocalDateTime openedAt,
            @Schema(description = "합의 기한 — 개설 + 10영업일 23:59:59 · 연장 없음") LocalDateTime deadlineAt,
            @Schema(description = "D-N — 종료 뒤 null", nullable = true) Integer remainingBusinessDays,
            @Schema(description = "원래 리워드(공급가)") long originalRewardAmount,
            @Schema(description = "제안 상한(개설 시 스냅샷) — 브랜드만 · 스튜디오(인플루언서)는 null(2026-12-09)", nullable = true) Long maxRewardAmount,
            @Schema(nullable = true) Long agreedRewardAmount,
            @Schema(nullable = true) Long finalRewardAmount,
            @Schema(description = "내 최신 제안 금액 — 없으면 null", nullable = true) Long myLatestAmount,
            @Schema(description = "상대 최신 제안 금액 — 없으면 null", nullable = true) Long counterpartLatestAmount,
            @Schema(nullable = true) LocalDateTime counterpartLatestAt,
            @Schema(description = "MY_TURN · THEIR_TURN · OPEN_FLOOR · CLOSED — 뷰어 기준") String turn,
            @Schema(example = "내 응답 필요") String turnLabel,
            @Schema(example = "WARNING") String turnTone,
            @Schema(description = "제안 — seq 오름차순 전량") List<AdjustmentProposal> proposals
    ) {
    }

    @Schema(name = "SettlementAdjustmentProposal")
    public record AdjustmentProposal(
            int seq,
            @Schema(description = "SELLER · CREATOR") String proposerType,
            @Schema(description = "내가 낸 제안인가") boolean mine,
            long rewardAmount,
            @Schema(nullable = true) String reason,
            @Schema(description = "PENDING · ACCEPTED · REJECTED · COUNTERED · CLOSED") String status,
            LocalDateTime proposedAt,
            @Schema(nullable = true) LocalDateTime respondedAt
    ) {
    }
}
