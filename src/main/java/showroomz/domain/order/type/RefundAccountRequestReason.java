package showroomz.domain.order.type;

/** 환불계좌 다시 요청 사유(68 계획 · AH-32 · 어드민 06c B4-b). */
public enum RefundAccountRequestReason {
    HOLDER_MISMATCH("예금주가 주문한 분과 달라요"),
    ACCOUNT_INVALID("계좌번호가 맞지 않아요"),
    UNRECEIVABLE("받을 수 없는 계좌예요");

    private final String label;

    RefundAccountRequestReason(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
