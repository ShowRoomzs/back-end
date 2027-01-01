package showroomz.domain.settlement.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.SettlementAdminSort;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementStatus;

import java.time.LocalDate;
import java.util.Collection;

/** 정산 목록(QueryDSL) — 서피스별 축(마켓 · 인플루언서 · 어드민 전체)의 상태 · 키워드 · 정렬 · 페이징. */
public interface SettlementRepositoryCustom {

    /** 파트너 13 — 내 마켓의 정산. 키워드 = 공구명 · 인플루언서 쇼룸명. */
    Page<Settlement> searchForMarket(Long marketId, Collection<SettlementStatus> statuses, String keyword,
                                     SettlementPartySort sort, Pageable pageable);

    /** 스튜디오 12 — 내 정산. 키워드 = 공구명 · 브랜드명. */
    Page<Settlement> searchForCreator(Long creatorId, Collection<SettlementStatus> statuses, String keyword,
                                      SettlementPartySort sort, Pageable pageable);

    /**
     * 어드민 07a — 전체 정산. 키워드가 {@code STL-}로 시작하면 정산번호 전방 일치, 아니면 공구명 · 브랜드명 · 쇼룸명(7-1).
     */
    Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword, SettlementAdminSort sort,
                                    Pageable pageable);

    /** {@link #searchForAdmin} + 브랜드(마켓) — 브랜드 상세에서 들어온 진입(58 계획 5-31). marketId 가 null 이면 전체. */
    Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId,
                                    SettlementAdminSort sort, Pageable pageable);

    /** {@link #searchForAdmin} + 브랜드(마켓) · 인플루언서 — 인플루언서 상세에서 들어온 진입. 둘 다 null 이면 전체. */
    Page<Settlement> searchForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId, Long creatorId,
                                    SettlementAdminSort sort, Pageable pageable);

    /**
     * 어드민 「현금영수증 미제출」 탭(1222 S-4 ⑦) — 기한이 지나도록 한 번도 올리지 않은 현금영수증. 오래 지난 순(기한 이른순). 검색 · 브랜드 ·
     * 인플루언서 조건은 {@link #searchForAdmin}과 같다. 조건은 {@code SettlementTaxDocument#isSubmitOverdue}와 같다.
     */
    Page<OverdueCashReceipt> searchOverdueCashReceipts(LocalDate today, String keyword, Long marketId, Long creatorId,
                                                       Pageable pageable);

    /** 어드민 「지급할 정산」(68 계획 · AI-24 ②) — 한쪽이라도 지급하지 않은 정산. marketId 가 null 이면 전체. */
    java.util.List<Settlement> findUnpaidForAdmin(Long marketId);

    /** 채널 정보의 「진행 중」 정산(68 계획 AJ-55) — 위와 같은 조건을 회원 하나로 좁힌다. 둘 중 하나는 null 이다. */
    java.util.List<Settlement> findUnpaidOf(Long marketId, Long creatorId);

    /** 어드민 「지급 내역」(68 계획 · AI-24 ③) — 양쪽을 모두 지급한 정산, 최근에 지급한 순. {@code [from, to)} · 조건은 null 이면 전체. */
    Page<Settlement> searchPaid(java.time.LocalDateTime from, java.time.LocalDateTime to, Long marketId, Long creatorId,
                                Pageable pageable);

    /** {@link #searchPaid}와 같은 조건의 금액 합. */
    SettlementTotals totalsOfPaid(java.time.LocalDateTime from, java.time.LocalDateTime to, Long marketId, Long creatorId);

    /**
     * 어드민 정산 한 칸 검색(68 계획 · AI-24 ④) — 정산번호 · 공구 · 브랜드 · 쇼룸 · 주문번호 · 차감번호를 전체 기간에서 찾는다. 두 글자보다
     * 짧으면 0건이다.
     */
    Page<Settlement> searchByKeyword(showroomz.domain.common.AdminKeywordQuery query, Pageable pageable);

    /** 어드민 07a 합계 행 · 툴바 — {@link #searchForAdmin}과 같은 조건의 금액 합. */
    SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword);

    SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId);

    SettlementTotals totalsForAdmin(Collection<SettlementStatus> statuses, String keyword, Long marketId, Long creatorId);
}
