package showroomz.api.seller.contract.dto;

import showroomz.api.seller.contract.type.ContractNextActionType;
import showroomz.api.common.sanction.SanctionHoldView;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.ContractStatusTone;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 파트너 계약 목록 행(A1). */
@Schema(description = "계약 목록 행")
public record ContractListItem(

        @Schema(description = "계약 ID", example = "128")
        Long contractId,

        @Schema(description = "계약번호 — 검토 요청 전에는 null(설계서 1-7)", example = "CTR-20260813-001", nullable = true)
        String contractNumber,

        @Schema(description = "공구명 — 미입력 초안이면 null. 서버는 (공구명 미입력) 같은 표시 문구를 지어내지 않는다. "
                + "서버가 가짜 값을 만들면 검색·정렬이 그 값에 걸린다",
                example = "가을 앰플 신제품 공구", nullable = true)
        String title,

        @Schema(description = "계약 상대 표시명(쇼룸명) — 미선택이면 null", example = "글로우 지민", nullable = true)
        String counterpartyName,

        @Schema(description = "상품 항목 수", example = "2")
        long itemCount,

        @Schema(description = "공구 시작 일시", nullable = true)
        LocalDateTime startAt,

        @Schema(description = "공구 종료 일시", nullable = true)
        LocalDateTime endAt,

        @Schema(description = "생성일시")
        LocalDateTime createdAt,

        @Schema(description = "상태 — 탭 묶음이 아니라 9종 개별 값 그대로다(§26-1)", example = "REVIEW_PENDING")
        ContractStatus status,

        @Schema(description = "상태 라벨 — 세 서피스가 같은 문구를 쓰도록 서버가 내린다", example = "검토 대기")
        String statusLabel,

        @Schema(description = "상태 배지 색 — FE 3개가 각자 매핑표를 들면 어긋나므로 서버가 내린다(§25-2 원칙 ③)",
                example = "INFO")
        ContractStatusTone statusTone,

        @Schema(description = "행 클릭 시 진입 모드 — EDIT(작성중·검토 반려) / VIEW(나머지). "
                + "FE가 상태표를 들고 다시 판정하지 않도록 서버가 내린다(§26-1)", example = "VIEW")
        EntryMode entryMode,

        @Schema(description = "정지 보류 보조 배지 — 내 정지(MINE · 경고) · 상대 사정(COUNTERPARTY · 중립). 없으면 null(1017 설계서 8-4 · 8-5)", nullable = true)
        SanctionHoldView sanctionHold,

        @Schema(description = "「다음 할 일」 열의 판정(1226 AK-21) — 글은 화면이 고른다")
        NextAction nextAction,

        @Schema(description = "해지 요청이 처리 대기 중인가(1231 AK-129) — 어느 쪽이 보냈든 true", example = "false")
        boolean terminationRequested,

        @Schema(description = "원고료(고정 지급) 지급 기한(한국 날짜) — 지급 시점이 지난 계약만. 기한이 지나도 값을 준다", example = "2026-09-10", nullable = true)
        LocalDate fixedFeePaymentDueDate
) {

    public enum EntryMode { EDIT, VIEW }

    @Schema(name = "ContractNextAction", description = "「다음 할 일」 판정")
    public record NextAction(
            @Schema(description = "표시 종류", example = "SIGN") ContractNextActionType type,
            @Schema(description = "기한 — `SIGN`(서명 기한) · `FIXED_FEE_DUE`(원고료(고정 지급) 지급 기한)일 때만 값이 있다", nullable = true)
            LocalDateTime deadlineAt,
            @Schema(description = "`FIX_AND_RESUBMIT` · `SIGN` 은 WARNING, 나머지는 NEUTRAL", example = "WARNING") ContractStatusTone tone
    ) {
    }

    /**
     * 「다음 할 일」 — 이 판정이 사는 유일한 자리. 기한순 정렬도 여기의 {@code deadlineAt} 을 쓴다.
     *
     * @param fixedFeeDueAt 고정 지급비 지급 기한 — 지급 시점에 도달하지 않았으면 null. 기한이 지나면 「서명 완료」로 돌아간다
     *                      (플랫폼은 지급 여부를 모른다)
     */
    public static NextAction nextActionOf(Contract contract, LocalDateTime fixedFeeDueAt, boolean terminationRequested,
                                          LocalDateTime now) {
        // 해지를 기다리는 동안은 원고료 기한보다 먼저다(1231 AK-129).
        if (terminationRequested && (contract.getStatus() == ContractStatus.CONCLUSION_PENDING
                || contract.getStatus() == ContractStatus.CONCLUDED)) {
            return neutral(ContractNextActionType.TERMINATION_REVIEW);
        }
        return switch (contract.getStatus()) {
            case DRAFT -> neutral(ContractNextActionType.CONTINUE_DRAFT);
            case REVIEW_PENDING -> neutral(ContractNextActionType.WAIT_REVIEW);
            case REVIEW_REJECTED ->
                    new NextAction(ContractNextActionType.FIX_AND_RESUBMIT, null, ContractStatusTone.WARNING);
            case SIGNING -> contract.getBrandSignedAt() != null
                    ? neutral(ContractNextActionType.MY_SIGNED)
                    : new NextAction(ContractNextActionType.SIGN, contract.getSignatureDeadlineAt(), ContractStatusTone.WARNING);
            case CONCLUSION_PENDING -> neutral(ContractNextActionType.BOTH_SIGNED);
            case CONCLUDED -> fixedFeeDueAt != null && !now.isAfter(fixedFeeDueAt)
                    ? new NextAction(ContractNextActionType.FIXED_FEE_DUE, fixedFeeDueAt, ContractStatusTone.NEUTRAL)
                    : neutral(ContractNextActionType.SIGNED);
            case EXPIRED -> neutral(ContractNextActionType.PASSED);
            default -> neutral(ContractNextActionType.NONE);
        };
    }

    private static NextAction neutral(ContractNextActionType type) {
        return new NextAction(type, null, ContractStatusTone.NEUTRAL);
    }

    public static ContractListItem of(Contract contract, long itemCount, LocalDateTime fixedFeeDueAt, boolean terminationRequested,
                                      LocalDateTime now) {
        ContractStatus status = contract.getStatus();
        return new ContractListItem(
                contract.getId(),
                contract.getContractNumber(),
                contract.getTitle(),
                contract.getCreator() == null ? null : contract.getCreator().getShowroomName(),
                itemCount,
                contract.getGroupBuyStartAt(),
                contract.getGroupBuyEndAt(),
                contract.getCreatedAt(),
                status,
                status.getLabel(),
                status.getTone(),
                status.isEditable() ? EntryMode.EDIT : EntryMode.VIEW,
                SanctionHoldView.forBrand(contract),
                nextActionOf(contract, fixedFeeDueAt, terminationRequested, now),
                terminationRequested,
                fixedFeeDueAt == null ? null : KstDates.toKstDate(fixedFeeDueAt)
        );
    }
}
