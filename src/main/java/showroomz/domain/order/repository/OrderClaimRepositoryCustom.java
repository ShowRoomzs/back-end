package showroomz.domain.order.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import showroomz.domain.order.entity.OrderClaim;

public interface OrderClaimRepositoryCustom {

    /** 파트너센터 목록 — 요청 · 하위주문 · 주문 · 주문 항목을 함께 읽는다. */
    Page<OrderClaim> searchForSeller(SellerClaimSearchCondition condition, Pageable pageable);

    /** 같은 조건의 상태별 건수 — 어드민 단계 숫자(68 계획 · AH-28 ④). 0건인 상태는 키가 없다. */
    java.util.Map<showroomz.domain.order.type.ClaimStatus, Long> countByStatus(SellerClaimSearchCondition condition);
}
