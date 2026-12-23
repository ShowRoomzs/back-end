package showroomz.domain.connection.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import showroomz.api.seller.connection.dto.ConnectionCreatorSearchItem;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.user.type.UserStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ConnectionRepository extends JpaRepository<Connection, Long> {

    Optional<Connection> findByTypeAndMarketAndCreator(ConnectionType type, Market market, Creator creator);

    Optional<Connection> findByTypeAndMarket(ConnectionType type, Market market);

    /**
     * 쌍 행을 잠가 읽는다 — 연결 요청 · 수락 · 거절 · 취소 · 마감 · 탈퇴 정리가 모두 이 잠금을 먼저 잡는다(61 설계서 4-4 · 잠금 순서
     * {@code connection → proposal → proposal_send}). 「쌍당 기다리는 요청 1건」을 이 잠금으로 지킨다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Connection c WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.market.id = :marketId AND c.creator.id = :creatorId")
    Optional<Connection> findPairForUpdate(@Param("marketId") Long marketId, @Param("creatorId") Long creatorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Connection c WHERE c.id = :id")
    Optional<Connection> findByIdForUpdate(@Param("id") Long id);

    Optional<Connection> findByTypeAndCreator(ConnectionType type, Creator creator);

    /**
     * 쇼룸 검색(Y-4 · ui-partner-05 B1 · 제안 보내기도 같은 규칙) — 쇼룸명 · 쇼룸 아이디(@handle = {@code showroomAddress})
     * 둘 다 부분 일치로 찾는다. 양쪽 모두 띄어쓰기 · 밑줄(_)을 빼고 소문자로 비교하므로 {@code keyword}도 같은 모양으로
     * 정규화해서 넘긴다({@code SellerConnectionService.normalizeKeyword}). LIKE 대신 LOCATE를 써서 검색어의 %가 와일드카드로
     * 먹지 않는다.
     *
     * <p>순서 = 쇼룸명(또는 아이디)이 검색어와 똑같은 쇼룸 먼저 → 팔로워 많은 순. 개수는 {@code pageable}로 자른다(최대 20명 · 페이지 없음).
     *
     * <p>status는 <b>REQUESTED/CONNECTED일 때만</b> 채워지고 그 외에는 null이다 — REJECTED/DISCONNECTED 이력은
     * 재요청이 허용되므로(requestConnection이 같은 행을 재사용한다) 이력이 없는 상대와 똑같이 보여야 한다.
     * 요청 중이면 보낸 시각(「12.14에 보냈어요」), 연결됨이면 대화방 id([대화방 열기])를 함께 내린다.
     * 탈퇴한 인플루언서는 검색 결과에서 제외한다.
     */
    @Query("SELECT new showroomz.api.seller.connection.dto.ConnectionCreatorSearchItem(" +
           "cr.id, cr.showroomName, cr.showroomAddress, cr.followerCount, cr.user.profileImageUrl, c.status, cr.status, " +
           "c.requestedAt, t.id) " +
           "FROM Creator cr " +
           "LEFT JOIN Connection c ON c.creator = cr AND c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "    AND c.market.id = :marketId " +
           "    AND c.status IN (showroomz.domain.connection.type.ConnectionStatus.REQUESTED, " +
           "                     showroomz.domain.connection.type.ConnectionStatus.CONNECTED) " +
           "LEFT JOIN MessageThread t ON t.connection = c AND t.kind = showroomz.domain.message.type.ThreadKind.CONNECTION " +
           "    AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED " +
           "WHERE (LOCATE(:keyword, LOWER(REPLACE(REPLACE(cr.showroomName, ' ', ''), '_', ''))) > 0 " +
           "    OR LOCATE(:keyword, LOWER(REPLACE(REPLACE(cr.showroomAddress, ' ', ''), '_', ''))) > 0) " +
           "AND cr.user.status <> :withdrawnStatus " +
           "AND cr.status <> showroomz.domain.member.creator.type.CreatorStatus.WITHDRAWN " +
           "ORDER BY CASE WHEN LOWER(REPLACE(REPLACE(cr.showroomName, ' ', ''), '_', '')) = :keyword " +
           "              OR LOWER(REPLACE(REPLACE(cr.showroomAddress, ' ', ''), '_', '')) = :keyword THEN 0 ELSE 1 END, " +
           "         cr.followerCount DESC, cr.id ASC")
    List<ConnectionCreatorSearchItem> searchConnectableCreators(
            @Param("marketId") Long marketId,
            @Param("keyword") String keyword,
            @Param("withdrawnStatus") UserStatus withdrawnStatus,
            Pageable pageable);

    /**
     * §14-3 요청함 목록 — 브랜드 정보까지 한 번에 가져온다(N+1 방지).
     * statuses로 미처리(REQUESTED)만 또는 요청·수락·거절 전체를 걸러낸다.
     * keyword는 좌측 목록 상단의 "브랜드명 검색" 입력으로, 연결됨 탭과 동일하게 브랜드명 부분 일치다.
     */
    @Query("SELECT c FROM Connection c JOIN FETCH c.market m " +
           "WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.creator = :creator " +
           "AND c.status IN :statuses " +
           "AND (:keyword IS NULL OR :keyword = '' OR m.marketName LIKE CONCAT('%', :keyword, '%')) " +
           "ORDER BY c.requestedAt DESC")
    Page<Connection> findRequestsByCreator(@Param("creator") Creator creator,
                                            @Param("statuses") Collection<ConnectionStatus> statuses,
                                            @Param("keyword") String keyword,
                                            Pageable pageable);

    long countByTypeAndCreatorAndStatus(ConnectionType type, Creator creator, ConnectionStatus status);

    /**
     * 진행 중 공구를 보유한 쇼룸 판별 — 아바타 로즈 링(C1·C2·C4·C14 · 공구 게시물 설계 4-5).
     *
     * <p>정의는 C4 고정 섹션과 <b>같다</b> — 이 쇼룸이 올린 공구 게시물이 게시중이고 그 공구가 판매 상태이며 종료 시각 전이다.
     * 예전에는 브랜드 연결 + {@code product.group_buy_status}로 추정해, 같은 브랜드에 연결된 다른 쇼룸의 링까지 켜고 숨긴
     * 게시물도 진행 중으로 봤다. 링이 켜졌는데 C4에 고정 섹션이 없는 어긋남을 막으려 교체했다. 마감 3일 동안의 게시물은
     * 링을 켜지 않는다. 호출처가 5곳이라 시그니처는 유지한다.
     */
    default List<Long> findCreatorIdsWithOngoingGroupBuy(Collection<Long> creatorIds) {
        return findCreatorIdsWithOngoingGroupBuyPost(creatorIds, LocalDateTime.now());
    }

    @Query("SELECT DISTINCT p.creator.id FROM GroupBuyPost gp JOIN gp.post p JOIN gp.groupBuy g " +
           "WHERE p.creator.id IN :creatorIds " +
           "AND p.status = showroomz.domain.post.type.PostStatus.PUBLISHED " +
           "AND g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, " +
           "                 showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) " +
           "AND g.endAt > :now")
    List<Long> findCreatorIdsWithOngoingGroupBuyPost(@Param("creatorIds") Collection<Long> creatorIds,
                                                    @Param("now") LocalDateTime now);

    /**
     * 계약 작성 폼의 「계약 상대」 드롭다운(§25-5-1) — 연결됨 상대 <b>전량</b>이 한 번에 필요하다.
     * 페이징·필터가 붙은 목록 API와 쓰임이 달라 별도로 둔다(설계서 4-1).
     */
    @Query("SELECT c FROM Connection c JOIN FETCH c.creator cr " +
           "WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.market.id = :marketId " +
           "AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED " +
           "ORDER BY cr.showroomName ASC")
    List<Connection> findConnectedPairsByMarketId(@Param("marketId") Long marketId);

    /** 계약 상대 재확인 — FE 드롭다운이 보장하는 것도 서버가 다시 본다(설계서 2-2). */
    @Query("SELECT c FROM Connection c " +
           "WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.market.id = :marketId AND c.creator.id = :creatorId " +
           "AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED")
    Optional<Connection> findConnectedPair(@Param("marketId") Long marketId, @Param("creatorId") Long creatorId);

    // ------------------------------------------------------------------ 어드민 브랜드 상세(52 설계서 2-4)

    @Query("SELECT COUNT(c) FROM Connection c WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.market.id = :marketId AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED")
    long countConnectedPairsByMarket(@Param("marketId") Long marketId);

    /** 어드민 브랜드 목록 「연결 인플루언서」 — 상세 운영 현황과 같은 기준(연결중 PAIR · D13-3). [marketId, count]. */
    @Query("SELECT c.market.id, COUNT(c) FROM Connection c WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR "
            + "AND c.market.id IN :marketIds AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED "
            + "GROUP BY c.market.id")
    List<Object[]> countConnectedPairsByMarketIn(@Param("marketIds") java.util.Collection<Long> marketIds);

    /** 어드민 인플루언서 목록 「연결 브랜드」 — 상세 운영 현황과 같은 기준(연결중 PAIR · D13-3). [creatorId, count]. */
    @Query("SELECT c.creator.id, COUNT(c) FROM Connection c WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR "
            + "AND c.creator.id IN :creatorIds AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED "
            + "GROUP BY c.creator.id")
    List<Object[]> countConnectedPairsByCreatorIn(@Param("creatorIds") java.util.Collection<Long> creatorIds);

    /**
     * 연결 인플루언서 카드 — 연결중 먼저(최근 연결순) → 연결 종료(최근 종료순). 요청중 · 거절은 연결이 성립한 적이 없어 내리지 않는다.
     */
    @Query(value = "SELECT c FROM Connection c JOIN FETCH c.creator cr " +
           "WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR AND c.market.id = :marketId " +
           "AND c.status IN (showroomz.domain.connection.type.ConnectionStatus.CONNECTED, " +
           "                 showroomz.domain.connection.type.ConnectionStatus.DISCONNECTED) " +
           "ORDER BY CASE WHEN c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED THEN 0 ELSE 1 END, " +
           "COALESCE(c.disconnectedAt, c.respondedAt) DESC, c.id DESC",
           countQuery = "SELECT COUNT(c) FROM Connection c " +
           "WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR AND c.market.id = :marketId " +
           "AND c.status IN (showroomz.domain.connection.type.ConnectionStatus.CONNECTED, " +
           "                 showroomz.domain.connection.type.ConnectionStatus.DISCONNECTED)")
    Page<Connection> findPairsForAdminByMarket(@Param("marketId") Long marketId, Pageable pageable);

    /** 파트너 홈 첫 공구 가이드 H3a 「○○와 연결되었습니다」(1017 설계서 4-1) — 가장 최근에 연결된 쇼룸부터. */
    @Query("SELECT c FROM Connection c JOIN FETCH c.creator WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.market.id = :marketId AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED " +
           "ORDER BY c.respondedAt DESC, c.id DESC")
    List<Connection> findLatestConnectedPairsByMarket(@Param("marketId") Long marketId, Pageable pageable);

    /** 스튜디오 시작 가이드(1017 설계서 5-1 guide) — 브랜드 연결 요청을 한 번이라도 받았는가(상태 무관). 첫 요청이 오면 가이드가 사라진다. */
    @Query("SELECT COUNT(c) > 0 FROM Connection c WHERE c.type = showroomz.domain.connection.type.ConnectionType.PAIR " +
           "AND c.creator.id = :creatorId")
    boolean existsPairForCreator(@Param("creatorId") Long creatorId);
}
