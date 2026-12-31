package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 회신 기한을 정하는 방법(69 계획 3-7). */
@Getter
@AllArgsConstructor
public enum ProposalReplyDeadlineType {
    /** 보낸 날부터 7 · 14 · 30일. */
    DAYS("보낸 날부터 N일"),
    /** 공용 링크를 닫으면 기다리던 건도 함께 마감된다. */
    UNTIL_LINK_CLOSED("링크를 닫을 때까지");

    private final String label;
}
