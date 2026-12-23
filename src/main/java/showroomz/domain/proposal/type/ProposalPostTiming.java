package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 콘텐츠 게시 시점(61 설계서 2-1). */
@Getter
@AllArgsConstructor
public enum ProposalPostTiming {
    OPEN_DAY("공구 오픈 당일"),
    DAY_BEFORE("공구 오픈 하루 전"),
    FREE("공구 기간 안에 자유롭게");

    private final String label;
}
