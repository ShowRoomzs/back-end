package showroomz.domain.groupbuy.service;

import showroomz.domain.settlement.service.AfterCommit;
import showroomz.domain.notification.service.FollowerNotificationService;
import showroomz.domain.contract.service.ContractSanctionHoldService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.entity.GroupBuyFulfillmentCheck;
import showroomz.domain.groupbuy.repository.GroupBuyFulfillmentCheckRepository;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.FulfillmentSide;
import showroomz.domain.groupbuy.type.GroupBuyEventType;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.global.config.properties.GroupBuyProperties;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 시간이 여는 전이 — 오픈 · 종료 · 무응답 자동 이행(설계서 0-5 · 3-3) · 마감 게시물 내리기(공구 게시물 설계 4-2).
 *
 * <p>사람이 판단하는 전이는 여기 넣지 않는다 — 직권 중단 집행은 소명 기한이 지나도 운영자가 누른다.
 *
 * <p>행마다 별도 트랜잭션({@code REQUIRES_NEW})이다. 한 건 실패가 나머지를 막지 않는다. 대상 조회와 처리 사이에
 * 다른 요청이 상태를 바꿨으면 조건부 UPDATE가 0행이 되고 조용히 건너뛴다 — 중복 실행돼도 이중 전이는 없다.
 */
@Service
@RequiredArgsConstructor
public class GroupBuyLifecycleService {

    private final FollowerNotificationService followerNotifications;
    private final GroupBuyRepository groupBuyRepository;
    private final BrandSanctionGuard brandSanctionGuard;
    private final GroupBuyFulfillmentCheckRepository fulfillmentCheckRepository;
    private final GroupBuyHistoryRecorder historyRecorder;
    private final ProductGroupBuyStatusSynchronizer productSynchronizer;
    private final GroupBuyPostExposure postExposure;
    private final GroupBuyNotifier notifier;
    private final showroomz.domain.message.service.ThreadEventPublisher threadEvents;
    private final GroupBuyTerminator terminator;
    private final GroupBuyProperties properties;
    private final showroomz.domain.contract.repository.ContractTerminationRequestRepository terminationRequestRepository;

    @Transactional(readOnly = true)
    public List<Long> findIdsToOpen(LocalDateTime now, int limit) {
        return groupBuyRepository.findIdsToOpen(now, Pageable.ofSize(limit));
    }

    @Transactional(readOnly = true)
    public List<Long> findIdsToEnd(LocalDateTime now, int limit) {
        return groupBuyRepository.findIdsToEnd(now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS), Pageable.ofSize(limit));
    }

    @Transactional(readOnly = true)
    public List<Long> findIdsToAutoConfirm(LocalDateTime now, int limit) {
        if (!properties.getFulfillment().isAutoConfirmOnTimeout()) {
            return List.of();
        }
        return groupBuyRepository.findIdsToAutoConfirmFulfillment(now, Pageable.ofSize(limit));
    }

    @Transactional(readOnly = true)
    public List<Long> findIdsToRetirePost(LocalDateTime now, int limit) {
        return groupBuyRepository.findIdsToRetirePost(GroupBuyStatus.TERMINAL,
                now.minus(GroupBuyPostExposure.CLOSED_POST_RETENTION), Pageable.ofSize(limit));
    }

    /** READY → IN_PROGRESS. 시작 버튼이 없다 — 시작 시각이 되면 시스템이 연다(§29-4). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean open(Long groupBuyId, LocalDateTime now) {
        GroupBuy groupBuy = groupBuyRepository.findById(groupBuyId).orElse(null);
        if (groupBuy == null || groupBuy.getStatus() != GroupBuyStatus.READY || groupBuy.getStartAt().isAfter(now)) {
            return false;
        }
        // 당사자(브랜드 · 인플루언서) 정지 중에는 오픈 전 공구를 열지 않는다 — 규칙은 대칭이다(§51-1 · ui-partner-15 R2 ·
        // ui-studio-13 R2 · 1017 설계서 8-3). 예외가 아니라 건너뛴다(배치가 멈추면 안 된다). 준비완료로 남아 있다가 해제 뒤 다음
        // 틱에 열린다. 이력은 남기지 않는다 — 공구 이력은 상대에게도 보이고 상대의 정지 사실은 노출하지 않는다(보류 표시는 조립 시 파생).
        if (brandSanctionGuard.isSuspended(groupBuy.getMarket())
                || ContractSanctionHoldService.isCreatorSuspended(groupBuy.getCreator())) {
            return false;
        }
        if (groupBuyRepository.transition(groupBuyId, EnumSet.of(GroupBuyStatus.READY), GroupBuyStatus.IN_PROGRESS) != 1) {
            return false;
        }
        groupBuy.applyOpened(now);
        historyRecorder.recordBySystem(groupBuy, GroupBuyEventType.OPENED, null, now);
        // 게시물 노출 시작 — 빠지면 오픈된 공구의 게시물이 소비자에게 404다(31 설계 2-9).
        postExposure.sync(groupBuy, now);
        productSynchronizer.resync(groupBuy);
        notifier.notifyBothParties(groupBuy, "OPENED");
        // 1:1 스레드 자동 안내(12-10 2-4) — 공구 시작.
        if (groupBuy.getCreator() != null) {
            threadEvents.publishPair(groupBuy.getMarket().getId(), groupBuy.getCreator().getId(),
                    showroomz.domain.message.type.ThreadEventCode.GROUP_BUY_STARTED, groupBuyId, groupBuy.getGroupBuyNumber(),
                    String.valueOf(groupBuyId), null);
        }
        // 오픈되면 해지 요청은 닫힌다 — 그 뒤는 공구 중단 요청이다(1021 설계서 1-4 · 파트너 08 C9 안내). 조건부 UPDATE 가 영속성 컨텍스트를
        // 비우므로 공구 엔티티를 다 쓴 뒤에 부른다.
        terminationRequestRepository.lapseByGroupBuy(groupBuyId, now);
        // 팔로워 「{쇼룸}에 새 공구가 열렸어요」(광고성 · C11 · C15) — 커밋 뒤 팔로워별로 쓴다.
        AfterCommit.run(() -> followerNotifications.notifyGroupBuyOpened(groupBuyId));
        return true;
    }

    /**
     * IN_PROGRESS · SUSPENSION_SCHEDULED → ENDED(COMPLETED). 대기 중인 것을 닫는 부수 효과(연장 EXPIRED · 요청·통지
     * LAPSED · 게시물 투영 · 상품 resync)는 {@link GroupBuyTerminator}가 한다 — 어드민 판정 종결 네 경로와 같은
     * 메서드다(32 설계 8-1).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean end(Long groupBuyId, LocalDateTime now) {
        GroupBuy groupBuy = groupBuyRepository.findById(groupBuyId).orElse(null);
        if (groupBuy == null || !groupBuy.getStatus().isSelling() || groupBuy.getEndAt().isAfter(now)) {
            return false;
        }
        return terminator.tryTerminate(groupBuy, GroupBuyTerminator.Termination.completed(groupBuy), now);
    }

    /**
     * 마감 게시물 내리기 — 종료 후 보존 기간이 지난 공구 게시물을 PUBLISHED → DRAFT(공구 게시물 설계 4-2).
     *
     * <p>별도 전이 메서드를 두지 않는다 — 투영식({@link GroupBuyPostExposure})이 {@code now}로 다시 계산하면 DRAFT가 나온다.
     * 공구 행을 먼저 잠근다(잠금 순서 {@code group_buy → group_buy_post}). 이미 내려갔으면 투영이 바꿀 것이 없어 0이다 —
     * 중복 실행돼도 두 번 내려가지 않는다. {@code post_like}·{@code like_count}는 지우지 않는다(스튜디오 인사이트).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int retirePost(Long groupBuyId, LocalDateTime now) {
        GroupBuy groupBuy = groupBuyRepository.findForUpdate(groupBuyId).orElse(null);
        if (groupBuy == null || !groupBuy.getStatus().isTerminal()) {
            return 0;
        }
        return postExposure.sync(groupBuy, now) ? 1 : 0;
    }

    /** 무응답 자동 이행 — 스위치가 켜졌을 때만(설계서 1-9 · 기본 꺼짐). 이미 확인한 측은 건드리지 않는다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int autoConfirmFulfillment(Long groupBuyId, LocalDateTime now) {
        if (!properties.getFulfillment().isAutoConfirmOnTimeout()) {
            return 0;
        }
        GroupBuy groupBuy = groupBuyRepository.findForUpdate(groupBuyId).orElse(null);
        if (groupBuy == null || groupBuy.getStatus() != GroupBuyStatus.ENDED
                || groupBuy.getFulfillmentDueAt() == null || groupBuy.getFulfillmentDueAt().isAfter(now)) {
            return 0;
        }
        Set<FulfillmentSide> checked = fulfillmentCheckRepository.findByGroupBuyId(groupBuyId).stream()
                .map(GroupBuyFulfillmentCheck::getCheckerSide)
                .collect(Collectors.toSet());
        int created = 0;
        for (FulfillmentSide side : FulfillmentSide.values()) {
            if (checked.contains(side)) {
                continue;
            }
            GroupBuyFulfillmentCheck check = fulfillmentCheckRepository.save(
                    GroupBuyFulfillmentCheck.autoConfirmed(groupBuy, side, now));
            // 행위자는 SYSTEM이다 — 답하지 않은 측은 사건의 내용이라 detail에 라벨로 남긴다(30-1 5절).
            historyRecorder.record(groupBuy, GroupBuyEventType.FULFILLMENT_AUTO_CONFIRMED, GroupBuyActor.SYSTEM,
                    side.getLabel() + " 무응답으로 자동 이행", check.getId(), now);
            created++;
        }
        return created;
    }
}
