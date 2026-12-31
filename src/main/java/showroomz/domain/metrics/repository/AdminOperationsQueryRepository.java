package showroomz.domain.metrics.repository;

import showroomz.domain.contract.entity.Contract;
import showroomz.domain.order.entity.OrderClaim;
import java.util.HashMap;
import java.util.Map;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyAdminSuspension;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.entity.SettlementPayout;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 어드민 홈(1017 설계서 6절) · 운영 지표(7절)가 읽는 운영 큐 조회 — 큐별 <b>건수</b>는 각 모듈 요약이 이미 세므로 여기 두지 않는다.
 * 여기는 홈에만 필요한 것 — 건별 행(실패 · 기한 초과 · 집행 대기 · 기한 임박), 큐의 가장 오래된 진입 시각, 처리 시각 열 합,
 * 오늘 일정, 오늘 지표 — 만 모은다. 테이블이 모듈마다 흩어져 있어 JPQL 을 한 곳에 둔다.
 */
@Repository
public class AdminOperationsQueryRepository {

    @PersistenceContext
    private EntityManager em;

    // ------------------------------------------------------------------ 건별 행

    /** 환불 실패 — 실패가 오래된 순(실패 시각이 없던 이전 행은 수정 시각). */
    public List<OrderRefundTask> findFailedRefunds(int limit) {
        return em.createQuery("SELECT t FROM OrderRefundTask t JOIN FETCH t.order "
                        + "WHERE t.status = showroomz.domain.order.type.RefundTaskStatus.FAILED "
                        + "ORDER BY COALESCE(t.failedAt, t.modifiedAt) ASC, t.id ASC", OrderRefundTask.class)
                .setMaxResults(limit).getResultList();
    }

    /** 사유 환불 집행 대기 — 운영자 편입 · 집행 전(어드민 환불 탭 PENDING 과 같은 조건). */
    public List<OrderRefundTask> findOperatorPendingRefunds(showroomz.domain.order.type.RefundMethod method, int limit) {
        // 수단으로 나눈다 — 계좌 송금(1021 설계서 4-5)은 집행이 아니라 「송금 대기」 큐다.
        return em.createQuery("SELECT t FROM OrderRefundTask t JOIN FETCH t.order "
                        + "WHERE t.origin = showroomz.domain.order.type.RefundTaskOrigin.OPERATOR "
                        + "AND t.method = :method "
                        + "AND t.status IN (showroomz.domain.order.type.RefundTaskStatus.PENDING, "
                        + "    showroomz.domain.order.type.RefundTaskStatus.EXECUTING) "
                        + "ORDER BY t.createdAt ASC, t.id ASC", OrderRefundTask.class)
                .setParameter("method", method)
                .setMaxResults(limit).getResultList();
    }

    /** 지급 실패 정산 — 실패가 오래된 순. [정산, 가장 이른 실패 시각]. */
    public List<Object[]> findPayoutFailedSettlements(int limit) {
        return em.createQuery("SELECT s, (SELECT MIN(p.failedAt) FROM SettlementPayout p WHERE p.settlementId = s.id "
                        + "    AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED) "
                        + "FROM Settlement s JOIN FETCH s.contract "
                        + "WHERE s.status = showroomz.domain.settlement.type.SettlementStatus.PAYOUT_FAILED "
                        + "ORDER BY s.id ASC", Object[].class)
                .setMaxResults(limit).getResultList();
    }

    /** 지급 실패 행 보조줄(56 E2) — 정산들의 실패 지급 행 · 실패가 오래된 순. */
    public List<SettlementPayout> findFailedPayouts(Collection<Long> settlementIds) {
        if (settlementIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("SELECT p FROM SettlementPayout p WHERE p.settlementId IN :ids "
                        + "AND p.status = showroomz.domain.settlement.type.PayoutStatus.FAILED "
                        + "ORDER BY p.failedAt ASC, p.id ASC", SettlementPayout.class)
                .setParameter("ids", settlementIds).getResultList();
    }

    /** 답변할 1:1 문의(처리할 반려 이의 제외 · {@code OneToOneInquiryRepository.countWaitingWithoutOpenDispute}와 같은 조건) — 접수순. */
    public List<OneToOneInquiry> findWaitingInquiries() {
        return em.createQuery("SELECT i FROM OneToOneInquiry i "
                        + "WHERE i.status = showroomz.domain.inquiry.type.InquiryStatus.WAITING "
                        + "AND NOT EXISTS (SELECT 1 FROM OrderClaim c WHERE c.disputeInquiryId = i.id "
                        + "    AND c.status = showroomz.domain.order.type.ClaimStatus.REJECT_HOLD) "
                        + "ORDER BY i.createdAt ASC, i.id ASC", OneToOneInquiry.class)
                .getResultList();
    }

    /** 변경 요청 대기 — [요청 id, 접수번호, 요청 시각, 브랜드명, 쇼룸명]. 브랜드 요청이면 브랜드명이 있다. */
    public List<Object[]> findPendingChangeRequests() {
        return em.createQuery("SELECT r.id, r.requestCode, r.requestedAt, m.marketName, c.showroomName "
                        + "FROM ChangeRequest r LEFT JOIN r.market m LEFT JOIN r.creator c "
                        + "WHERE r.status = showroomz.domain.changerequest.type.ChangeRequestStatus.PENDING "
                        + "ORDER BY r.requestedAt ASC, r.id ASC", Object[].class)
                .getResultList();
    }

    /** 브랜드 탈퇴 승인 대기 — [브랜드 id, 브랜드명, 신청 시각]. */
    public List<Object[]> findPendingBrandWithdrawals() {
        return em.createQuery("SELECT m.id, m.marketName, w.requestedAt FROM BrandWithdrawalRequest w, Market m "
                        + "WHERE m.id = w.marketId AND w.status = showroomz.domain.member.common.type.MemberWithdrawalStatus.PENDING "
                        + "ORDER BY w.requestedAt ASC, w.id ASC", Object[].class)
                .getResultList();
    }

    /** 인플루언서 탈퇴 승인 대기 — [인플루언서 id, 쇼룸명, 신청 시각]. */
    public List<Object[]> findPendingCreatorWithdrawals() {
        return em.createQuery("SELECT c.id, c.showroomName, w.requestedAt FROM CreatorWithdrawalRequest w, Creator c "
                        + "WHERE c.id = w.creatorId AND w.status = showroomz.domain.member.common.type.MemberWithdrawalStatus.PENDING "
                        + "ORDER BY w.requestedAt ASC, w.id ASC", Object[].class)
                .getResultList();
    }

    /** 반려 이의 — 연결 문의가 답변 대기인 반려 보류 클레임({@code OrderClaimRepository.countOpenDisputes}와 같은 조건). */
    public List<OrderClaim> findOpenDisputes() {
        return em.createQuery("SELECT c FROM OrderClaim c, OneToOneInquiry i WHERE i.id = c.disputeInquiryId "
                        + "AND c.status = showroomz.domain.order.type.ClaimStatus.REJECT_HOLD "
                        + "AND i.status = showroomz.domain.inquiry.type.InquiryStatus.WAITING "
                        + "ORDER BY c.disputedAt ASC, c.id ASC", OrderClaim.class)
                .getResultList();
    }

    /** 공구 중단 · 조기 마감 요청 대기 — [공구 id, 공구명, 요청 시각, 브랜드명, 쇼룸명]. */
    public List<Object[]> findPendingGroupBuyChangeRequests(showroomz.domain.groupbuy.type.ChangeRequestType type) {
        return em.createQuery("SELECT g.id, c.title, r.requestedAt, m.marketName, cr.showroomName "
                        + "FROM GroupBuyChangeRequest r JOIN r.groupBuy g JOIN g.contract c JOIN g.market m JOIN g.creator cr "
                        + "WHERE r.requestType = :type "
                        + "AND r.status = showroomz.domain.groupbuy.type.ChangeRequestStatus.PENDING "
                        + "ORDER BY r.requestedAt ASC, r.id ASC", Object[].class)
                .setParameter("type", type).getResultList();
    }

    /** 노출 중지 뒤 고친 공구 게시물({@code AdminGroupBuyQueuePredicate.postFixReview}와 같은 조건) — [공구 id, 공구명, 고친 시각, 브랜드명, 쇼룸명]. */
    public List<Object[]> findHiddenPostFixes() {
        return em.createQuery("SELECT g.id, c.title, COALESCE(gp.lastEditedAt, gp.hiddenAt), m.marketName, cr.showroomName "
                        + "FROM GroupBuyPost gp JOIN gp.groupBuy g JOIN g.contract c JOIN g.market m JOIN g.creator cr "
                        + "WHERE g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.READY, "
                        + "    showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, "
                        + "    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) "
                        + "AND gp.hiddenAt IS NOT NULL AND (gp.unhiddenAt IS NULL OR gp.unhiddenAt < gp.hiddenAt) "
                        + "AND EXISTS (SELECT 1 FROM GroupBuyPostRevision r WHERE r.groupBuyPost = gp "
                        + "    AND r.revisionNo > COALESCE(gp.hiddenRevisionNo, 0)) "
                        + "ORDER BY gp.lastEditedAt ASC, g.id ASC", Object[].class)
                .getResultList();
    }

    /** 상품 문의 삭제 요청 — [문의 id, 상품명, 요청 시각]. */
    public List<Object[]> findProductInquiryDeleteRequests() {
        return em.createQuery("SELECT i.id, p.name, i.deleteRequestedAt FROM ProductInquiry i JOIN i.product p "
                        + "WHERE i.exposureStatus = showroomz.domain.inquiry.type.InquiryExposureStatus.DELETE_REQUESTED "
                        + "ORDER BY i.deleteRequestedAt ASC, i.id ASC", Object[].class)
                .getResultList();
    }

    /** 상품 재검토 대기 — [상품 id, 상품명, 브랜드명, 브랜드가 마지막으로 고친 시각]. 삭제된 상품은 뺀다. */
    public List<Object[]> findProductReviews() {
        return em.createQuery("SELECT p.productId, p.name, m.marketName, p.brandEditedAt FROM Product p LEFT JOIN p.market m "
                        + "WHERE p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.PENDING_REVIEW "
                        + "AND p.deletedAt IS NULL ORDER BY p.brandEditedAt ASC, p.productId ASC", Object[].class)
                .getResultList();
    }

    /** 게시물 → 쇼룸명. */
    public Map<Long, String> findPostShowroomNames(Collection<Long> postIds) {
        if (postIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (Object[] row : em.createQuery("SELECT p.id, c.showroomName FROM Post p JOIN p.creator c WHERE p.id IN :ids", Object[].class)
                .setParameter("ids", postIds).getResultList()) {
            names.put((Long) row[0], (String) row[1]);
        }
        return names;
    }

    /** 오픈 승인 대기(어드민 공구 OPEN_REVIEW 큐와 같은 조건) — [공구 id, 공구명, 제출 시각, 브랜드명, 쇼룸명]. */
    public List<Object[]> findOpenReviews() {
        return em.createQuery("SELECT g.id, c.title, gp.submittedAt, m.marketName, cr.showroomName "
                        + "FROM GroupBuyPost gp JOIN gp.groupBuy g JOIN g.contract c JOIN g.market m JOIN g.creator cr "
                        + "WHERE g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.PREPARING "
                        + "AND gp.reviewStatus = showroomz.domain.groupbuy.type.GroupBuyPostReviewStatus.PENDING "
                        + "ORDER BY gp.submittedAt ASC, g.id ASC", Object[].class)
                .getResultList();
    }

    /**
     * 브랜드 입점 신청 대기 — [신청 id, 브랜드명, 신청 시각, 사업자등록증 · 통신판매업 신고증 · 통장 사본 URL]. 어드민 입점 심사 목록과 같은
     * 범위(판매자 역할).
     */
    public List<Object[]> findPendingSellerApplications() {
        return em.createQuery("SELECT a.id, a.marketName, a.createdAt, a.businessLicenseImageUrl, a.mailOrderRegImageUrl, "
                        + "a.bankbookImageUrl FROM SellerApplication a JOIN a.seller s "
                        + "WHERE a.status = showroomz.api.seller.auth.type.SellerStatus.PENDING "
                        + "AND s.roleType = showroomz.api.app.auth.entity.RoleType.SELLER "
                        + "ORDER BY a.createdAt ASC, a.id ASC", Object[].class)
                .getResultList();
    }

    /** 인플루언서 입점 신청 대기 — [신청 id, 계정, 신청 시각]. */
    public List<Object[]> findPendingCreatorApplications() {
        return em.createQuery("SELECT a.id, a.accountId, a.createdAt FROM CreatorApplication a "
                        + "WHERE a.status = showroomz.domain.member.creator.type.CreatorApplicationStatus.PENDING "
                        + "ORDER BY a.createdAt ASC, a.id ASC", Object[].class)
                .getResultList();
    }

    // ------------------------------------------------------------------ 큐의 가장 오래된 진입 시각

    public LocalDateTime oldestUnrecoverableClawback() {
        // 브랜드 측 「청구 전」만 할 일이다 — 인플루언서에게는 청구하지 않는다(68 계획 · AI-5). 「입금 대기」 14일 지남은 그 청구 시각부터.
        return em.createQuery("SELECT MIN(CASE WHEN c.status = showroomz.domain.settlement.type.ClawbackStatus.CLAIMED "
                        + "THEN c.claimedAt ELSE c.unrecoverableAt END) FROM SettlementClawback c "
                        + "WHERE c.side = showroomz.domain.settlement.type.ClawbackSide.BRAND AND (c.status = "
                        + "showroomz.domain.settlement.type.ClawbackStatus.UNRECOVERABLE OR (c.status = "
                        + "showroomz.domain.settlement.type.ClawbackStatus.CLAIMED AND c.claimedAt < :recheckBefore))",
                        LocalDateTime.class)
                .setParameter("recheckBefore", LocalDateTime.now().minusDays(14)).getSingleResult();
    }

    /**
     * 공구 소명 검토(56 E1) — 소명을 냈으면 제출 시각, 안 냈으면 소명 기한(지난 순간 큐에 든다). 조건은
     * {@code AdminGroupBuyQueuePredicate.appealReview}와 같다(통지 중 ∧ (제출됨 ∨ 기한 경과)).
     */
    public LocalDateTime oldestAppealReview(LocalDateTime now) {
        return em.createQuery("SELECT MIN(COALESCE(s.appealSubmittedAt, s.appealDeadlineAt)) FROM GroupBuyAdminSuspension s "
                        + "WHERE s.status = showroomz.domain.groupbuy.type.AdminSuspensionStatus.NOTICED "
                        + "AND (s.appealSubmittedAt IS NOT NULL OR s.appealDeadlineAt < :now)", LocalDateTime.class)
                .setParameter("now", now).getSingleResult();
    }

    // ------------------------------------------------------------------ 회원 수(사이드바)

    /** 인플루언서 회원 — 탈퇴 제외. */
    public long countCreatorMembers() {
        return em.createQuery("SELECT COUNT(c) FROM Creator c "
                + "WHERE c.status <> showroomz.domain.member.creator.type.CreatorStatus.WITHDRAWN", Long.class)
                .getSingleResult();
    }

    /** 소비자 회원 — 탈퇴 제외. */
    public long countUserMembers() {
        return em.createQuery("SELECT COUNT(u) FROM Users u WHERE u.roleType = showroomz.api.app.auth.entity.RoleType.USER "
                + "AND u.status <> showroomz.domain.member.user.type.UserStatus.WITHDRAWN", Long.class)
                .getSingleResult();
    }

    // ------------------------------------------------------------------ 처리 시각 열 합(오늘 처리 완료 · 운영 지표)

    /**
     * 기간 중 운영자가 처리한 건수 — 처리 시각 열이 있는 큐만(입점 심사 · 변경 요청 · 탈퇴 · 세금계산서 대조 · 발행 · 1:1 문의 ·
     * 신고 · 소명 · 오픈 승인 · 중단 · 조기 마감 요청) + 환불 집행 + 재지급. 배송 예외 · 차감 미회수는 처리 시각이 없어 빠진다.
     */
    public long countProcessed(LocalDateTime from, LocalDateTime to) {
        long sum = 0;
        for (String[] source : PROCESSED_SOURCES) {
            sum += em.createQuery("SELECT COUNT(x) FROM " + source[0] + " x WHERE " + where(source), Long.class)
                    .setParameter("from", from).setParameter("to", to).getSingleResult();
        }
        return sum;
    }

    /** 처리 시각 목록 — 운영 지표 「일별 처리 완료」 차트 버킷용({@link #countProcessed}와 같은 원천). */
    public List<LocalDateTime> processedTimes(LocalDateTime from, LocalDateTime to) {
        List<LocalDateTime> times = new java.util.ArrayList<>();
        for (String[] source : PROCESSED_SOURCES) {
            times.addAll(em.createQuery("SELECT " + source[1] + " FROM " + source[0] + " x WHERE " + where(source),
                            LocalDateTime.class)
                    .setHint(MetricsQueryRepository.QUERY_TIMEOUT_HINT, MetricsQueryRepository.QUERY_TIMEOUT_MILLIS)
                    .setParameter("from", from).setParameter("to", to).getResultList());
        }
        return times;
    }

    /** [엔티티, 처리 시각 식, 추가 조건]. 세금계산서 대조는 검증 · 반려 중 먼저 찍힌 쪽. */
    private static final String[][] PROCESSED_SOURCES = {
            {"SellerApplication", "x.processedAt", null},
            {"CreatorApplication", "x.processedAt", null},
            {"ChangeRequest", "x.processedAt", null},
            {"BrandWithdrawalRequest", "x.processedAt", null},
            {"CreatorWithdrawalRequest", "x.processedAt", null},
            {"SettlementTaxDocument", "COALESCE(x.verifiedAt, x.rejectedAt)",
                    "x.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_TAX_INVOICE"},
            {"SettlementHistory", "x.occurredAt", "x.eventType IN ("
                    + "showroomz.domain.settlement.type.SettlementEventType.BRAND_INVOICE_ISSUED, "
                    + "showroomz.domain.settlement.type.SettlementEventType.PAYOUT_RETRIED)"},
            {"OneToOneInquiry", "x.answeredAt", null},
            {"PostReport", "x.handledAt", null},
            {"PostAppeal", "x.reviewedAt", null},
            {"GroupBuyPost", "x.reviewedAt", null},
            {"GroupBuyChangeRequest", "x.decidedAt", null},
            {"OrderRefundTask", "x.executedAt", null},
    };

    private static String where(String[] source) {
        String range = source[1] + " >= :from AND " + source[1] + " < :to";
        return source[2] == null ? range : source[2] + " AND " + range;
    }

    // ------------------------------------------------------------------ 일정(1226 AI-18 · 19) — 종류마다 기간 쿼리 하나

    /** 시작이 구간 안인 공구 — 해지 · 열리기 전에 중단된 공구는 뺀다. */
    public List<GroupBuy> findOpeningBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator "
                        + "WHERE g.status <> showroomz.domain.groupbuy.type.GroupBuyStatus.TERMINATED "
                        + "AND NOT (g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENDED AND g.openedAt IS NULL) "
                        + "AND g.startAt >= :from AND g.startAt < :to ORDER BY g.startAt ASC, g.id ASC", GroupBuy.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 끝나는 시각이 구간 안인 공구 — 끝났으면 실제로 끝난 시각, 아니면 지금의 종료 시각(연장 반영). */
    public List<GroupBuy> findEndingBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator "
                        + "WHERE g.status <> showroomz.domain.groupbuy.type.GroupBuyStatus.TERMINATED "
                        + "AND NOT (g.status = showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENDED AND g.openedAt IS NULL) "
                        + "AND COALESCE(g.endedAt, g.endAt) >= :from AND COALESCE(g.endedAt, g.endAt) < :to "
                        + "ORDER BY g.endAt ASC, g.id ASC", GroupBuy.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 지급 행을 지급일 · 상태로 묶는다 — [지급일, 상태, 건수, 금액, 정산 id 하나]. */
    public List<Object[]> sumPayoutsBetween(LocalDate from, LocalDate to) {
        return em.createQuery("SELECT p.dueDate, p.status, COUNT(p), COALESCE(SUM(p.amount), 0), MIN(p.settlementId) "
                        + "FROM SettlementPayout p WHERE p.dueDate >= :from AND p.dueDate <= :to "
                        + "AND p.status IN (showroomz.domain.settlement.type.PayoutStatus.SCHEDULED, "
                        + "    showroomz.domain.settlement.type.PayoutStatus.REQUESTED, "
                        + "    showroomz.domain.settlement.type.PayoutStatus.PAID, "
                        + "    showroomz.domain.settlement.type.PayoutStatus.FAILED) "
                        + "GROUP BY p.dueDate, p.status ORDER BY p.dueDate", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 확인 기한이 구간 안인 정산. */
    public List<Settlement> findReviewDueBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT s FROM Settlement s JOIN FETCH s.contract "
                        + "WHERE s.reviewDueAt >= :from AND s.reviewDueAt < :to ORDER BY s.reviewDueAt ASC, s.id ASC",
                        Settlement.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    public List<SettlementAdjustment> findAdjustmentDeadlinesBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT a FROM SettlementAdjustment a "
                        + "WHERE a.deadlineAt >= :from AND a.deadlineAt < :to ORDER BY a.deadlineAt ASC, a.id ASC",
                        SettlementAdjustment.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 서명 기한이 구간 안인 계약 — 서명 중 · 서명 완료 · 만료만(거절 · 취소 · 해지는 뺀다). */
    public List<Contract> findSignatureDueBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT c FROM Contract c JOIN FETCH c.market LEFT JOIN FETCH c.creator "
                        + "WHERE c.deletedAt IS NULL AND c.status IN (showroomz.domain.contract.type.ContractStatus.SIGNING, "
                        + "    showroomz.domain.contract.type.ContractStatus.CONCLUSION_PENDING, "
                        + "    showroomz.domain.contract.type.ContractStatus.CONCLUDED, "
                        + "    showroomz.domain.contract.type.ContractStatus.EXPIRED) "
                        + "AND c.signatureDeadlineAt >= :from AND c.signatureDeadlineAt < :to "
                        + "ORDER BY c.signatureDeadlineAt ASC, c.id ASC", Contract.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 수수료 세금계산서 발행 기한 — [기한, 건수, 발행하지 않은 건수]. */
    public List<Object[]> countInvoicesDueBetween(LocalDate from, LocalDate to) {
        return em.createQuery("SELECT d.dueDate, COUNT(d), SUM(CASE WHEN d.status = "
                        + "showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_ISSUE THEN 1 ELSE 0 END) "
                        + "FROM SettlementTaxDocument d WHERE d.type IN (showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE, "
                        + "    showroomz.domain.settlement.type.TaxDocumentType.BRAND_TAX_INVOICE_CREDIT) "
                        + "AND d.dueDate >= :from AND d.dueDate <= :to GROUP BY d.dueDate ORDER BY d.dueDate", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    /** 직권 중단 집행 — 통지 · 집행 · 철회. 공구가 먼저 끝나 없어진 통지(LAPSED · SUPERSEDED)는 뺀다. 집행은 운영자 수동이다. */
    public List<GroupBuyAdminSuspension> findSuspensionExecutionsBetween(LocalDateTime from, LocalDateTime to) {
        return em.createQuery("SELECT s FROM GroupBuyAdminSuspension s JOIN FETCH s.groupBuy g JOIN FETCH g.contract "
                        + "WHERE s.status IN (showroomz.domain.groupbuy.type.AdminSuspensionStatus.NOTICED, "
                        + "    showroomz.domain.groupbuy.type.AdminSuspensionStatus.EXECUTED, "
                        + "    showroomz.domain.groupbuy.type.AdminSuspensionStatus.WITHDRAWN) "
                        + "AND s.executeScheduledAt >= :from AND s.executeScheduledAt < :to "
                        + "ORDER BY s.executeScheduledAt ASC, s.id ASC", GroupBuyAdminSuspension.class)
                .setParameter("from", from).setParameter("to", to).getResultList();
    }

    // ------------------------------------------------------------------ 판매 중인 공구(1226 AI-21)

    /** 판매 중인 공구 — 끝나는 날이 가까운 순. */
    public List<GroupBuy> findSellingGroupBuys(int limit) {
        return em.createQuery("SELECT g FROM GroupBuy g JOIN FETCH g.contract JOIN FETCH g.market JOIN FETCH g.creator "
                        + "WHERE g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, "
                        + "    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED) "
                        + "ORDER BY g.endAt ASC, g.id ASC", GroupBuy.class)
                .setMaxResults(limit).getResultList();
    }

    public long countSellingGroupBuys() {
        return em.createQuery("SELECT COUNT(g) FROM GroupBuy g "
                + "WHERE g.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS, "
                + "    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED)", Long.class).getSingleResult();
    }

    /** 계약 → 최소 준비 물량 합계(옵션마다 정한 물량의 합). */
    public Map<Long, Long> sumMinQuantityByContract(Collection<Long> contractIds) {
        if (contractIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> sums = new HashMap<>();
        for (Object[] row : em.createQuery("SELECT i.contract.id, COALESCE(SUM(o.minQuantity), 0) FROM ContractItemOption o "
                        + "JOIN o.contractItem i WHERE i.contract.id IN :ids GROUP BY i.contract.id", Object[].class)
                .setParameter("ids", contractIds).getResultList()) {
            sums.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return sums;
    }

    // ------------------------------------------------------------------ 오늘 지표(6-4)

    /** 결제 주문 — 결제 시각 기준 · 뒤에 취소돼도 센다. */
    public long countPaidOrders(LocalDateTime from, LocalDateTime to) {
        return count("SELECT COUNT(o) FROM Order o WHERE o.paidAt >= :from AND o.paidAt < :to", from, to);
    }

    /** 결제 거래액 — 결제 시각 기준 결제 금액 합 · 취소 포함. */
    public long sumPaidAmount(LocalDateTime from, LocalDateTime to) {
        return count("SELECT COALESCE(SUM(o.totalAmount), 0) FROM Order o WHERE o.paidAt >= :from AND o.paidAt < :to",
                from, to);
    }

    /** 소비자 가입. */
    public long countSignups(LocalDateTime from, LocalDateTime to) {
        return count("SELECT COUNT(u) FROM Users u WHERE u.roleType = showroomz.api.app.auth.entity.RoleType.USER "
                + "AND u.createdAt >= :from AND u.createdAt < :to", from, to);
    }

    /** 반품 · 교환 접수(결제 대기 클레임 포함 — 접수 시각 기준). */
    public long countClaims(LocalDateTime from, LocalDateTime to) {
        return count("SELECT COUNT(c) FROM OrderClaim c WHERE c.requestedAt >= :from AND c.requestedAt < :to", from, to);
    }

    // ------------------------------------------------------------------

    private LocalDateTime single(String jpql) {
        return em.createQuery(jpql, LocalDateTime.class).getSingleResult();
    }

    private long count(String jpql, LocalDateTime from, LocalDateTime to) {
        Object value = em.createQuery(jpql).setParameter("from", from).setParameter("to", to).getSingleResult();
        return value instanceof Number number ? number.longValue() : 0L;
    }
}
