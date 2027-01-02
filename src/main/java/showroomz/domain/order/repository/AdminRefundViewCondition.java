package showroomz.domain.order.repository;

import showroomz.domain.common.AdminKeywordQuery;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.RefundTaskStatus;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 환불 관리 묶음 조회 조건(68 계획 · AH-30).
 *
 * @param statuses      묶음의 상태
 * @param processedFrom 처리한 날 시작 — 완료 · 거절에만 건다(아직 처리하지 않은 건은 기간과 상관없이 보인다). null 이면 하한 없음
 * @param processedTo   처리한 날 끝 — null 이면 상한 없음
 * @param sources       사유 묶음 — null 이면 전체
 * @param marketId      브랜드 — null 이면 전체
 * @param userId        주문한 소비자 — null 이면 전체
 * @param oneBox        한 칸 검색 — 있으면 상태 말고 나머지 조건을 모두 무시한다
 * @param amountDesc    금액 많은 순 — 아니면 할 일이 먼저, 그다음 최근 처리 순
 */
public record AdminRefundViewCondition(Set<RefundTaskStatus> statuses, LocalDateTime processedFrom, LocalDateTime processedTo,
                                       Set<RefundTaskSource> sources, Long marketId, Long userId, AdminKeywordQuery oneBox,
                                       boolean amountDesc) {
}
