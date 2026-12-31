package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 보낸 길(61 설계서 2-4). */
@Getter
@AllArgsConstructor
public enum ProposalSendChannel {
    CONNECTION_REQUEST("연결 요청"),
    THREAD("대화방"),
    /** PDF · 링크 · 안내문은 1230 이전 기록 — 새로 쓰지 않는다(AK-72 · 86). */
    PDF("PDF"),
    LINK("링크"),
    GUIDE_TEXT("안내문"),
    PUBLIC_LINK("공용 링크");

    private final String label;
}
