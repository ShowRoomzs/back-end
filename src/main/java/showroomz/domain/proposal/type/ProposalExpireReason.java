package showroomz.domain.proposal.type;

/** 보낸 건 마감 사유(61 설계서 2-4). */
public enum ProposalExpireReason {
    DEADLINE,
    /** 회신 기한 「링크를 닫을 때까지」 — 브랜드가 공용 링크를 닫음. */
    PUBLIC_LINK_CLOSED,
    APPLICATION_REJECTED,
    BRAND_UNAVAILABLE,
    COUNTERPARTY_WITHDRAWN,
    DUPLICATE
}
