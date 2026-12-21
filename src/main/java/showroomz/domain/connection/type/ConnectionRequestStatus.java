package showroomz.domain.connection.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/**
 * 연결 요청 1건의 상태(61 설계서 1-2). 쌍의 상태({@link ConnectionStatus})와 따로 간다 — 기다리는 요청은 쌍마다 1건이고,
 * 그동안 쌍은 {@code REQUESTED} 다.
 */
@Getter
@AllArgsConstructor
public enum ConnectionRequestStatus {
    PENDING("기다리는 중"),
    ACCEPTED("수락"),
    REJECTED("거절"),
    /** 붙은 제안서의 회신 기한이 지남 · 인플루언서 탈퇴. 제안서 없는 요청은 기한으로 마감하지 않는다. */
    EXPIRED("기한 지남"),
    /** 브랜드가 취소 · 붙은 제안서 삭제 · 브랜드 탈퇴. 스튜디오 목록에서는 사라진다. */
    CANCELED("취소함");

    private final String label;

    /** 처리함(B7 · S12 「처리함」 탭) — 기다리는 중이 아닌 것 전부. */
    public static final Set<ConnectionRequestStatus> PROCESSED = EnumSet.of(ACCEPTED, REJECTED, EXPIRED, CANCELED);
}
