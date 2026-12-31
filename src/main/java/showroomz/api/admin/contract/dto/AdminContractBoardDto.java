package showroomz.api.admin.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.contract.type.AdminContractBoardGroup;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.global.dto.PageResponse;

import java.time.LocalDateTime;

/** 어드민 계약 첫 화면(68 계획 · AG-23 · ui-admin-01-contracts A1 · L0 ~ L4). */
public final class AdminContractBoardDto {

    private AdminContractBoardDto() {
    }

    @Schema(name = "AdminContractBoard", description = "계약 첫 화면 — 글자 줄 숫자 4개와 고른 묶음의 표")
    public record Board(
            @Schema(description = "아래 표의 묶음. `group`을 보내지 않으면 처리할 일이고, 검색했는데 처리할 일에 없으면 결과가 있는 첫 묶음이다",
                    example = "TODO") AdminContractBoardGroup group,
            Counts counts,
            @Schema(description = "처리할 일 가운데 기한이 지난 수(검색어 반영)", example = "0") long overdueCount,
            @Schema(description = "고른 묶음의 줄") PageResponse<Row> rows) {
    }

    @Schema(name = "AdminContractBoardCounts", description = "묶음별 수 — 검색어를 반영한다. 검색어가 없을 때 `todo`는 왼쪽 메뉴 숫자와 같다")
    public record Counts(
            @Schema(example = "6") long todo,
            @Schema(example = "3") long waiting,
            @Schema(example = "10") long concluded,
            @Schema(example = "4") long closed) {
    }

    @Schema(name = "AdminContractBoardRow")
    public record Row(
            @Schema(example = "41") Long contractId,
            @Schema(example = "CTR-20260813-041") String contractNumber,
            @Schema(description = "공구명", example = "가을 리페어 크림 공구") String title,
            Long marketId,
            @Schema(example = "글로우랩") String brandName,
            Long creatorId,
            @Schema(example = "예린 뷰티", nullable = true) String creatorName,
            @Schema(example = "REVIEW_PENDING") ContractStatus status,
            @Schema(description = "표 첫 칸의 종류 — 처리할 일: REVIEW · SIGNATURE · CONCLUSION · TERMINATION, 기다리는 중: SIGNING · PAUSED · "
                    + "REVIEW_REJECTED. 계약 성립 · 종료는 null", nullable = true, example = "REVIEW") String kind,
            @Schema(description = "종류 이름 — 검토 · 서명 확인 · 공구 생성 · 해지 요청 · 서명 중 · 멈춤 · 검토 반려", nullable = true,
                    example = "검토") String kindLabel,
            @Schema(description = "기다리는 것 — 기다리는 중만", nullable = true, example = "브랜드가 고치는 중") String waitingFor,
            @Schema(description = "처리 기한 — 검토 · 해지 요청은 접수 + 3영업일(해지 요청은 공구 시작이 더 빠르면 시작 시각), 서명은 서명 기한, "
                    + "공구 생성은 공구 시작. 멈춘 계약 · 반려는 null", nullable = true) LocalDateTime dueAt,
            @Schema(description = "기한이 지났는가", example = "false") boolean overdue,
            @Schema(description = "서명한 사람 수(0 ~ 2)", example = "1") int signedCount,
            @Schema(description = "올린 문서 수(0 ~ 2) — 서명 완료 계약서 · 감사추적인증서", example = "1") int documentCount,
            @Schema(description = "확인할 것 수 — 기준을 넘은 값 + 브랜드가 고시 양식을 직접 고른 상품 + 「상품상세 참조」로 적은 칸. "
                    + "계약 성립 · 종료는 0", example = "3") int checkCount,
            @Schema(description = "정지 당사자 — BRAND · CREATOR · BOTH", nullable = true) String suspendedParty,
            LocalDateTime startAt,
            LocalDateTime endAt,
            @Schema(description = "공구 상태 — 계약 성립만", nullable = true, example = "PREPARING") String groupBuyStatus,
            @Schema(description = "공구 상태 이름", nullable = true, example = "준비 중") String groupBuyStatusLabel,
            @Schema(description = "계약 성립 시각", nullable = true) LocalDateTime establishedAt,
            @Schema(description = "종료 사유 — DECLINED · EXPIRED · CANCELED · TERMINATED", nullable = true) ContractStatus closeReason,
            @Schema(description = "종료 사유 이름", nullable = true, example = "해지") String closeReasonLabel,
            @Schema(description = "종료 시각", nullable = true) LocalDateTime closedAt) {
    }
}
