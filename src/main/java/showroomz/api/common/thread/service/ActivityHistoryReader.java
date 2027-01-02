package showroomz.api.common.thread.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.thread.dto.ActivityHistoryResponse;
import showroomz.api.common.thread.dto.ActivityHistoryResponse.Entry;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.type.AdjustmentStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 연결된 상대의 활동 이력(1220 Y-5) — 파트너센터 · 스튜디오가 같은 셈을 쓴다. 스레드의 소유 검사는 부르는 쪽이 끝낸 뒤다.
 * 약관이 「연결된」 상대에게만 공개한다고 정해, 연결이 끊긴 뒤에는 내리지 않는다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ActivityHistoryReader {

    private final EntityManager em;
    private final ConnectionRepository connectionRepository;

    /** 파트너센터 — 상대 인플루언서의 이력. */
    public ActivityHistoryResponse ofCreator(MessageThread thread) {
        Creator creator = thread.getConnection().getCreator();
        Connection connection = requireConnected(thread, thread.getConnection().getMarket(), creator);
        return history(null, connection, creator.getInstagramUrl(), "creator", creator.getId());
    }

    /** 쇼룸 스튜디오 — 상대 브랜드의 이력 + 입점 시각. */
    public ActivityHistoryResponse ofBrand(MessageThread thread) {
        Market market = thread.getConnection().getMarket();
        Connection connection = requireConnected(thread, market, thread.getConnection().getCreator());
        Seller seller = market.getSeller();
        LocalDateTime joinedAt = seller == null ? null
                : seller.getProcessedAt() != null ? seller.getProcessedAt() : seller.getCreatedAt();
        return history(joinedAt, connection, null, "market", market.getId());
    }

    /** @return 연결된 쌍 */
    private Connection requireConnected(MessageThread thread, Market market, Creator creator) {
        if (market == null || creator == null) {
            // 운영팀 채널에는 상대가 없다.
            throw new BusinessException(ErrorCode.THREAD_NOT_FOUND);
        }
        Connection connection = thread.getConnection().getType() == ConnectionType.PAIR ? thread.getConnection()
                : connectionRepository.findByTypeAndMarketAndCreator(ConnectionType.PAIR, market, creator).orElse(null);
        if (connection == null || connection.getStatus() != ConnectionStatus.CONNECTED) {
            throw new BusinessException(ErrorCode.THREAD_ACCESS_DENIED);
        }
        return connection;
    }

    /** @param party 상대가 어느 쪽인가 — {@code market} · {@code creator} */
    private ActivityHistoryResponse history(LocalDateTime joinedAt, Connection connection, String instagramUrl,
                                            String party, Long partyId) {
        return new ActivityHistoryResponse(joinedAt, connection.getRespondedAt(), instagramUrl, adjustments(party, partyId),
                counted("SELECT COUNT(i), MAX(i.openedAt) FROM GroupBuyIssue i WHERE i.groupBuy." + party + ".id = :id", partyId),
                counted("SELECT COUNT(g), MAX(g.endedAt) FROM GroupBuy g WHERE g." + party + ".id = :id "
                        + "AND g.closeType = showroomz.domain.groupbuy.type.GroupBuyCloseType.SUSPENDED", partyId));
    }

    private Entry adjustments(String party, Long partyId) {
        Entry counted = counted("SELECT COUNT(a), MAX(a.openedAt) FROM SettlementAdjustment a WHERE a." + party + "Id = :id",
                partyId);
        if (counted.count() == 0) {
            return counted;
        }
        List<SettlementAdjustment> latest = em.createQuery("SELECT a FROM SettlementAdjustment a WHERE a." + party
                        + "Id = :id ORDER BY a.openedAt DESC, a.id DESC", SettlementAdjustment.class)
                .setParameter("id", partyId).setMaxResults(1).getResultList();
        return new Entry(counted.count(), counted.latestAt(),
                latest.isEmpty() ? null : resultLabel(latest.get(0).getStatus()));
    }

    private Entry counted(String query, Long partyId) {
        Object[] row = em.createQuery(query, Object[].class).setParameter("id", partyId).getSingleResult();
        return new Entry((Long) row[0], (LocalDateTime) row[1], null);
    }

    /** 금액이 바뀌었는지는 상대의 사정이라 라벨에 넣지 않는다({@link AdjustmentStatus#getLabel} 은 금액 결과를 말한다). */
    static String resultLabel(AdjustmentStatus status) {
        return switch (status) {
            case OPEN -> "협의 중";
            case AGREED -> "합의 완료";
            case EXPIRED -> "기한 만료";
            case WITHDRAWN -> "요청 철회";
        };
    }
}
