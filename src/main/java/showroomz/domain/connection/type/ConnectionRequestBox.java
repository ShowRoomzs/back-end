package showroomz.domain.connection.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/** 요청함 탭(B7 「기다리는 중 · 처리함」 · S12) — 리포지토리가 받는 상태 묶음. */
@Getter
@AllArgsConstructor
public enum ConnectionRequestBox {
    PENDING(EnumSet.of(ConnectionRequestStatus.PENDING)),
    PROCESSED(ConnectionRequestStatus.PROCESSED);

    private final Set<ConnectionRequestStatus> statuses;
}
