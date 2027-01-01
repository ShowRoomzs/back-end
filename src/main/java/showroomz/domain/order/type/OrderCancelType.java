package showroomz.domain.order.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 취소 3경로(§34-8) — 취소 탭 「취소 사유」 열의 표기이자 취소율 반영 여부의 구분값이다.
 * 취소율 집계는 운영정책 [근거 대기](§34-13 #8)라 집계 테이블은 없다 — 이 값으로 소급 집계한다.
 */
@Getter
@RequiredArgsConstructor
public enum OrderCancelType {

    /** 준비 시작 전 · PG 자동 취소 — 브랜드·운영자 개입 없음 · 취소율 미반영. */
    CONSUMER("소비자 취소 · 준비 시작 전"),
    /** 준비 시작 후 · 브랜드 승인 — 환불은 운영자 · 취소율 미반영. */
    REQUEST_APPROVED("취소 요청 승인 · 브랜드 승인"),
    /** 품절·하자 — 환불은 운영자 · 취소율 반영. */
    /** 직권 취소(1021 기-16 라벨 통일) — 브랜드 · 운영자 대행 모두. 주체는 {@code cancel_actor_type}. */
    SELLER_DIRECT("브랜드 취소"),
    /** 추적 정지 N일 뒤 운영자 분실 판정(41 보고 3번) — 재고는 돌아오지 않는다 · PG 자동 환불 · 취소율 미반영. */
    LOST("배송 분실 · 운영자 처리"),
    /** 송장이 여러 장인 하위주문에서 한 장만 반송됨(68 계획 · AH-15 13번) — 그 송장의 항목만 환불. 재고는 되돌리지 않는다 · 취소율 미반영. */
    RETURNED_TO_SENDER("배송 반송");

    private final String label;

    /**
     * 화면에 보일 이름(68 계획 · AJ-66) — 브랜드가 한 취소와 운영자가 대신한 취소를 나눠 부른다. 운영자가 한 것은 어드민에서 「운영자 취소」,
     * 파트너센터에서 「운영팀 취소」다.
     */
    public String labelOf(FulfillmentActorType actor, boolean adminScreen) {
        if (this == SELLER_DIRECT && actor == FulfillmentActorType.ADMIN) {
            return adminScreen ? "운영자 취소" : "운영팀 취소";
        }
        return label;
    }

    /** 보낸 뒤 배송 과정에서 끝난 항목 — 정산 · 성과에서 취소가 아니라 배송 예외로 센다. */
    public boolean isDeliveryException() {
        return this == LOST || this == RETURNED_TO_SENDER;
    }
}
