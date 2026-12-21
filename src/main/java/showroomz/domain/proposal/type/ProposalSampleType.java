package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 샘플(61 설계서 2-1). */
@Getter
@AllArgsConstructor
public enum ProposalSampleType {
    ADVANCE("먼저 보내 드려요"),
    AFTER_CONFIRM("공구 확정 뒤 보내 드려요"),
    NONE("없어요");

    private final String label;
}
