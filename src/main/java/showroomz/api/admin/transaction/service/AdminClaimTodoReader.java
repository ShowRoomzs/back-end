package showroomz.api.admin.transaction.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.metrics.repository.AdminOperationsQueryRepository;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.service.BusinessDayCalculator;
import showroomz.global.config.properties.OrderProperties;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 반품·교환 「처리할 일」(68 계획 3-9 · AH-28 ①) — 운영자만 할 수 있는 세 가지. 목록 · 왼쪽 메뉴 숫자 · 홈 할 일이 모두 이 리더 하나를 쓴다.
 * 한 건은 한 줄이다 — 탈퇴한 브랜드의 교환 검수가 무응답이기도 하면 「탈퇴 브랜드 검수」로만 센다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminClaimTodoReader {

    /** 돌려받은 날 + 2영업일 — 검수 기한이 발급되지 않은 옛 건에만 쓴다. */
    private static final int INSPECT_BUSINESS_DAYS = 2;

    public enum Kind {
        /** 반려 이의 — 소비자가 이의를 낸 날 + 3영업일. */
        REJECT_DISPUTE("반려 이의"),
        /** 배송비 이의(사유 번복 · AH-4) — 기한은 반려 이의와 같다. */
        FREIGHT_DISPUTE("배송비 이의"),
        /** 교환 검수 무응답 — 자동 알림 3회 뒤. */
        EXCHANGE_UNANSWERED("교환 검수 무응답"),
        /** 탈퇴 브랜드 검수 — 돌려받은 날 + 2영업일. */
        WITHDRAWN_INSPECTION("탈퇴 브랜드 검수");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean isDispute() {
            return this == REJECT_DISPUTE || this == FREIGHT_DISPUTE;
        }
    }

    public record Row(Kind kind, OrderClaim claim, LocalDateTime dueAt) {
    }

    private final AdminOperationsQueryRepository opsRepository;
    private final OrderClaimRepository claimRepository;
    private final BusinessDayCalculator businessDayCalculator;
    private final AdminDuePolicy duePolicy;
    private final OrderProperties orderProperties;

    /** 기한이 가까운 순 — 많이 지난 것이 먼저다. */
    public List<Row> read(LocalDateTime now) {
        Pageable cap = PageRequest.of(0, Math.max(1, orderProperties.getException().getFetchLimit()));
        List<Row> rows = new ArrayList<>();
        for (OrderClaim claim : opsRepository.findOpenDisputes()) {
            // 반려된 건의 이의는 반려 이의, 반려가 없는 이의는 사유 번복(배송비)뿐이다.
            rows.add(new Row(claim.getRejectedAt() != null ? Kind.REJECT_DISPUTE : Kind.FREIGHT_DISPUTE, claim,
                    duePolicy.reviewDueAt(claim.getDisputedAt())));
        }
        Set<Long> withdrawn = new HashSet<>();
        for (OrderClaim claim : claimRepository.findInspectionsOfWithdrawnBrands(cap)) {
            withdrawn.add(claim.getId());
            rows.add(new Row(Kind.WITHDRAWN_INSPECTION, claim, claim.getInspectDueAt() != null ? claim.getInspectDueAt()
                    : businessDayCalculator.dueAt(claim.getStageEnteredAt(), INSPECT_BUSINESS_DAYS)));
        }
        claimRepository.findExchangeInspectionsUnanswered(now, orderProperties.getActOnBehalfNoticeThreshold(), cap).stream()
                .filter(claim -> !withdrawn.contains(claim.getId()))
                .forEach(claim -> rows.add(new Row(Kind.EXCHANGE_UNANSWERED, claim, claim.getInspectDueAt())));
        rows.sort(Comparator.comparing(Row::dueAt).thenComparing(row -> row.claim().getId()));
        return rows;
    }
}
