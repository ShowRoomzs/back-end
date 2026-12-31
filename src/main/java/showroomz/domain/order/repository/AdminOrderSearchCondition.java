package showroomz.domain.order.repository;

import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.order.type.AdminOrderSearchType;
import showroomz.domain.order.type.AdminOrderSort;
import showroomz.domain.order.type.AdminOrderTab;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.domain.payment.type.PaymentMethod;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 어드민 주문 조회 조건(06a) — 단위는 주문(결제 1건)이다. 하위주문 하나라도 조건에 맞으면 그 주문이 나온다.
 *
 * @param status        상태 셀렉트 — null 이면 전체
 * @param marketId      브랜드 상세에서 「이 브랜드 진행 주문 보기」로 넘어온 경우
 * @param groupBuyId    상세 조건 「공구」
 * @param creatorId     상세 조건 「인플루언서」 — 하위주문의 공구를 연 크리에이터
 * @param userId        소비자 상세의 「최근 주문 · 전체 주문 내역 보기」 — 주문한 소비자(55 계획서 M3-2)
 * @param paymentMethod 상세 조건 「결제수단」 — 주문 결제의 수단
 * @param trackingAlert 배송 이상 탭의 「이상 유형」 셀렉트
 * @param searchType    검색 대상 — null · ALL 이면 통합(주문번호 · 하위주문번호 · 수취인 · 브랜드명 · 송장)
 * @param keyword       검색어
 * @param sort          정렬 — null 이면 결제일시 최신순
 * @param cancelRequested 검토 중 취소 요청이 있는 하위주문만 — 소비자 상세 「취소 요청」 칩 진입(56 C1). 취소 탭의 「검토 중 요청」 쪽만 남긴다
 * @param shipOverdue   발송 기한이 지난 미발송 하위주문만 — 브랜드 할 일 「발송 기한 경과」 진입(1226 AF-30)
 * @param cancelType    취소 종류(68 계획 · AH-21 ②) — 그 경로로 취소된 하위주문만. null 이면 전체
 * @param oneBox        한 칸 검색(AH-21 ①) — 있으면 결제된 주문 전체에서 이것만으로 찾는다. null 이면 쓰지 않는다
 * @param movedGroupIds 「배송 이상」 탭에서 뺄 하위주문 — 처리할 일로 넘어간 것(없으면 빈 집합)
 */
public record AdminOrderSearchCondition(AdminOrderTab tab, FulfillmentStatus status, Long marketId, Long groupBuyId,
                                        Long creatorId, Long userId, PaymentMethod paymentMethod,
                                        TrackingAlert trackingAlert,
                                        AdminOrderSearchType searchType, String keyword, AdminOrderSort sort,
                                        LocalDateTime from, LocalDateTime to, boolean cancelRequested,
                                        boolean shipOverdue, OrderCancelType cancelType, AdminKeywordQuery oneBox,
                                        Set<Long> movedGroupIds) {

    /** 기본 축(탭 · 상태 · 브랜드 · 통합 키워드 · 기간)만 — 요약 · 테스트용. */
    public AdminOrderSearchCondition(AdminOrderTab tab, FulfillmentStatus status, Long marketId, String keyword,
                                     LocalDateTime from, LocalDateTime to) {
        this(tab, status, marketId, null, null, null, null, null, null, keyword, null, from, to, false, false, null, null,
                Set.of());
    }
}
