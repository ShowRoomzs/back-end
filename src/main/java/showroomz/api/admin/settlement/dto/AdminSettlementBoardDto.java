package showroomz.api.admin.settlement.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.dto.PaginationInfo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 어드민 정산 관리 첫 화면(68 계획 3-11 · AI-24) — 처리할 일 · 지급할 정산 · 지급 내역. */
public final class AdminSettlementBoardDto {

    private AdminSettlementBoardDto() {
    }

    @Schema(name = "AdminSettlementTodo", description = "처리할 일 한 줄 — 할 일마다 한 줄이라 같은 정산이 두 번 나올 수 있다")
    public record Todo(
            @Schema(description = "PAYOUT_RESEND 다시 보내기 · PAYOUT_MANUAL 지급 완료 처리 · CASH_RECEIPT_REQUEST 현금영수증 요청 · TAX_INVOICE_VERIFY 세금계산서 확인 · "
                    + "CLAWBACK_CLAIM 반환 청구 · CLAWBACK_DEPOSIT 입금 확인 · FEE_INVOICE_ISSUE 수수료 세금계산서 등록 · CREDIT_INVOICE_ISSUE 수정세금계산서 등록",
                    example = "PAYOUT_RESEND") String kind,
            @Schema(example = "다시 보내기") String kindLabel,
            Long settlementId,
            @Schema(example = "STL-2609-012") String settlementNumber,
            @Schema(example = "수분 크림 기획 공구") String groupBuyTitle,
            Long marketId,
            @Schema(example = "글로우랩") String brandName,
            Long creatorId,
            @Schema(example = "지우 코스메틱") String showroomName,
            @Schema(description = "그 할 일의 금액 — 수정세금계산서는 음수", example = "2222065") long amount,
            @Schema(description = "기한(23:59:59) — 현금영수증 요청은 인플루언서의 제출 기한", nullable = true) LocalDateTime dueAt,
            @Schema(description = "기한이 지났는가", example = "false") boolean overdue,
            @Schema(description = "실패한 수취자 — 지급 실패만", nullable = true) SettlementPayee payee,
            @Schema(description = "지급 행 id — 지급 실패만. `/payouts/{payoutId}/redistribute` · `/manual-complete`", nullable = true) Long payoutId,
            @Schema(description = "서류 id — 서류 할 일만. `/tax-documents/{documentId}/…`", nullable = true) Long documentId,
            @Schema(description = "차감번호 — 반환 청구 · 입금 확인만. `/clawbacks/{clawbackNumber}/…`", example = "CLW-0002", nullable = true)
            String clawbackNumber,
            @Schema(description = "마지막 운영자 메모 — 없으면 null", nullable = true) AdminRecordMemoDto.Memo lastMemo) {
    }

    @Schema(name = "AdminSettlementUpcoming", description = "지급할 정산 — 지급일이 빠른 순으로 묶는다")
    public record Upcoming(
            @Schema(description = "정산 건수 — 두 날짜에 나오는 정산도 한 번만 센다", example = "5") long settlementCount,
            List<UpcomingGroup> groups) {
    }

    @Schema(name = "AdminSettlementUpcomingGroup")
    public record UpcomingGroup(
            @Schema(description = "지급일 — 정해지지 않은 묶음은 null(맨 뒤)", example = "2026-09-22", nullable = true) LocalDate payDate,
            @Schema(description = "그날 브랜드와 인플루언서에게 보낼 금액의 합 · 지급일이 없는 묶음은 아직 못 보낸 금액", example = "5803360") long totalAmount,
            List<UpcomingItem> items) {
    }

    @Schema(name = "AdminSettlementUpcomingItem")
    public record UpcomingItem(
            Long settlementId,
            @Schema(example = "STL-2609-016") String settlementNumber,
            @Schema(example = "비타민 C 세럼 공구") String groupBuyTitle,
            Long marketId,
            String brandName,
            Long creatorId,
            String showroomName,
            SettlementStatus status,
            @Schema(example = "지급 예정") String statusLabel,
            PayoutSide brand,
            PayoutSide creator,
            @Schema(description = "정산 확인 마감 — 정산 확인 중만", nullable = true) LocalDateTime reviewDueAt,
            @Schema(description = "합의 기한 — 조정 협의만", nullable = true) LocalDateTime agreementDueAt) {
    }

    @Schema(name = "AdminSettlementPayoutSide", description = "한쪽 몫 — 이미 보냈으면 paidAt")
    public record PayoutSide(
            long amount,
            @Schema(description = "WAITING · HELD · BLOCKED · SCHEDULED · REQUESTED · PAID · FAILED · NOT_APPLICABLE") PayoutStatus status,
            String statusLabel,
            @Schema(description = "보낼 날 — 확정 전이면 조정 · 환불이 없을 때의 예정일. 정해지지 않았으면 null", nullable = true) LocalDate payDate,
            @Schema(description = "보낸 시각", nullable = true) LocalDateTime paidAt,
            @Schema(description = "지급 보류 사유 코드 — 보류일 때만", example = "TAX_INVOICE_UNVERIFIED", nullable = true) String blockReason,
            @Schema(example = "세금계산서 확인 전", nullable = true) String blockReasonLabel) {
    }

    @Schema(name = "AdminSettlementPaidResponse", description = "지급 내역 — 양쪽을 모두 지급한 정산 · 최근에 지급한 순. 합계는 조건 전체 기준")
    public record PaidResponse(List<PaidItem> content, PaginationInfo pageInfo, PaidTotals totals) {
    }

    @Schema(name = "AdminSettlementPaidItem")
    public record PaidItem(
            Long settlementId,
            String settlementNumber,
            String groupBuyTitle,
            Long marketId,
            String brandName,
            Long creatorId,
            String showroomName,
            @Schema(description = "나중에 지급한 쪽의 시각") LocalDateTime paidAt,
            @Schema(description = "브랜드에게 보낸 금액 = 브랜드 몫 + 원천세로 낼 돈") long brandAmount,
            long creatorAmount,
            long withholdingAmount,
            long pgFeeAmount,
            long confirmedSalesAmount) {
    }

    @Schema(name = "AdminSettlementPaidTotals")
    public record PaidTotals(long count, long brandAmount, long creatorAmount, long withholdingAmount, long pgFeeAmount,
                             long confirmedSalesAmount) {
    }

    @Schema(name = "AdminSettlementCashReceiptRequest", description = "[현금영수증 요청](68 계획 · AI-27 ①)")
    public record CashReceiptRequest(
            @NotBlank(message = "보낼 글을 입력해 주세요.") @Size(max = 500, message = "500자까지 쓸 수 있어요.")
            @Schema(description = "인플루언서의 운영팀 채널로 보낼 글 — 500자", example = "선쿠션 리필 공구의 현금영수증 파일을 올려 주세요.",
                    requiredMode = Schema.RequiredMode.REQUIRED) String message) {
    }
}
