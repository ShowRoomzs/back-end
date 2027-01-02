package showroomz.domain.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.common.AdminDuePolicy;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.repository.OneToOneInquiryRepository;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.order.entity.OrderRefundTask;
import showroomz.domain.order.repository.OrderRefundTaskRepository;
import showroomz.domain.order.type.RefundAccountRequestReason;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 환불계좌 요청(68 계획 · AH-32 · 어드민 06c B4-b · M6) — 결제액을 넘는 돈(지연배상금 · 운임 환급)은 계좌로 보낸다. 계좌가 잘못됐으면 운영자가 사유와
 * 함께 다시 요청하고, 등록하지 않으면 처음 요청 뒤 7일마다 다시 알린다(처음 것을 더해 모두 3번). 그 뒤에도 기다리는 중에 남는다.
 */
@Service
@RequiredArgsConstructor
public class RefundAccountRequestService {

    public static final int MAX_NOTICES = 3;
    public static final int NOTICE_INTERVAL_DAYS = 7;

    private final OrderRefundTaskRepository refundTaskRepository;
    private final OneToOneInquiryRepository inquiryRepository;
    private final NotificationPublisher publisher;
    private final AdminDuePolicy duePolicy;

    /** 다시 요청 — 송금 대기 건만. 알림 회차를 새로 센다. */
    @Transactional
    public OrderRefundTask request(Long refundTaskId, RefundAccountRequestReason reason, LocalDateTime now) {
        OrderRefundTask task = refundTaskRepository.findWithOrder(refundTaskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_TASK_NOT_FOUND));
        if (!task.isTransferable()) {
            throw new BusinessException(ErrorCode.REFUND_TRANSFER_NOT_PENDING);
        }
        task.requestAccount(reason, now);
        notify(task, reason);
        return task;
    }

    /** 재알림 대상 id — 스케줄러가 건마다 {@link #remind}를 부른다. */
    @Transactional(readOnly = true)
    public List<Long> findReminderTargets(LocalDateTime now, int limit) {
        return refundTaskRepository.findAccountNoticeDue(now.minusDays(NOTICE_INTERVAL_DAYS), MAX_NOTICES,
                PageRequest.of(0, limit));
    }

    /** 알림 한 번 — 아직 보내지 않은 건(처음 요청)도 여기서 보낸다. 조건이 바뀌었으면 false. */
    @Transactional
    public boolean remind(Long refundTaskId, LocalDateTime now) {
        OrderRefundTask task = refundTaskRepository.findWithOrder(refundTaskId).orElse(null);
        boolean due = task != null && task.isTransferable() && task.getAccountNoticeCount() < MAX_NOTICES
                && (task.getAccountLastNoticedAt() == null
                || !task.getAccountLastNoticedAt().isAfter(now.minusDays(NOTICE_INTERVAL_DAYS)))
                && accountReceivedAt(task) == null;
        if (!due) {
            return false;
        }
        if (task.getAccountNoticeCount() == 0 && task.getAccountRequestedAt() == null) {
            task.requestAccount(null, now);
        } else {
            task.noticeAccountAgain(now);
        }
        notify(task, task.getAccountRequestReason());
        return true;
    }

    /** 요청 뒤 계좌를 받은 시각 — 그 환불에 붙은 계좌 안내 문의 가운데 요청 뒤 가장 최근 것. 없으면 null. */
    @Transactional(readOnly = true)
    public LocalDateTime accountReceivedAt(OrderRefundTask task) {
        LocalDateTime basis = task.getAccountRequestedAt() != null ? task.getAccountRequestedAt() : task.getCreatedAt();
        return inquiryRepository.findFirstByRefundTaskIdOrderByIdDesc(task.getId())
                .map(OneToOneInquiry::getCreatedAt)
                .filter(at -> basis == null || !at.isBefore(basis))
                .orElse(null);
    }

    /** 송금 기한(AH-5) — 계좌를 받은 날 + 3영업일. 아직 못 받았으면 null(기다리는 중). */
    @Transactional(readOnly = true)
    public LocalDateTime transferDueAt(OrderRefundTask task) {
        LocalDateTime received = accountReceivedAt(task);
        return received == null ? null : duePolicy.refundDueAt(received);
    }

    /** 다음 자동 알림 시각 — 계좌를 기다리는 송금 건만. 3번을 다 보냈거나 계좌를 받았으면 null. 판정은 {@link #remind}와 같다. */
    @Transactional(readOnly = true)
    public LocalDateTime nextNoticeAt(OrderRefundTask task) {
        if (!task.isTransferable() || task.getAccountNoticeCount() >= MAX_NOTICES || accountReceivedAt(task) != null) {
            return null;
        }
        return task.getAccountLastNoticedAt() == null ? LocalDateTime.now()
                : task.getAccountLastNoticedAt().plusDays(NOTICE_INTERVAL_DAYS);
    }

    private void notify(OrderRefundTask task, RefundAccountRequestReason reason) {
        String title = String.format("%,d원을 보내 드릴 환불계좌를 알려 주세요", task.getRefundAmount() == null ? 0 : task.getRefundAmount());
        publisher.publish(NotificationCommand.toUser(task.getOrder().getUser().getId(), NotificationType.REFUND_ACCOUNT_REQUESTED)
                .actorType(NotificationActorType.SYSTEM)
                .title(title)
                .emphasis(reason == null ? null : reason.getLabel())
                .targetType(NotificationTargetType.ORDER_GROUP).targetId(task.getDeliveryGroup().getId())
                .dedupKey("REFUND_ACCOUNT:" + task.getId() + ":" + task.getAccountNoticeCount() + ":"
                        + task.getAccountLastNoticedAt())
                .build());
    }
}
