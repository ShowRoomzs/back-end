package showroomz.domain.proposal.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 제안서의 판매 방식(결정 7-110 · 69 계획 3-2). 공구 전용 링크로 파는 제안은 쇼룸에서 계약 · 정산하지 않는다 — 계약으로 가져올 수 없다.
 */
@Getter
@AllArgsConstructor
public enum ProposalSaleMethod {
    SHOWROOM("쇼룸에서 판매"),
    /** 브랜드의 자사몰 · 스마트스토어에서 이 공구만을 위한 링크로 판다. */
    EXTERNAL_LINK("공구 전용 링크로 판매");

    private final String label;
}
