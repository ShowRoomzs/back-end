package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 가격 공개(61 설계서 2-1). */
@Getter
@AllArgsConstructor
public enum ProposalPriceDisclosure {
    ALLOWED("콘텐츠에 공구가를 적어도 돼요"),
    LINK_ONLY("가격은 구매 링크에서만");

    private final String label;
}
