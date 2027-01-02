package showroomz.domain.performance.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 성과 상세 · 성과 보고서에만 쓰는 원천값(63 성과보고서 설계서 3절 · 수정요청 AD-A ~ E · J) — {@link PerformanceFacts} 에 일자별 · 시간대 ·
 * 옵션별 · 게시물 기본 정보 · 상품 가격을 더한다. 목록 · KPI 는 이 값을 만들지 않는다.
 *
 * @param post                  공구 게시물 기본 정보 — 게시물이 없으면 null
 * @param days                  공구 기간(KST) 하루 1줄 — 숫자가 없는 날도 0 으로 있다
 * @param postViewsAvailable    일자별 게시물 조회를 낼 수 있는가 — 원본이 지워졌고 일별 확정값도 없는 옛 공구면 false
 * @param products              계약 상품별 가격 · 옵션 — 계약 순서({@code facts.products()} 와 같은 순서 · 길이)
 * @param ordersClosedAt        주문이 전부 종결된 시각 — 집계 중이면 null
 * @param settlementConfirmedAt 정산 확정 시각 — 확정 전이면 null
 */
public record PerformanceDetailFacts(
        PerformanceFacts facts,
        PostInfo post,
        List<Day> days,
        boolean postViewsAvailable,
        List<ProductInfo> products,
        LocalDateTime ordersClosedAt,
        LocalDateTime settlementConfirmedAt
) {

    /**
     * @param publishedAt 게시물 등록 시각
     * @param exposedFrom 노출 시작 — 공구 시작과 게시물 등록 중 늦은 쪽
     * @param exposedTo   노출 끝 — 공구 종료
     */
    public record PostInfo(Long postId, String title, LocalDateTime publishedAt, LocalDateTime exposedFrom,
                           LocalDateTime exposedTo) {
    }

    /**
     * 하루 — 주문 · 거래액은 <b>주문일(결제 시각)</b> 기준이다. 그날 주문한 건이 뒤에 구매확정되면 그날의 확정 거래액에 든다.
     *
     * @param postImpressions 게시물 조회(회)
     * @param orders          주문(결제 완료 하위주문 건)
     * @param postOrders      그중 게시물에서 이어진 주문(건)
     * @param confirmedAmount 확정 거래액(원) — 전 날짜 합 = 공구 확정 거래액
     * @param hours           0 ~ 23시 24칸
     */
    public record Day(LocalDate date, long postImpressions, int orders, int postOrders, long confirmedAmount,
                      List<Hour> hours) {

        /** 조회가 가장 많았던 시 — 조회가 없으면 null · 같으면 이른 시. */
        public Integer peakViewHour() {
            Hour peak = null;
            for (Hour hour : hours) {
                if (hour.postImpressions() > 0 && (peak == null || hour.postImpressions() > peak.postImpressions())) {
                    peak = hour;
                }
            }
            return peak == null ? null : peak.hour();
        }

        /** 주문이 가장 많았던 시 — 주문이 없으면 null · 같으면 이른 시. */
        public Integer peakOrderHour() {
            Hour peak = null;
            for (Hour hour : hours) {
                if (hour.orders() > 0 && (peak == null || hour.orders() > peak.orders())) {
                    peak = hour;
                }
            }
            return peak == null ? null : peak.hour();
        }
    }

    public record Hour(int hour, long postImpressions, int orders, int postOrders) {
    }

    /**
     * @param regularPrice  계약 때 상품 정가 — 계약 스냅샷
     * @param discountRate  할인율(% 정수) — 정가나 공구가가 없으면 null
     * @param options       옵션별 — 옵션이 하나뿐인 상품은 빈 목록(상품 줄과 같다)
     */
    public record ProductInfo(Long contractItemId, Integer regularPrice, Integer groupBuyPrice, Integer discountRate,
                              List<OptionLine> options) {
    }

    /**
     * 옵션 1개 — 팔리지 않은 계약 옵션도 줄이 있다. 상세 조회는 상품 단위로만 기록해 옵션 값이 없다.
     *
     * @param extraPrice       옵션가(공구가에 더해지는 금액) — 모르면 null
     * @param unitReward       1개당 리워드(원) — 계약에 없는(지워진) 옵션이면 null
     * @param orderCount       이 옵션이 든 하위주문(건) — 한 주문에 두 옵션이 들면 둘 다 센다
     */
    public record OptionLine(Long variantId, String name, Integer extraPrice, Long unitReward, int orderCount, long confirmedQuantity,
                             long confirmedAmount, long rewardAmount, long returnedQuantity) {
    }
}
