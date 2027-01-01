package showroomz.api.admin.metrics.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 운영 지표 18개(68 계획 3-12 · AI-39 · 어드민 21 rev.12) — 이름 · 세는 법 한 줄 · 값 종류 · 나쁜 쪽 · 막대 단위 성질을 지표가 든다.
 * 순서가 곧 화면 왼쪽 목록의 순서다.
 */
@Getter
@RequiredArgsConstructor
public enum MetricKey {
    // 판매
    GMV(Group.SALES, "거래액", ValueType.AMOUNT, "원", BetterWhen.UP, true, true, "결제한 날 기준 · 취소한 주문도 포함"),
    ORDERS(Group.SALES, "주문", ValueType.COUNT, "건", BetterWhen.UP, true, true, "결제한 날 기준 · 취소한 주문도 포함"),
    GMV_MEDIAN(Group.SALES, "공구당 거래액", ValueType.AMOUNT, "원", BetterWhen.UP, false, false,
            "판매한 공구를 거래액 순으로 놓았을 때 가운데 값"),
    RETURN_EXCHANGE_RATE(Group.SALES, "반품·교환율", ValueType.RATE, "%", BetterWhen.DOWN, false, false,
            "반품·교환 신청 ÷ 배송완료"),
    // 공구
    GROUP_BUYS_RUN(Group.GROUP_BUY, "판매한 공구", ValueType.COUNT, "건", BetterWhen.UP, true, false, "기간 중 하루라도 판매한 공구"),
    MIN_QUANTITY_RATE(Group.GROUP_BUY, "최소 물량 달성률", ValueType.RATE, "%", BetterWhen.UP, false, false,
            "기간 중 종료된 공구만 · 취소 수량은 뺌"),
    BRAND_ROI(Group.GROUP_BUY, "브랜드 ROI", ValueType.RATIO, "배", BetterWhen.UP, false, false,
            "거래액 ÷ (리워드 + 원고료(고정 지급)) · 기간 중 종료된 공구의 가운데 값"),
    // 브랜드 · 인플루언서
    ACTIVE_CREATORS(Group.PARTNER, "판매한 인플루언서", ValueType.COUNT, "명", BetterWhen.UP, false, false,
            "기간 중 결제가 1건 이상 있는 공구 기준"),
    ACTIVE_BRANDS(Group.PARTNER, "판매한 브랜드", ValueType.COUNT, "곳", BetterWhen.UP, false, false,
            "기간 중 결제가 1건 이상 있는 공구 기준"),
    CREATOR_REGROUPBUY_RATE(Group.PARTNER, "인플루언서 재공구율", ValueType.RATE, "%", BetterWhen.UP, false, false,
            "판매한 인플루언서 중 지금까지 공구를 두 번 이상 연 비율"),
    BRAND_RECONTRACT_RATE(Group.PARTNER, "브랜드 재계약률", ValueType.RATE, "%", BetterWhen.UP, false, false,
            "계약한 브랜드 중 지금까지 두 번 이상 계약한 비율"),
    CONTRACTS_ESTABLISHED(Group.PARTNER, "계약 성립", ValueType.COUNT, "건", BetterWhen.UP, false, true, "계약이 성립한 날 기준"),
    NEW_ONBOARDING(Group.PARTNER, "신규 입점", ValueType.COUNT, "건", BetterWhen.NONE, false, true, "입점을 승인한 날 기준"),
    // 소비자
    BUYERS(Group.CONSUMER, "구매 소비자", ValueType.COUNT, "명", BetterWhen.UP, true, false,
            "한 번 이상 결제한 소비자 · 같은 사람은 한 번만"),
    NEW_CONSUMERS(Group.CONSUMER, "신규 가입", ValueType.COUNT, "명", BetterWhen.UP, true, true, "가입한 날 기준"),
    REPURCHASE_RATE(Group.CONSUMER, "재구매율", ValueType.RATE, "%", BetterWhen.UP, false, false,
            "구매 소비자 중 지금까지 두 번 이상 구매한 비율"),
    FOLLOWER_CONVERSION(Group.CONSUMER, "팔로워 구매율", ValueType.RATE, "%", BetterWhen.UP, false, false,
            "결제하기 전에 팔로우한 소비자 ÷ 쇼룸 팔로워"),
    // 운영
    ON_TIME_RATE(Group.OPERATION, "기한 안에 처리", ValueType.RATE, "%", BetterWhen.UP, false, false, "기한이 있는 운영자 처리할 일");

    private final Group group;
    private final String label;
    private final ValueType valueType;
    private final String unit;
    private final BetterWhen betterWhen;
    /** 일별 막대가 있는가 — 비율과 가끔 생기는 일은 하루로 나누면 0 이나 100% 만 나와 주별부터 보인다. */
    private final boolean daily;
    /** 「누적」이 있는가 — 구매 소비자는 같은 사람이 겹쳐 누적을 두지 않는다. */
    private final boolean cumulative;
    private final String definition;

    /** 증감을 %로도 적는가(거래액 · 주문 · 공구당 거래액 · 구매 소비자 · 신규 가입). */
    public boolean hasDeltaPercent() {
        return this == GMV || this == ORDERS || this == GMV_MEDIAN || this == BUYERS || this == NEW_CONSUMERS;
    }

    /** 거래액 · 주문 · 반품·교환율 — 표를 공구별 · 브랜드별 · 인플루언서별로 바꿔 본다. */
    public boolean hasTableChoice() {
        return this == GMV || this == ORDERS || this == RETURN_EXCHANGE_RATE;
    }

    @Getter
    @RequiredArgsConstructor
    public enum Group {
        SALES("판매"), GROUP_BUY("공구"), PARTNER("브랜드 · 인플루언서"), CONSUMER("소비자"), OPERATION("운영");

        private final String label;
    }

    public enum ValueType { COUNT, AMOUNT, RATE, RATIO }

    public enum BetterWhen { UP, DOWN, NONE }
}
