package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 샘플 제공(61 설계서 2-1 · 이름표는 1230). */
@Getter
@AllArgsConstructor
public enum ProposalSampleType {
    ADVANCE("제안 수락 후"),
    /** 계약을 쓰지 않는 공구 전용 링크 판매에서는 고를 수 없다. */
    AFTER_CONFIRM("계약 후"),
    NONE("없음");

    private final String label;
}
