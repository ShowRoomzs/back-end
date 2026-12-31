package showroomz.api.seller.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.contract.type.ContractViolation;

import java.util.List;

@Schema(description = "「제안서에서 가져오기」 미리보기(61 설계서 9-1 · 9-2) — values 로 칸을 덮어쓰고 proposalSendId 를 실어 PUT 한다")
public record ContractProposalImportResponse(
        Long proposalSendId,
        Long creatorId,
        String showroomName,
        @Schema(description = "계약 칸 값 — version 은 비어 있다(화면이 들고 있는 값으로 PUT)") ContractUpdateRequest values,
        @Schema(description = "제안서의 희망 공구 기간 — 글이라 칸에 넣지 않고 보여 주기만 한다. 공구 시작 · 종료는 직접 고른다",
                example = "1월 12일 ~ 1월 18일 (7일)", nullable = true) String proposalPeriodText,
        @Schema(description = "지금 상품 상태로 돌린 하드 검증 — 진열에서 내려간 상품 · 정가 < 공구가 등. 빈 칸(REQUIRED)은 빼고 내린다")
        List<ContractViolation> violations
) {
}
