package showroomz.domain.order.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 하위주문 처리 이력 이벤트(34 설계서 1-4) — 상세 모달 「처리 이력」 문구와 1:1. */
@Getter
@RequiredArgsConstructor
public enum FulfillmentEventType {

    PAID("결제완료 · 신규 진입"),
    /** 소비자 취소권 종료를 병기한다(§34-4). */
    PREPARE_STARTED("준비 시작 · 소비자 취소 불가"),
    INVOICE_REGISTERED("송장 등록"),
    INVOICE_UPDATED("송장 수정"),
    PICKUP_UNCONFIRMED("택배 수거 확인 필요 감지"),
    TRACKING_STALLED("배송 조회 멈춤 감지"),
    RETURN_DETECTED("반송 감지"),
    RETURN_COMPLETED("반송 완료 입고 · PG 자동 환불"),
    DELIVERED("배송완료"),
    PURCHASE_CONFIRMED("구매확정 · D+7 자동"),
    CANCEL_REQUESTED("취소 요청"),
    CANCEL_REQUEST_APPROVED("취소 요청 승인 · 요청 항목 취소"),
    CANCEL_REQUEST_REJECTED("취소 요청 거절"),
    /** 소비자 철회 — 브랜드 확인 전에 요청을 거뒀다. 발송 보류가 풀린다(46 수정계획 7-1). */
    CANCEL_REQUEST_WITHDRAWN("취소 요청 철회"),
    CANCELLED_BY_CONSUMER("소비자 취소 · 준비 시작 전"),
    CANCELLED_BY_SELLER("브랜드 취소"),
    /** 환불 큐 집행 완료 — PG 자동이면 actor SYSTEM, 운영자 집행이면 ADMIN(1009 기획 수정본 2-4). */
    REFUND_EXECUTED("환불 완료"),
    /** PG 가 환불을 거절했다 — 어드민 환불 관리 「실패」 탭이 재시도한다. */
    REFUND_FAILED("환불 실패 · 운영자 확인"),
    /** 운영자 사유 환불 편입(어드민 06a B5 · 06b B2) — 집행은 환불 관리에서 따로. */
    REFUND_ENQUEUED_BY_OPERATOR("운영자 사유 환불 편입"),
    /** 소비자 수령일 이의 — 운영자가 배송완료일을 정정한다(어드민 06a B3). 구매확정 예정도 다시 센다. */
    DELIVERED_AT_CORRECTED("배송완료일 수정"),
    /** 운영자 사유 환불 편입 철회(어드민 06c · 41 보고 2번) — 집행 전 운영자 사유 환불만. */
    REFUND_VOIDED("운영자 사유 환불 편입 철회"),
    /** PG 콘솔 등 밖에서 돌려준 환불의 수동 완료 기록(어드민 06c · 41 보고 2번) — PG 를 부르지 않는다. */
    REFUND_RECORDED_MANUALLY("환불 수동 완료 기록"),
    /** 원래 결제액 초과 환급의 계좌 송금 완료 기록(1021 설계서 4-5 · 06c M3) — 시스템은 송금하지 않는다. */
    REFUND_TRANSFERRED("계좌 송금 완료"),
    /** 추적 정지 N일 뒤 운영자 분실 판정(어드민 06a · 41 보고 3번) — 하위주문 취소 · PG 자동 환불. */
    LOST_RESOLVED("배송 분실 처리 · PG 자동 환불"),
    /** 추적 정지 소비자 선택(1021 기-15) — detail = 재발송 · 환불. 브랜드에 알림이 간다. */
    STALL_CHOICE_MADE("배송 조회 멈춤 · 소비자 선택"),
    /** 추적 정지 뒤 새 송장으로 다시 보냈다(1021 기-15 · 소비자 재발송 선택의 처리). */
    RESHIPPED_AFTER_STALL("배송 조회 멈춤 후 재발송");

    private final String label;

    /** 화면에 보일 이름 — 운영자가 대신한 취소는 「브랜드 취소」가 아니다({@link OrderCancelType#labelOf}와 같은 말). */
    public String labelOf(FulfillmentActorType actor, boolean adminScreen) {
        return this == CANCELLED_BY_SELLER ? OrderCancelType.SELLER_DIRECT.labelOf(actor, adminScreen) : label;
    }
}
