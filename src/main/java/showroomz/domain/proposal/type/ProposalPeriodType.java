package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 공구 기간 정하는 방식(61 설계서 2-1). */
@Getter
@AllArgsConstructor
public enum ProposalPeriodType {
    DATES("날짜 지정"),
    DAYS("일수만");

    private final String label;
}
