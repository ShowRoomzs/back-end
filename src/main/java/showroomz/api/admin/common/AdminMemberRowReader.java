package showroomz.api.admin.common;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.common.AdminMemberTodoQueries.Side;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** 브랜드 · 인플루언서 상세의 목록 — 건수 · 금액은 {@link AdminMemberTodoQueries}의 집계와 같은 조건이다. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberRowReader {

    /** 체결 전 — 작성중은 운영팀에 오지 않은 계약이라 뺀다. */
    private static final Set<ContractStatus> PRE_CONTRACT =
            EnumSet.of(ContractStatus.REVIEW_PENDING, ContractStatus.SIGNING, ContractStatus.REVIEW_REJECTED);

    @PersistenceContext
    private EntityManager em;
    private final AdminDuePolicy duePolicy;

    public List<AdminMemberRows.OngoingGroupBuy> ongoingGroupBuys(Side side, Long memberId) {
        return em.createQuery("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator "
                        + "WHERE " + side.of("g") + " = :memberId AND g.status IN :selling ORDER BY g.endAt ASC, g.id ASC", GroupBuy.class)
                .setParameter("memberId", memberId).setParameter("selling", GroupBuyStatus.SELLING).getResultStream()
                .map(g -> new AdminMemberRows.OngoingGroupBuy(g.getId(), g.getContract().getTitle(),
                        side == Side.BRAND ? g.getCreator().getId() : g.getMarket().getId(),
                        side == Side.BRAND ? g.getCreator().getShowroomName() : g.getMarket().getMarketName(),
                        g.getStartAt(), g.getEndAt(), g.getStatus().name(), g.getStatus().getLabel()))
                .toList();
    }

    /** 브랜드의 체결 전 계약 — 최근 것 먼저. */
    public List<AdminMemberRows.PreContract> preContracts(Long marketId) {
        return em.createQuery("SELECT c FROM Contract c LEFT JOIN FETCH c.creator WHERE c.market.id = :marketId "
                        + "AND c.deletedAt IS NULL AND c.status IN :statuses ORDER BY c.reviewRequestedAt DESC, c.id DESC", Contract.class)
                .setParameter("marketId", marketId).setParameter("statuses", PRE_CONTRACT).getResultStream()
                .map(c -> new AdminMemberRows.PreContract(c.getId(), c.getContractNumber(), c.getTitle(),
                        c.getCreator() == null ? null : c.getCreator().getId(),
                        c.getCreator() == null ? null : c.getCreator().getShowroomName(), c.getStatus().name(), c.getStatus().getLabel(),
                        switch (c.getStatus()) {
                            case REVIEW_PENDING -> duePolicy.reviewDueAt(c.getReviewRequestedAt());
                            case SIGNING -> c.getSignatureDeadlineAt();
                            default -> null;
                        }))
                .toList();
    }

    /** 브랜드 몫이 아직 지급되지 않은 정산 — 지급 예정일이 가까운 순, 확정 전은 뒤. */
    public List<AdminMemberRows.UnpaidSettlement> unpaidSettlements(Long marketId) {
        return em.createQuery("SELECT s, p FROM SettlementPayout p, Settlement s JOIN FETCH s.contract JOIN FETCH s.creator "
                        + "WHERE p.settlementId = s.id AND s.market.id = :marketId AND p.payee = :payee AND p.status NOT IN :settled "
                        + "ORDER BY s.payoutDueDate ASC NULLS LAST, s.id ASC", Object[].class)
                .setParameter("marketId", marketId).setParameter("payee", SettlementPayee.BRAND)
                .setParameter("settled", PayoutStatus.SETTLED).getResultStream()
                .map(row -> {
                    Settlement s = (Settlement) row[0];
                    SettlementPayout p = (SettlementPayout) row[1];
                    return new AdminMemberRows.UnpaidSettlement(s.getId(), s.getSettlementNumber(), s.getContract().getTitle(),
                            s.getCreator().getId(), s.getCreator().getShowroomName(), s.getStatus().name(), s.getStatus().getLabel(),
                            p.getStatus().name(), p.getStatus().getLabel(), s.getPayoutDueDate(), p.getAmount());
                })
                .toList();
    }
}
