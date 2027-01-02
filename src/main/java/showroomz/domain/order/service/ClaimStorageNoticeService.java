package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationImageKind;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.order.entity.OrderClaim;
import showroomz.domain.order.entity.OrderClaimCharge;
import showroomz.domain.order.repository.OrderClaimChargeRepository;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.order.type.ClaimChargeType;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.service.MailService;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * 반려 상품 재발송비 미결제 고지(12-03_1 수정요청 C · 약관 제24조) — 결제 기한(판정 종료 + 14일)이 지나도 결제되지 않은 반려 보류 건에
 * 플랫폼이 <b>앱 알림 + 이메일</b>로 고지하고, 회차마다 {@code order_claim_notice}(일시 · 채널)를 남긴다(고지 증빙 · 12-03 B-1).
 *
 * <ul>
 *   <li>1회차는 결제 기한이 지난 뒤 첫 배치, 다음 회차는 직전 고지 + {@code storage-notice-interval-days}(7)일.</li>
 *   <li>{@code storage-required-notices}(2)회를 채우면 멈춘다 — 더 보내면 「최종 고지일」이 밀려 보관 기한이 늘어난다.</li>
 *   <li>보관 기한 = 마지막 고지일 + 3개월({@link ClaimStoragePolicy}). 지나면 브랜드가 폐기를 기록해 종결한다
 *       ({@link OrderClaimService#disposeAfterStorage}).</li>
 *   <li>반려 이의를 처리하는 동안은 보내지 않는다 — 그 박스의 기한이 전부 멈춘다({@link ClaimDisputeService}).</li>
 *   <li>고지는 회수 묶음(한 박스)당 한 건 — 같은 박스의 반려 상품은 재발송비 청구가 하나다. 기록은 보류 중인 클레임마다 한다.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ClaimStorageNoticeService {

    /** 고지 수단 — 앱 알림(알림함 + 푸시)과 이메일. 이메일 주소가 없는 회원은 앱 알림만. */
    static final String CHANNEL_APP_AND_EMAIL = "APP_PUSH+EMAIL";
    static final String CHANNEL_APP = "APP_PUSH";

    private static final Set<ClaimChargeType> RESHIP_CHARGES = EnumSet.of(ClaimChargeType.REJECT_RESHIP,
            ClaimChargeType.OVERTURN_RESHIP);

    private final OrderClaimChargeRepository chargeRepository;
    private final OrderClaimRepository claimRepository;
    private final OrderClaimService claimService;
    private final OrderProperties orderProperties;
    private final NotificationPublisher publisher;
    private final UserRepository userRepository;
    private final MailService mailService;

    /** 결제 기한이 지난 미결제 재발송비의 회수 묶음 — 실제로 고지할지는 {@link #noticeCollection}이 가린다. */
    @Transactional(readOnly = true)
    public List<Long> findCandidateCollectionIds(LocalDateTime now, int limit) {
        return chargeRepository.findOverdueCollectionIds(RESHIP_CHARGES, now, PageRequest.of(0, limit));
    }

    /**
     * 한 박스의 고지 — 보류 중이고 회차 · 간격이 찬 클레임마다 다음 회차를 기록하고, 알림 · 메일은 박스당 한 번 보낸다.
     *
     * @return 이번에 기록한 클레임 수(0이면 보낼 것이 없었다)
     */
    @Transactional
    public int noticeCollection(Long collectionId, LocalDateTime now) {
        OrderClaimCharge charge = chargeRepository.findByCollectionId(collectionId).stream()
                .filter(c -> RESHIP_CHARGES.contains(c.getType()) && c.isPending())
                .findFirst().orElse(null);
        if (charge == null || charge.getDueAt() == null || !now.isAfter(charge.getDueAt())
                || charge.getCollection().getDisputePausedAt() != null) {
            return 0;
        }
        OrderProperties.Claim config = orderProperties.getClaim();
        List<OrderClaim> due = claimRepository.findByCollectionId(collectionId).stream()
                .filter(claim -> claim.getStatus() == ClaimStatus.REJECT_HOLD)
                .filter(claim -> needsNotice(claim, now, config))
                .toList();
        if (due.isEmpty()) {
            return 0;
        }
        // 고지 기록(조건부 UPDATE)이 영속성 컨텍스트를 비운다 — 알림에 쓸 값은 먼저 읽어 둔다.
        OrderClaim first = due.get(0);
        Long userId = first.getUserId();
        Long firstClaimId = first.getId();
        String product = productLabel(first, due.size());
        String image = first.getOrderProduct() == null ? null : first.getOrderProduct().getImageUrl();
        int amount = charge.getAmount() == null ? 0 : charge.getAmount();
        int months = config.getStorageMonths();
        List<Long> claimIds = due.stream().map(OrderClaim::getId).toList();
        Users user = userId == null ? null : userRepository.findById(userId).orElse(null);
        String email = user == null || user.getEmail() == null || user.getEmail().isBlank() ? null : user.getEmail();
        String channel = email == null ? CHANNEL_APP : CHANNEL_APP_AND_EMAIL;

        int seq = 0;
        for (Long claimId : claimIds) {
            seq = Math.max(seq, claimService.recordStorageNotice(claimId, channel, FulfillmentActorType.SYSTEM, null, now));
        }
        publisher.publish(NotificationCommand.toUser(userId, NotificationType.CLAIM_STORAGE_NOTICE)
                .actorType(NotificationActorType.SYSTEM)
                .title(product + " 재발송비가 결제되지 않았어요 · 마지막 고지일부터 " + months + "개월이 지나면 폐기될 수 있어요")
                .emphasis(product)
                .body("재발송비 결제 필요")
                .targetType(NotificationTargetType.CLAIM).targetId(firstClaimId)
                .targetSub(String.valueOf(collectionId))
                .imageKind(NotificationImageKind.THUMB).imageRef(image)
                .dedupKey("CLAIM_STORAGE_NOTICE:" + collectionId + ":" + seq)
                .build());
        if (email != null) {
            int noticeSeq = seq;
            AfterCommit.run(() -> mailService.sendClaimStorageNotice(email, firstClaimId, product, noticeSeq, amount, now, months));
        }
        return claimIds.size();
    }

    /** 다음 회차가 찼나 — 필요 횟수 미만이고, 첫 회차이거나 직전 고지 + 간격이 지났다. */
    private static boolean needsNotice(OrderClaim claim, LocalDateTime now, OrderProperties.Claim config) {
        int count = claim.getNoticeCount() == null ? 0 : claim.getNoticeCount();
        if (count >= config.getStorageRequiredNotices()) {
            return false;
        }
        return count == 0 || claim.getLastNoticeAt() == null
                || !claim.getLastNoticeAt().plusDays(config.getStorageNoticeIntervalDays() + claim.getDisputePausedDays()).isAfter(now);
    }

    private static String productLabel(OrderClaim first, int count) {
        String name = first.getOrderProduct() == null ? "반려 상품" : first.getOrderProduct().getProductName();
        return count > 1 ? name + " 외 " + (count - 1) + "건" : name;
    }
}
