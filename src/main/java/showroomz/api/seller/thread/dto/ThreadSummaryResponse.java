package showroomz.api.seller.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

@Getter
public class ThreadSummaryResponse {

    @Schema(description = "전체 스레드 안 읽은 수 합계 — GNB 배지용(폴링 대상)", example = "5")
    private final long unreadCount;

    @Schema(description = "기다리는 중인 보낸 연결 요청 수 — 04 B7 「보낸 요청 N」 탭 숫자(61 설계서 7-6)", example = "2")
    private final long pendingSentRequests;

    public ThreadSummaryResponse(long unreadCount, long pendingSentRequests) {
        this.unreadCount = unreadCount;
        this.pendingSentRequests = pendingSentRequests;
    }
}
