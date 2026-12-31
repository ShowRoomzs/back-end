package showroomz.domain.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.order.entity.DeliveryTrackingEvent;
import showroomz.domain.order.type.DeliveryCarrier;

import java.util.List;
import java.util.Optional;

/** append-only — UPDATE·DELETE 메서드를 두지 않는다(앱 클레임 설계서 1-6). */
public interface DeliveryTrackingEventRepository extends JpaRepository<DeliveryTrackingEvent, Long> {

    long countByCarrierAndTrackingNumber(DeliveryCarrier carrier, String trackingNumber);

    /** 화면용 — 최신순 전체(앱이 접는다). */
    List<DeliveryTrackingEvent> findByCarrierAndTrackingNumberOrderBySeqDesc(DeliveryCarrier carrier,
                                                                             String trackingNumber);

    /** 목록의 「마지막 기록」(68 계획 · AH-21 ③) — 송장번호마다 마지막 스캔. 택배사가 다른 같은 번호는 호출자가 가른다. */
    @org.springframework.data.jpa.repository.Query("SELECT e FROM DeliveryTrackingEvent e WHERE e.trackingNumber IN :numbers "
            + "AND e.seq = (SELECT MAX(e2.seq) FROM DeliveryTrackingEvent e2 WHERE e2.carrier = e.carrier "
            + "    AND e2.trackingNumber = e.trackingNumber)")
    List<DeliveryTrackingEvent> findLatestByTrackingNumbers(
            @org.springframework.data.repository.query.Param("numbers") java.util.Collection<String> numbers);

    /** 마지막 스캔 한 줄 — 파트너센터 주문 상세 우 레일. */
    Optional<DeliveryTrackingEvent> findFirstByCarrierAndTrackingNumberOrderBySeqDesc(DeliveryCarrier carrier,
                                                                                      String trackingNumber);
}
