package showroomz.domain.notification.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractHistoryRepository;
import showroomz.domain.contract.service.ContractHistoryRecorder;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractEventType;
import showroomz.domain.notification.type.NotificationImageKind;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.config.properties.SettlementProperties;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 기한 안내 4종(1017 설계서 1-3 · 1-4 · 1-5) — 매일 10:00 배치. 중복 키로 같은 대상에 한 번만 쓴다(배치가 두 번 돌아도 한 건).
 *
 * <ul>
 *   <li>공구 마감 임박(광고성) — 내일 마감하는 진행 중 공구를 장바구니에 담았거나 그 상품을 좋아요한 소비자</li>
 *   <li>구매확정 D-1 — 내일 자동 구매확정되는 하위주문(타이머가 멈춘 건 제외)</li>
 *   <li>서명 기한 D-1 — 내일이 서명 기한인 서명 진행중 계약의 미서명 당사자(정지 보류 중 제외)</li>
 *   <li>현금영수증 제출 — 입금 3일째 · 마지막 날(5일째), 아직 올리지 않은 간이과세 인플루언서(1222 S-4)</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationDeadlineNoticeService {

    @PersistenceContext
    private EntityManager em;

    private final NotificationPublisher publisher;
    private final ContractHistoryRecorder historyRecorder;
    private final ContractHistoryRepository contractHistoryRepository;
    private final OrderProperties orderProperties;
    private final SettlementProperties settlementProperties;

    /** @return 발행한 건수(동의 · 중복 판정 전) */
    public int noticeGroupBuyEnding(LocalDateTime now) {
        LocalDateTime from = KstDates.startOfDay(KstDates.today(now).plusDays(1));
        LocalDateTime to = from.plusDays(1);
        List<Object[]> carts = em.createQuery("""
                SELECT DISTINCT c.user.id, gb.id, p.name, p.thumbnailUrl FROM Cart c
                JOIN c.groupBuy gb JOIN c.variant v JOIN v.product p
                WHERE gb.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS,
                                    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED)
                  AND gb.endAt >= :from AND gb.endAt < :to""", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();
        List<Object[]> wishes = em.createQuery("""
                SELECT DISTINCT w.user.id, gb.id, p.name, p.thumbnailUrl FROM Wishlist w
                JOIN w.product p, ContractItem ci JOIN ci.contract ct, GroupBuy gb
                WHERE ci.product = p AND gb.contract = ct
                  AND gb.status IN (showroomz.domain.groupbuy.type.GroupBuyStatus.IN_PROGRESS,
                                    showroomz.domain.groupbuy.type.GroupBuyStatus.SUSPENSION_SCHEDULED)
                  AND gb.endAt >= :from AND gb.endAt < :to""", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();

        // 사람 · 공구당 한 건 — 장바구니가 좋아요보다 앞선다(문구가 더 구체적이다).
        Map<String, NotificationCommand> commands = new LinkedHashMap<>();
        addEnding(commands, carts, "장바구니에 담은 ");
        addEnding(commands, wishes, "좋아요한 ");
        commands.values().forEach(publisher::publish);
        return commands.size();
    }

    private static void addEnding(Map<String, NotificationCommand> commands, List<Object[]> rows, String prefix) {
        for (Object[] row : rows) {
            Long userId = (Long) row[0];
            Long groupBuyId = (Long) row[1];
            String product = (String) row[2];
            String key = "GB_ENDING:" + userId + ":" + groupBuyId;
            commands.putIfAbsent(key, NotificationCommand.toUser(userId, NotificationType.GROUP_BUY_ENDING_D1)
                    .actorType(NotificationActorType.SYSTEM)
                    .title(prefix + product + " 공구가 내일 마감돼요").emphasis(product)
                    .targetType(NotificationTargetType.GROUP_BUY).targetId(groupBuyId)
                    .imageKind(NotificationImageKind.THUMB).imageRef((String) row[3])
                    .dedupKey(key).build());
        }
    }

    public int noticePurchaseConfirm(LocalDateTime now) {
        int days = orderProperties.getPurchaseConfirmDays();
        LocalDate tomorrow = KstDates.today(now).plusDays(1);
        // 예정 = 기준 시각 + N일 — 예정일이 내일인 하위주문(기준 시각이 내일 − N일).
        LocalDateTime from = KstDates.startOfDay(tomorrow.minusDays(days));
        LocalDateTime to = from.plusDays(1);
        List<Object[]> rows = em.createQuery("""
                SELECT g.id, o.user.id FROM OrderDeliveryGroup g JOIN g.order o
                WHERE g.fulfillmentStatus = showroomz.domain.order.type.FulfillmentStatus.DELIVERED
                  AND g.confirmPausedAt IS NULL
                  AND COALESCE(g.confirmRestartAt, g.deliveredAt) >= :from
                  AND COALESCE(g.confirmRestartAt, g.deliveredAt) < :to""", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();
        List<NotificationCommand> commands = new ArrayList<>();
        for (Object[] row : rows) {
            Long groupId = (Long) row[0];
            OrderLine line = firstLine(groupId);
            commands.add(NotificationCommand.toUser((Long) row[1], NotificationType.ORDER_CONFIRM_D1)
                    .actorType(NotificationActorType.SYSTEM)
                    .title("내일 자동으로 구매확정돼요 · 반품 · 교환은 오늘까지 신청할 수 있어요")
                    .emphasis("내일 자동으로 구매확정")
                    .targetType(NotificationTargetType.ORDER_GROUP).targetId(groupId)
                    .imageKind(NotificationImageKind.THUMB).imageRef(line == null ? null : line.imageUrl())
                    .dedupKey("CONFIRM_D1:" + groupId + ":" + tomorrow).build());
        }
        commands.forEach(publisher::publish);
        return commands.size();
    }

    private static final java.time.format.DateTimeFormatter MD_DAY_TIME =
            java.time.format.DateTimeFormatter.ofPattern("MM.dd (E) HH:mm", java.util.Locale.KOREAN);

    /** 인플루언서에게 보낸 알림은 계약 이력에도 남긴다(스튜디오 「서명 기한 임박 알림」). */
    @Transactional
    public int noticeSignatureDeadline(LocalDateTime now) {
        LocalDateTime from = KstDates.startOfDay(KstDates.today(now).plusDays(1));
        LocalDateTime to = from.plusDays(1);
        List<Object[]> rows = em.createQuery("""
                SELECT c.id, c.market.id, c.creator.id, c.title, c.brandSignedAt, c.creatorSignedAt,
                       c.signatureDeadlineAt FROM Contract c
                WHERE c.status = showroomz.domain.contract.type.ContractStatus.SIGNING
                  AND c.deletedAt IS NULL AND c.sanctionHoldSince IS NULL
                  AND c.signatureDeadlineAt >= :from AND c.signatureDeadlineAt < :to""", Object[].class)
                .setParameter("from", from).setParameter("to", to).getResultList();
        List<NotificationCommand> commands = new ArrayList<>();
        for (Object[] row : rows) {
            Long contractId = (Long) row[0];
            String title = row[3] == null ? "계약" : (String) row[3];
            String sentence = "「" + title + "」 서명 기한이 내일이에요 · 메일 · 문자로 받은 링크에서 서명해 주세요";
            if (row[4] == null && row[1] != null) {
                commands.add(NotificationCommand.toSeller((Long) row[1], NotificationType.CONTRACT_SIGN_DEADLINE_D1)
                        .actorType(NotificationActorType.SYSTEM).title("서명 기한이 내일까지예요")
                        .body(title + " · " + KstDates.toKst((LocalDateTime) row[6]).format(MD_DAY_TIME))
                        .targetType(NotificationTargetType.CONTRACT).targetId(contractId)
                        .dedupKey("SIGN_D1:SELLER:" + contractId + ":" + KstDates.toKstDate(from)).build());
            }
            if (row[5] == null && row[2] != null) {
                commands.add(NotificationCommand.toCreator((Long) row[2], NotificationType.CONTRACT_SIGN_DEADLINE_D1)
                        .actorType(NotificationActorType.SYSTEM).title(sentence)
                        .targetType(NotificationTargetType.CONTRACT).targetId(contractId)
                        .dedupKey("SIGN_D1:CREATOR:" + contractId + ":" + KstDates.toKstDate(from)).build());
                if (!contractHistoryRepository.existsByContract_IdAndEventTypeAndOccurredAtGreaterThanEqual(contractId,
                        ContractEventType.SIGNATURE_DEADLINE_NOTICED, KstDates.startOfDay(KstDates.today(now)))) {
                    historyRecorder.record(em.getReference(Contract.class, contractId),
                            ContractEventType.SIGNATURE_DEADLINE_NOTICED, ContractActorType.SYSTEM, null, null, null, now);
                }
            }
        }
        commands.forEach(publisher::publish);
        return commands.size();
    }

    private static final java.time.format.DateTimeFormatter MD = java.time.format.DateTimeFormatter.ofPattern("MM.dd");

    /**
     * 현금영수증 제출 안내(1222 S-4 ②) — 입금 3일째 · 마지막 날. 한 번이라도 올렸으면(확인 대기 · 반려 · 확인 완료) 멈춘다. 지급일 안내는
     * {@code SettlementNotifier#cashReceiptRequested}가 보낸다. 미제출이 돼도 브랜드에게는 알리지 않는다.
     */
    public int noticeCashReceiptDue(LocalDateTime now) {
        LocalDate today = KstDates.today(now);
        LocalDate reminderDue = today.plusDays(settlementProperties.getCashReceiptSubmitDays()
                - settlementProperties.getCashReceiptReminderDay());
        List<Object[]> rows = em.createQuery("""
                SELECT d.id, d.dueDate, s.id, s.creator.id, s.settlementNumber, c.title
                FROM SettlementTaxDocument d JOIN Settlement s ON s.id = d.settlementId LEFT JOIN s.contract c
                WHERE d.type = showroomz.domain.settlement.type.TaxDocumentType.CREATOR_CASH_RECEIPT
                  AND d.status = showroomz.domain.settlement.type.TaxDocumentStatus.PENDING_INPUT
                  AND d.dueDate IN :dueDates""", Object[].class)
                .setParameter("dueDates", List.of(today, reminderDue)).getResultList();
        List<NotificationCommand> commands = new ArrayList<>();
        for (Object[] row : rows) {
            Long documentId = (Long) row[0];
            LocalDate dueDate = (LocalDate) row[1];
            String contractTitle = (String) row[5];
            String title = contractTitle == null || contractTitle.isBlank() ? (String) row[4] : contractTitle;
            long left = java.time.temporal.ChronoUnit.DAYS.between(today, dueDate);
            boolean lastDay = left <= 0;
            commands.add(NotificationCommand.toCreator((Long) row[3], NotificationType.CASH_RECEIPT_NEEDED)
                    .actorType(NotificationActorType.PLATFORM)
                    .title(lastDay ? "오늘까지 현금영수증을 올려 주세요" : "현금영수증 제출이 " + left + "일 남았어요")
                    .body(lastDay ? title : title + " · " + dueDate.format(MD) + "까지")
                    .targetType(NotificationTargetType.SETTLEMENT).targetId((Long) row[2])
                    .dedupKey((lastDay ? "CASH_RECEIPT_DUE:" : "CASH_RECEIPT_D3:") + documentId + ":" + dueDate).build());
        }
        commands.forEach(publisher::publish);
        return commands.size();
    }

    /** 하위주문의 첫 항목 — 소비자 알림의 상품명 · 썸네일. */
    public OrderLine firstLine(Long deliveryGroupId) {
        List<Object[]> rows = em.createQuery("""
                SELECT op.productName, op.imageUrl, (SELECT COUNT(x) FROM OrderProduct x WHERE x.deliveryGroup.id = :gid)
                FROM OrderProduct op WHERE op.deliveryGroup.id = :gid ORDER BY op.id ASC""", Object[].class)
                .setParameter("gid", deliveryGroupId).setMaxResults(1).getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Object[] row = rows.get(0);
        return new OrderLine((String) row[0], (String) row[1], ((Number) row[2]).intValue());
    }

    /** 송장 한 장의 상품 줄(68 계획 · AH-15 15번) — 알림 문구에 그 송장의 상품 이름만 넣는다. */
    public OrderLine shipmentLine(Long shipmentId) {
        List<Object[]> rows = em.createQuery("""
                SELECT op.productName, op.imageUrl, (SELECT COUNT(x) FROM OrderProduct x WHERE x.shipmentId = :sid)
                FROM OrderProduct op WHERE op.shipmentId = :sid ORDER BY op.id ASC""", Object[].class)
                .setParameter("sid", shipmentId).setMaxResults(1).getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Object[] row = rows.get(0);
        return new OrderLine((String) row[0], (String) row[1], ((Number) row[2]).intValue());
    }

    /** @param count 하위주문의 항목 수 — 2 이상이면 「○○ 외 1건」 */
    public record OrderLine(String productName, String imageUrl, int count) {
        public String label() {
            return count > 1 ? productName + " 외 " + (count - 1) + "건" : productName;
        }
    }
}
