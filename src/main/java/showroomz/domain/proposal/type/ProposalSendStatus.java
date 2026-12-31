package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/** 보낸 건 상태(61 설계서 1-1). 정산 조정의 {@code ProposalStatus} 와 섞지 않으려고 두 단어 이름을 쓴다(0-14). */
@Getter
@AllArgsConstructor
public enum ProposalSendStatus {
    PENDING("기다리는 중"),
    /** [1230 이전 기록] 전용 링크를 처음 엶. */
    LINK_OPENED("링크 열림"),
    /** [1230 이전 기록] 그 링크로 스튜디오 신청을 냄 — 마감하지 않는다. */
    APPLIED("가입 신청함"),
    ACCEPTED("수락"),
    REJECTED("거절"),
    EXPIRED("기한 지남"),
    CANCELED("취소함");

    private final String label;

    /** 기다리는 중 묶음(같은 제안서를 그 사람에게 또 보낼 수 없음 · 0-6). */
    public static final Set<ProposalSendStatus> WAITING = EnumSet.of(PENDING, LINK_OPENED, APPLIED);
    /** 끝(이 뒤로 바뀌지 않음). */
    public static final Set<ProposalSendStatus> ENDED = EnumSet.of(EXPIRED, CANCELED);

    public boolean isWaiting() {
        return WAITING.contains(this);
    }
}
