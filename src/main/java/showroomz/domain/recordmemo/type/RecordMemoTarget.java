package showroomz.domain.recordmemo.type;

/**
 * 운영자 메모를 다는 거래 기록(68 계획 3-10 · AH-20 · AH-27 · AH-33 · AI-28). 회원 메모(브랜드 · 인플루언서 · 소비자)는 테이블이 따로 있다.
 */
public enum RecordMemoTarget {
    /** 하위주문 — {@code order_delivery_group.delivery_group_id}(AH-20). */
    ORDER,
    /** 반품 · 교환 — {@code order_claim.claim_id}(AH-27). */
    CLAIM,
    /** 환불 — {@code order_refund_task.refund_task_id}(AH-33). */
    REFUND,
    /** 정산 — {@code settlement.settlement_id}(AI-28). */
    SETTLEMENT
}
