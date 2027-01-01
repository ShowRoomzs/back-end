package showroomz.api.admin.broadcast.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import showroomz.api.admin.thread.service.AdminThreadAccess;
import showroomz.api.common.attachment.service.MessageAttachmentService;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageAttachment;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.entity.OperatorBroadcast;
import showroomz.domain.message.entity.OperatorBroadcastAttachment;
import showroomz.domain.message.entity.OperatorBroadcastRecipient;
import showroomz.domain.message.repository.MessageAttachmentRepository;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.repository.OperatorBroadcastAttachmentRepository;
import showroomz.domain.message.repository.OperatorBroadcastRecipientRepository;
import showroomz.domain.message.repository.OperatorBroadcastRepository;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.service.MessageThreadService.SendResult;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.global.config.NotificationAsyncConfig;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 전체 메시지 나누어 보내기(68 계획 · AJ-52 ③) — 받는 채널마다 트랜잭션 하나다. 화면을 닫거나 서버가 다시 시작돼도 남은 곳은 배치가
 * 이어서 보낸다. 받는 행을 잠그고 보낸 카드의 번호를 적으므로 두 번 보내지 않는다.
 */
@Slf4j
@Component
public class AdminBroadcastSender {

    private static final int CHUNK = 100;
    /** 방금 보낸 것은 보내는 스레드가 아직 돌고 있다 — 이만큼 지나도 남아 있으면 배치가 잇는다. */
    static final Duration RESUME_AFTER = Duration.ofMinutes(2);

    private final OperatorBroadcastRepository broadcasts;
    private final OperatorBroadcastRecipientRepository recipients;
    private final OperatorBroadcastAttachmentRepository attachments;
    private final MessageThreadRepository threads;
    private final MessageThreadService messageThreads;
    private final MessageAttachmentRepository messageAttachments;
    private final MessageAttachmentService storage;
    private final NotificationPublisher notifications;
    private final TransactionTemplate newTransaction;

    public AdminBroadcastSender(OperatorBroadcastRepository broadcasts, OperatorBroadcastRecipientRepository recipients,
                                OperatorBroadcastAttachmentRepository attachments, MessageThreadRepository threads,
                                MessageThreadService messageThreads, MessageAttachmentRepository messageAttachments,
                                MessageAttachmentService storage, NotificationPublisher notifications,
                                PlatformTransactionManager transactionManager) {
        this.broadcasts = broadcasts;
        this.recipients = recipients;
        this.attachments = attachments;
        this.threads = threads;
        this.messageThreads = messageThreads;
        this.messageAttachments = messageAttachments;
        this.storage = storage;
        this.notifications = notifications;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Async(NotificationAsyncConfig.NOTIFICATION_EXECUTOR)
    public void sendAsync(Long broadcastId) {
        send(broadcastId);
    }

    /** 보내다 멈춘 것을 잇는다 — 배치가 부른다. */
    public void resume(LocalDateTime now) {
        recipients.findUnfinishedBroadcastIds(OperatorBroadcastRecipient.MAX_ATTEMPTS, now.minus(RESUME_AFTER)).forEach(this::send);
    }

    /** 아직 보내지 않은 곳에 모두 보낸다. 한 곳이 실패해도 나머지는 보낸다. */
    public void send(Long broadcastId) {
        OperatorBroadcast broadcast = broadcasts.findById(broadcastId).orElse(null);
        if (broadcast == null) {
            return;
        }
        List<OperatorBroadcastAttachment> files = attachments.findByBroadcastIdOrderBySortOrderAsc(broadcastId);
        long cursor = 0;
        List<Long> ids;
        while (!(ids = recipients.findUnsentIds(broadcastId, OperatorBroadcastRecipient.MAX_ATTEMPTS, cursor,
                PageRequest.of(0, CHUNK))).isEmpty()) {
            for (Long id : ids) {
                try {
                    newTransaction.executeWithoutResult(status -> deliver(id, broadcast, files));
                } catch (RuntimeException e) {
                    log.warn("전체 메시지 전송 실패 - broadcastId: {}, recipientId: {}", broadcastId, id, e);
                    newTransaction.executeWithoutResult(status -> recipients.findByIdForUpdate(id)
                            .ifPresent(OperatorBroadcastRecipient::failed));
                }
            }
            cursor = ids.get(ids.size() - 1);
        }
    }

    private void deliver(Long recipientId, OperatorBroadcast broadcast, List<OperatorBroadcastAttachment> files) {
        OperatorBroadcastRecipient recipient = recipients.findByIdForUpdate(recipientId).orElse(null);
        if (recipient == null || !recipient.isUnsent()) {
            return;
        }
        MessageThread thread = threads.findWithPartiesById(recipient.getThreadId()).orElse(null);
        if (thread == null || !AdminThreadAccess.memberStatusOf(thread).isWritable()) {
            // 보내는 사이에 탈퇴했다 — 받은 곳이 아니다.
            recipients.delete(recipient);
            return;
        }
        SendResult result = messageThreads.postBroadcast(thread, broadcast.getSentBy(), "broadcast-" + broadcast.getId(),
                broadcast.getId(), broadcast.getTitle());
        Message card = result.message();
        recipient.sent(card.getId());
        if (!result.created()) {
            return;
        }
        for (int i = 0; i < files.size(); i++) {
            OperatorBroadcastAttachment f = files.get(i);
            messageAttachments.save(MessageAttachment.shared(card, ParticipantType.ADMIN, broadcast.getSentBy(),
                    f.getAttachmentType(), f.getS3Key(), storage.buildFileUrl(f.getS3Key()), f.getOriginalName(), f.getExtension(),
                    f.getContentType(), f.getSizeBytes(), i));
        }
        NotificationCommand.NotificationCommandBuilder notice = recipient.getParty() == ParticipantType.SELLER
                ? NotificationCommand.toSeller(thread.getConnection().getMarket().getId(), NotificationType.OPERATOR_BROADCAST)
                : NotificationCommand.toCreator(thread.getConnection().getCreator().getId(), NotificationType.OPERATOR_BROADCAST);
        notifications.publish(notice.actorType(NotificationActorType.OPERATOR).title(broadcast.getTitle()).body("운영팀 공지")
                .targetType(NotificationTargetType.THREAD).targetId(thread.getId()).targetSub(String.valueOf(card.getId())).build());
    }
}
