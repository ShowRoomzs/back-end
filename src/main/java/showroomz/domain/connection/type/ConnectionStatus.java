package showroomz.domain.connection.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ConnectionStatus {
    REQUESTED("요청중"),
    CONNECTED("연결됨"),
    REJECTED("거절"),
    DISCONNECTED("해제"),
    /**
     * 요청 마감 — 기다리던 연결 요청이 취소 · 기한 지남으로 끝남(61 설계서 1-3). 「거절」로 보이면 안 되고 해제 기록도 지우면 안 돼서 따로 둔다.
     * 다시 요청하면 REJECTED · DISCONNECTED 와 같이 같은 행을 되살린다. 어드민 연결 목록에는 나오지 않는다(연결이 성립한 적 없음).
     */
    CLOSED("요청 마감");

    private final String description;
}
