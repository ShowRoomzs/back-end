package showroomz.global.scheduler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import showroomz.global.health.IntegrationHealthRegistry;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.service.OrderFulfillmentService;
import showroomz.global.config.properties.DeliveryTrackerProperties;
import showroomz.global.delivery.tracker.DeliveryTrackerBlockedException;
import showroomz.global.delivery.tracker.DeliveryTrackerPort;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.TrackSnapshot;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 배송 추적 감시 배치(34 설계서 3-3 · 택배 추적 설계서 4절) — 배송중·반송중 그룹을 폴링해 배송완료 자동 전환 · 반송 감지 ·
 * 배송 이상 2단(집화 확인 필요 24h · 추적 정지 7d)을 판정한다.
 *
 * <p>{@code delivery.tracker.enabled=false}(기본)면 기동하지 않는다 — 스텁 기간에는 배송중에 쌓인다.
 * <b>연동 활성화가 런칭 게이트다</b>(설계서 P6). 포트 호출은 트랜잭션 밖이고 반영은 건별 트랜잭션이다.
 *
 * <p>기동은 cron 이다 — 「하루 정확히 10회」가 연동 업체의 송장당 일 조회 한도와 맞물려 있어, 회차 소요 시간만큼
 * 밀리는 {@code fixedDelay}로는 횟수를 보장하지 못한다. 한 회차는 대상 <b>전량</b>을 id 커서로 돈다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "delivery.tracker", name = "enabled", havingValue = "true")
public class OrderDeliveryTrackingScheduler {

    private final OrderFulfillmentService fulfillmentService;
    private final DeliveryTrackerPort tracker;
    private final DeliveryTrackerProperties properties;
    private final IntegrationHealthRegistry healthRegistry;

    public OrderDeliveryTrackingScheduler(OrderFulfillmentService fulfillmentService, DeliveryTrackerPort tracker,
                                          DeliveryTrackerProperties properties) {
        this(fulfillmentService, tracker, properties, new IntegrationHealthRegistry());
    }

    @Autowired
    public OrderDeliveryTrackingScheduler(OrderFulfillmentService fulfillmentService, DeliveryTrackerPort tracker,
                                          DeliveryTrackerProperties properties, IntegrationHealthRegistry healthRegistry) {
        this.fulfillmentService = fulfillmentService;
        this.tracker = tracker;
        this.properties = properties;
        this.healthRegistry = healthRegistry;
    }

    @Scheduled(cron = "${delivery.tracker.poll-cron:0 0 0,6-22/2 * * *}", zone = "Asia/Seoul")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        try {
            // 추적 정지 소비자 선택 개방 알림(통합 요청 C5) — 폴링과 무관하게 개방 시각만 본다.
            fulfillmentService.notifyStallChoicesOpened(now);
        } catch (Exception e) {
            log.error("추적 정지 선택 개방 알림 실패", e);
        }
        if (pollGroups(now)) {
            pollSecondaryShipments(now);
        }
    }

    /**
     * 대표가 아닌 송장(68 계획 3-6 · AH-15) — 일부만 보낸 하위주문의 송장과 송장이 여러 장인 하위주문의 앞 송장. 대표 송장은 하위주문
     * 추적이 본다.
     */
    private void pollSecondaryShipments(LocalDateTime now) {
        long afterId = 0L;
        while (true) {
            var targets = fulfillmentService.findSecondaryTrackingTargets(afterId, properties.getBatchSize());
            if (targets.isEmpty()) {
                return;
            }
            for (var target : targets) {
                try {
                    Optional<TrackSnapshot> snapshot = tracker.track(target.getCarrier(), target.getTrackingNumber());
                    fulfillmentService.applySecondaryTracking(target, snapshot, now, properties.getPickupAlertHours(),
                            properties.getStallAlertDays(), !healthRegistry.isTrackingDegraded(LocalDateTime.now()));
                } catch (DeliveryTrackerBlockedException e) {
                    log.error("송장 추적 회차 중단 - shipmentId: {}, cause: {}", target.getId(), e.getMessage());
                    return;
                } catch (Exception e) {
                    log.error("송장 추적 반영 실패 - shipmentId: {}", target.getId(), e);
                }
                if (!pause()) {
                    return;
                }
            }
            afterId = targets.get(targets.size() - 1).getId();
        }
    }

    /** @return 끝까지 돌았으면 true — 차단 · 종료로 접었으면 false */
    private boolean pollGroups(LocalDateTime now) {
        long afterId = 0L;
        while (true) {
            List<OrderDeliveryGroup> targets = fulfillmentService.findTrackingTargets(afterId, properties.getBatchSize());
            if (targets.isEmpty()) {
                return true;
            }
            for (OrderDeliveryGroup target : targets) {
                try {
                    Optional<TrackSnapshot> snapshot = tracker.track(target.getCarrier(), target.getTrackingNumber());
                    if (healthRegistry.isTrackingDegraded(LocalDateTime.now())) {
                        // 연동 장애 중 — 「이벤트 없음」이 장애 때문일 수 있어 배송 이상 판정(집화 확인 · 추적 정지)을 멈춘다(1017 설계서 6-3).
                        fulfillmentService.applyTracking(target, snapshot, now, properties.getPickupAlertHours(),
                                properties.getStallAlertDays(), false);
                    } else {
                        fulfillmentService.applyTracking(target, snapshot, now,
                                properties.getPickupAlertHours(), properties.getStallAlertDays());
                    }
                } catch (DeliveryTrackerBlockedException e) {
                    // 키 단위 차단 — 남은 건을 불러도 전부 실패한다. 다음 회차가 처음부터 다시 돈다.
                    log.error("배송 추적 회차 중단 - 배송완료 자동 전환이 멈춘 상태입니다. deliveryGroupId: {}, cause: {}",
                            target.getId(), e.getMessage());
                    return false;
                } catch (Exception e) {
                    // 한 건 실패가 나머지를 막지 않는다 — 다음 회차가 다시 시도한다.
                    log.error("배송 추적 반영 실패 - deliveryGroupId: {}", target.getId(), e);
                }
                if (!pause()) {
                    return false;
                }
            }
            afterId = targets.get(targets.size() - 1).getId();
        }
    }

    /** 건 사이 간격 — 인터럽트(종료)면 false 로 회차를 접는다. */
    private boolean pause() {
        if (properties.getCallGapMs() <= 0) {
            return true;
        }
        try {
            Thread.sleep(properties.getCallGapMs());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
