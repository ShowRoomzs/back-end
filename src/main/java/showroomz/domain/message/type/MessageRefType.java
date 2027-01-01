package showroomz.domain.message.type;

/** 카드가 가리키는 객체 — 액션 상태는 스냅샷이 아니라 이 객체에서 읽는다(36 설계 0-3). */
public enum MessageRefType {
    CONTRACT_RESEND_REQUEST,
    CONTRACT,
    /** 계약 해지 요청 1건 — 동의 확인 카드(1021 설계서 1-6). */
    CONTRACT_TERMINATION_REQUEST,
    /** 직권 중단 통지 1건 — 사전 통지 카드(1021 설계서 2-3). */
    GROUP_BUY_ADMIN_SUSPENSION,
    /** 정산 조정 협의 — 개설 · D-1 · 결과 카드(44 이슈 스레드 설계서 5-1). */
    SETTLEMENT_ADJUSTMENT,
    /** 정산 조정 제안 — 요청 · 다른 금액 제안 · 동의 · 반대 카드. 카드의 버튼 상태를 이 행에서 읽는다. */
    SETTLEMENT_ADJUSTMENT_PROPOSAL,
    /** 계정 정지 1건 — 정지 · 해제 카드(52 설계서 0-12). 브랜드는 brand_sanction, 인플루언서는 그쪽 정지 행의 id 다. */
    MEMBER_SANCTION,
    /** 공구 1건 — 스레드 자동 안내 링크(12-10 2-4). */
    GROUP_BUY,
    /** 정산 1건 — 스레드 자동 안내 링크(12-10 2-4). */
    SETTLEMENT,
    /** 연결 요청 1건 — 연결 요청 수락 첫 카드(61 설계서 5-6). */
    CONNECTION_REQUEST,
    /** 상품 1건 — 다시 진열 결과 카드(68 계획 AJ-58). */
    PRODUCT,
    /** 브랜드 확인 요청 1건 — 「소비자 문의 확인」 카드(68 계획 AK-44). 답했는지를 이 행에서 읽는다. */
    INQUIRY_BRAND_CHECK,
    /** 전체 메시지 1건 — 「공지」 카드의 제목 · 내용(68 계획 AJ-52). */
    OPERATOR_BROADCAST,
    /** 보낸 제안 1건 — 제안서 카드 · 회색 한 줄(61 설계서 5-6). */
    PROPOSAL_SEND
}
