package showroomz.api.seller.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 연결 요청 보내기(B2 · B3 · 61 설계서 4-1). 제안서({@code proposalId})는 03a 보내기 창에서만 붙는다. */
public record ConnectionRequestCreateRequest(
        @Schema(description = "받는 쇼룸(인플루언서) id — 쇼룸 검색 결과의 creatorId", example = "41") @NotNull Long creatorId,
        @Schema(description = "요청 메시지 — 200자까지 · 없어도 된다", example = "안녕하세요, 겨울 보습 라인 공구를 같이 하고 싶어요.", nullable = true)
        @Size(max = 200) String message,
        @Schema(description = "첨부 id(presign · complete 를 마친 것) — 3개까지 · 보낸 순서대로 보인다", nullable = true)
        @Size(max = 3) List<Long> attachmentIds,
        @Schema(description = "붙일 제안서 id(03a) — 없으면 연결 요청만. 회신 기한은 제안서의 회신 기한(7 · 14 · 30일)을 따른다", nullable = true)
        Long proposalId) {
}
