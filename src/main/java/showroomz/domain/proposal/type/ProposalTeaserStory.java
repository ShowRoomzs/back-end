package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 예고 스토리(61 설계서 2-1). */
@Getter
@AllArgsConstructor
public enum ProposalTeaserStory {
    NONE("없음"),
    TWO_DAYS_BEFORE("오픈 2일 전"),
    DAY_BEFORE("오픈 하루 전");

    private final String label;
}
