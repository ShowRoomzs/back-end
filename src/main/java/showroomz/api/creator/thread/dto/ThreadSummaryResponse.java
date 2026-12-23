package showroomz.api.creator.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

@Getter
public class ThreadSummaryResponse {

    @Schema(description = "전체 스레드 안 읽은 수 합계", example = "4")
    private final long unreadCount;

    @Schema(description = "미처리 연결 요청 건수 — 0건이면 `요청함` 탭 배지 숨김(§14-3)", example = "2")
    private final long pendingRequestCount;

    @Schema(description = "답할 제안 수 — 연결된 브랜드가 대화방으로 보낸 기다리는 제안(기한 안 · 첫 카드에 붙은 것 포함)(61 설계서 7-6). "
            + "사이드바 「연결·소통」 배지 = 「내가 처리할 일」 계산에 쓴다", example = "1")
    private final long pendingProposalCount;

    public ThreadSummaryResponse(long unreadCount, long pendingRequestCount, long pendingProposalCount) {
        this.unreadCount = unreadCount;
        this.pendingRequestCount = pendingRequestCount;
        this.pendingProposalCount = pendingProposalCount;
    }
}
