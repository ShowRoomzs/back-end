package showroomz.domain.groupbuy.service.port;

import showroomz.domain.contract.entity.ContractItem;
import showroomz.domain.contract.service.ContractUnitRewards;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 판매 관리 포트(설계서 5-1). 공구 도메인은 인터페이스만 정의하고 의존한다.
 *
 * <p>판매 모듈이 이 포트를 구현하려면 주문에 공구 귀속({@code order_product.group_buy_id})이 필요하다 —
 * 지금은 없다. 구현이 없는 동안 {@link EmptyGroupBuySalesReader}가 empty를 돌려주고 응답은 null이 된다.
 *
 * <p><b>없는 값은 empty지 0이 아니다</b>(설계서 0-6). 미종결 주문 0은 「정산해도 된다」는 뜻이라
 * 판매 모듈이 없어서 0이 나오면 정산 게이트가 거짓으로 열린다.
 */
public interface GroupBuySalesReader {

    /** 취소·반품 반영 판매 실적. */
    Optional<GroupBuySales> readSales(Long groupBuyId);

    /** 전체·종결·미종결 주문 건수. §29-11 종결 경로 5종의 판정은 판매 모듈이 한다. */
    Optional<GroupBuyOrderClosure> readClosure(Long groupBuyId);

    /**
     * 기준 시각 이후 주문 건수 — 스튜디오 B5a 「숨김 이후 0건」(31 설계 8-1). empty와 0은 다르다 — 0은
     * 「숨김이 판매를 멈췄다」는 사실 주장이라 판매 모듈이 없어서 0이 나오면 거짓말이 된다.
     */
    Optional<Long> countOrdersSince(Long groupBuyId, LocalDateTime since);

    /**
     * 여러 공구의 합계를 한 번에(68 계획 · AG-27) — 목록 한 페이지. 정의는 {@link #readSales} · {@link #readClosure}와 같고, 주문이 없는 공구는
     * 결과에 없다(0으로 본다).
     */
    Map<Long, GroupBuyTotals> readTotals(Collection<Long> groupBuyIds);

    /** 날짜별 주문 수(68 계획 · AG-28) — 결제한 날(한국 시각) · 취소되지 않은 줄이 있는 주문. 주문이 없는 날은 없다. */
    Map<LocalDate, Long> countOrdersByDay(Long groupBuyId);

    /** @param unclosedCount 남은 주문 — 구매 확정 · 환불로 끝나지 않은 하위 주문 수 */
    record GroupBuyTotals(int quantity, long amount, int unclosedCount) {
        public static final GroupBuyTotals NONE = new GroupBuyTotals(0, 0L, 0);
    }

    /**
     * 기준 시각 이후 이 공구 주문에 연결된 1:1 문의 건수 — 어드민 B3 「CS 문의」(32 설계 4-5). 「이 주문이 어느 공구의
     * 것인가」는 판매 모듈만 안다 — 공구가 1:1 문의 테이블을 직접 조인하면 판매 모듈이 생기기 전까지 항상 0이 나온다.
     */
    Optional<Long> countOneToOneInquiriesSince(Long groupBuyId, LocalDateTime since);

    /**
     * @param pricedQuantities 상품 · 옵션 · 주문 단가(공구가 + 옵션가)별 유효 수량 — 리워드 합계용. 정산과 같은 1개당 리워드를 찾아
     *                         곱한다({@link ContractUnitRewards})
     */
    record GroupBuySales(int orderCount, long amount, List<ItemQuantity> itemQuantities,
                         List<PricedQuantity> pricedQuantities) {

        /** 단가를 모르는 집계 — 리워드는 계약 공구가 기준으로 센다. */
        public GroupBuySales(int orderCount, long amount, List<ItemQuantity> itemQuantities) {
            this(orderCount, amount, itemQuantities, itemQuantities.stream()
                    .map(q -> new PricedQuantity(q.productId(), null, null, q.quantity())).toList());
        }

        /**
         * 판매 리워드 합계 = Σ 1개당 리워드 × 수량 — 정산 · 계약서와 같은 계산(금액 계약은 옵션에 적은 금액, %로 서명한
         * 계약은 ⌊주문 단가 × 리워드율⌋). 단가를 모르는 행은 계약 공구가로 센다. 계약 항목이 없는 상품은 0이다.
         */
        public long rewardAmount(Map<Long, ContractItem> itemsByProduct) {
            return reward(pricedQuantities.stream(), itemsByProduct);
        }

        /** 상품 하나의 리워드(1226 AK-19) — 합계와 같은 식이라 상품별 값을 더하면 {@link #rewardAmount(Map)} 와 같다. */
        public long rewardAmount(Long productId, Map<Long, ContractItem> itemsByProduct) {
            return reward(pricedQuantities.stream().filter(q -> q.productId().equals(productId)), itemsByProduct);
        }

        /** 상품 하나의 판매액 = Σ 주문 단가 × 유효 수량 — 더하면 {@link #amount()} 와 같다(단가를 모르는 행은 계약 공구가). */
        public long amount(Long productId, Map<Long, ContractItem> itemsByProduct) {
            return pricedQuantities.stream().filter(q -> q.productId().equals(productId))
                    .mapToLong(q -> {
                        Integer unitPrice = unitPrice(q, itemsByProduct.get(productId));
                        return unitPrice == null ? 0L : (long) unitPrice * q.quantity();
                    }).sum();
        }

        private static long reward(Stream<PricedQuantity> quantities, Map<Long, ContractItem> itemsByProduct) {
            ContractUnitRewards rewards = ContractUnitRewards.of(itemsByProduct.values());
            return quantities.mapToLong(q -> {
                Long unit = rewards.unitReward(q.productId(), q.variantId(), q.unitPrice());
                return unit == null ? 0L : unit * q.quantity();
            }).sum();
        }

        private static Integer unitPrice(PricedQuantity q, ContractItem item) {
            return q.unitPrice() != null ? q.unitPrice() : item == null ? null : item.getGroupBuyPrice();
        }
    }

    record ItemQuantity(Long productId, int quantity) {
    }

    /** 상품 · 옵션 · 주문 단가별 유효 수량. {@code unitPrice} 가 null 이면 계약 공구가로, {@code variantId} 가 null 이면 상품 단위로 본다. */
    record PricedQuantity(Long productId, Long variantId, Integer unitPrice, int quantity) {
    }

    /**
     * @param awaitingShipment       미종결 중 배송 처리 대기 — 스튜디오 B7 「배송 처리 대기 18」. 모르면 null
     * @param inReturnOrExchange     미종결 중 반품·교환 처리중 — B7 「반품 처리중 6」. 모르면 null
     *                               (이 둘은 <b>남은 건이 어디 걸려 있나</b>다 — 31 설계 8-1)
     * @param purchaseConfirmedCount 종결 중 구매확정 — 파트너 B6 「확정 310」 · 어드민 B5 「구매확정」. 모르면 null.
     *                               반품·교환 거절 확정(§29-11 ③⑤)은 즉시 구매확정이라 반품·교환 모듈이 생기면 여기 들어온다
     * @param refundedCount          종결 중 환불(결제 후 취소) — B6 「환불 2」. 모르면 null
     *                               (종결 경로 판정은 판매 모듈이 한다 — 공구는 받은 숫자를 그대로 싣는다 · §29-11)
     */
    record GroupBuyOrderClosure(int totalCount, int closedCount, int unclosedCount,
                                Integer awaitingShipment, Integer inReturnOrExchange,
                                List<UnclosedStage> unclosedStages,
                                Integer purchaseConfirmedCount, Integer refundedCount) {
    }

    /**
     * 미종결 주문의 단계별 건수 — 서피스마다 다른 칸을 요구해(스튜디오 2칸 · 어드민 「교환 재발송 대기 · 반품 심사」)
     * 판매 모듈이 단계 목록을 돌려주고 서피스가 묶는다(32 설계 4-8 ⑦). 단계 enum은 판매 관리가 소유한다.
     */
    record UnclosedStage(String stage, String label, int count) {
    }
}
