package showroomz.domain.contract.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.global.config.properties.ContractProperties;
import showroomz.global.utils.BusinessCalendar;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 원고료(고정 지급)의 지급 시점 도달일과 지급 기한. 계약 목록 · 상세(세 서피스)와 어드민 인플루언서 상세가 같은 판정을 쓴다
 * — 게시물을 올리거나 승인한 날이 아니라 공구가 실제로 열린 때({@code GroupBuy.openedAt})가 「공구 게시물 등록 후」다(1231 AK-130).
 *
 * <p>지급 기한 = 도달일 다음 날부터 N영업일(기본 7) · 23:59. 저장하지 않고 읽을 때 계산한다. 고정 지급비는 브랜드가 직접 보내므로
 * 플랫폼은 지급했는지 알지 못한다(J-6) — 기한만 안내한다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FixedFeeDueReader {

    private static final LocalTime DUE_TIME = LocalTime.of(23, 59, 59);

    private final EntityManager em;
    private final BusinessCalendar businessCalendar;
    private final ContractProperties contractProperties;

    /**
     * 지급 시점이 지난 날과 지급 기한(한국 날짜) — 계약 상세.
     *
     * @param baseDate 지급 시점에 도달한 날
     * @param dueDate  그다음 날부터 N영업일
     */
    public record PaymentDates(LocalDate baseDate, LocalDate dueDate) {

        public static final PaymentDates NONE = new PaymentDates(null, null);
    }

    /** 계약 하나의 지급 날짜 — 원고료가 없거나, 아직 도달하지 않았거나, 계약이 끝나 지급 의무가 없으면 둘 다 null. */
    public PaymentDates datesOf(Contract contract) {
        if (contract.getId() == null || !contract.isObligationAlive()) {
            return PaymentDates.NONE;
        }
        LocalDateTime at = reachedAt(List.of(contract)).get(contract.getId());
        return at == null ? PaymentDates.NONE : new PaymentDates(KstDates.toKstDate(at), dueDate(at));
    }

    private LocalDate dueDate(LocalDateTime reachedAt) {
        return businessCalendar.addBusinessDays(KstDates.toKstDate(reachedAt), contractProperties.getFixedFeePaymentBusinessDays());
    }

    /** [계약 ID → 지급 시점 도달 일시]. 고정 지급비가 없거나 아직 도달하지 않은 계약은 들어 있지 않다. */
    public Map<Long, LocalDateTime> reachedAt(Collection<Contract> contracts) {
        List<Contract> targets = contracts.stream()
                .filter(c -> c.hasFixedFee() && c.getFixedFeeTrigger() != null).toList();
        Map<Long, LocalDateTime> endedAt = pairs("SELECT g.id, g.endedAt FROM GroupBuy g WHERE g.id IN :ids",
                groupBuyIds(targets, FixedFeeTrigger.GROUP_BUY_ENDED));
        Map<Long, LocalDateTime> paidAt = pairs("SELECT s.groupBuy.id, s.paidAt FROM Settlement s WHERE s.groupBuy.id IN :ids",
                groupBuyIds(targets, FixedFeeTrigger.SETTLEMENT_COMPLETED));
        Map<Long, LocalDateTime> openedAt = pairs("SELECT g.id, g.openedAt FROM GroupBuy g WHERE g.id IN :ids",
                groupBuyIds(targets, FixedFeeTrigger.POST_REGISTERED));
        Map<Long, LocalDateTime> reached = new HashMap<>();
        for (Contract contract : targets) {
            LocalDateTime at = switch (contract.getFixedFeeTrigger()) {
                case CONTRACT_SIGNED -> contract.getEstablishedAt();
                case POST_REGISTERED -> openedAt.get(contract.getGroupBuyId());
                case GROUP_BUY_ENDED -> endedAt.get(contract.getGroupBuyId());
                case SETTLEMENT_COMPLETED -> paidAt.get(contract.getGroupBuyId());
            };
            if (at != null) {
                reached.put(contract.getId(), at);
            }
        }
        return reached;
    }

    /** [계약 ID → 지급 기한]. 지급 시점에 도달한 계약만 들어 있다(기한이 지난 것도 포함). */
    public Map<Long, LocalDateTime> dueAt(Collection<Contract> contracts) {
        Map<Long, LocalDateTime> due = new HashMap<>();
        reachedAt(contracts).forEach((contractId, at) -> due.put(contractId, KstDates.at(dueDate(at), DUE_TIME)));
        return due;
    }

    private static List<Long> groupBuyIds(List<Contract> contracts, FixedFeeTrigger trigger) {
        return contracts.stream().filter(c -> c.getFixedFeeTrigger() == trigger)
                .map(Contract::getGroupBuyId).filter(Objects::nonNull).toList();
    }

    private Map<Long, LocalDateTime> pairs(String jpql, List<Long> groupBuyIds) {
        return groupBuyIds.isEmpty() ? new HashMap<>()
                : collect(em.createQuery(jpql, Object[].class).setParameter("ids", groupBuyIds).getResultList());
    }

    private static Map<Long, LocalDateTime> collect(List<Object[]> rows) {
        Map<Long, LocalDateTime> result = new HashMap<>();
        rows.forEach(row -> result.put((Long) row[0], (LocalDateTime) row[1]));
        return result;
    }
}
