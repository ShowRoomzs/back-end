package showroomz.api.admin.thread.service;

import showroomz.api.admin.thread.dto.AdminThreadDto.AwaitingState;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.message.entity.MessageContext;
import showroomz.domain.message.service.OperatorChannelRequests;
import showroomz.global.error.exception.DetailedBusinessException;
import java.util.HashMap;
import java.util.Map;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.service.NotificationCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.thread.dto.AdminThreadDto.MessageItem;
import showroomz.api.admin.thread.dto.AdminThreadDto.ResendNoticeResponse;
import showroomz.api.admin.thread.dto.AdminThreadDto.SendRequest;
import showroomz.api.common.attachment.dto.AttachmentDownloadResponse;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.attachment.dto.CompleteAttachmentRequest;
import showroomz.api.common.attachment.dto.PresignRequest;
import showroomz.api.common.attachment.dto.PresignResponse;
import showroomz.api.common.attachment.service.MessageAttachmentService;
import showroomz.domain.contract.entity.ContractResendRequest;
import showroomz.domain.contract.repository.ContractResendRequestRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageAttachment;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 소통 스레드 쓰기(36 설계 3-6 ~ 3-8 · 5-2).
 *
 * <p>운영자가 카드를 직접 만드는 길은 없다 — 카드는 계약 관리의 흐름에서만 생긴다(「같은 조치를 두 화면에서 만들지 않는다」).
 * 이 화면이 카드에 하는 일은 [재발송 완료 알림 보내기] 하나다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminThreadCommandService {

    /**
     * 재발송 완료 자동 안내(§36-5) — 매번 손으로 쓰지 않고, 사람마다 문구가 달라지지 않는다.
     * 문구 확정 · 관리 위치(고정 / 설정에서 수정)는 §36-9 B-11 미결이라 상수로 둔다.
     */
    static final String RESEND_NOTICE_MESSAGE =
            "서명 안내를 다시 보냈어요. 메일함(스팸함 포함)과 문자를 확인해 주세요.";
    private static final String RESEND_NOTICE_KEY = "resend-notice-%d";

    private final AdminThreadAccess access;
    private final MessageThreadService messageThreadService;
    private final MessageRepository messages;
    private final MessageAttachmentService attachmentService;
    private final ContractResendRequestRepository resendRequests;
    private final AdminMessageAssembler messageAssembler;
    private final NotificationPublisher notificationPublisher;
    private final OperatorChannelRequests channelRequests;
    private final AdminThreadQueryService queries;

    public record SendOutcome(MessageItem item, boolean created) {
    }

    /** 운영자 말풍선 — 작성 운영자는 내부 감사용으로 저장되고 상대에게는 「SHOWROOMZ 운영팀」으로만 나간다(§36-4). */
    public SendOutcome send(Long threadId, Long operatorId, SendRequest request) {
        access.operatorName(operatorId);
        MessageThread thread = access.requireWritableChannel(threadId);
        // 재전송은 먼저 저장된 메시지를 그대로 받는다 — 자기가 완료한 요청을 「이미 답변한 요청」으로 보지 않게 요청 검사보다 앞에 둔다.
        Message sent = messages.findByThreadAndClientMessageId(thread, request.clientMessageId()).orElse(null);
        if (sent != null) {
            return new SendOutcome(messageAssembler.assembleOne(thread, sent), false);
        }
        Message answered = request.replyToMessageId() == null ? null : requireUnansweredRequest(thread, request.replyToMessageId());
        String requestLabel = answered == null ? null : answered.getRequestType().getLabel();
        LocalDateTime now = LocalDateTime.now();
        Message reply = messageThreadService.sendMessage(thread, ParticipantType.ADMIN, operatorId, request.clientMessageId(),
                request.content(), request.attachmentIds(), MessageContext.replyTo(request.replyToMessageId())).message();
        if (answered != null) {
            // 첨부를 붙이면 영속성 컨텍스트가 비워진다 — 요청 행을 다시 읽어(이미 잠갔다) 완료로 바꾼다.
            channelRequests.answered(thread.getId(), answered.getId(), reply.getId(), operatorId, now);
        }
        notifyReply(thread, reply.getId(), requestLabel == null ? "운영팀 채널" : requestLabel);
        return new SendOutcome(messageAssembler.assembleOne(thread, reply), true);
    }

    /** 답하려는 요청 — 다른 운영자가 먼저 답했으면 그 답변 · 운영자 · 시각을 돌려주고 저장하지 않는다(68 계획 AJ-51 ③). */
    private Message requireUnansweredRequest(MessageThread thread, Long messageId) {
        Message request = messages.findInThreadForUpdate(messageId, thread.getId()).filter(Message::isRequest)
                .orElseThrow(() -> new BusinessException(ErrorCode.MESSAGE_REPLY_TARGET_INVALID));
        if (request.getRequestAnswerMessageId() != null) {
            Message answer = messages.findById(request.getRequestAnswerMessageId()).orElse(null);
            Map<String, Object> details = new HashMap<>();
            details.put("answer", answer == null ? null : messageAssembler.assembleOne(thread, answer));
            throw new DetailedBusinessException(ErrorCode.MESSAGE_REQUEST_ALREADY_ANSWERED, details);
        }
        return request;
    }

    /** 「운영팀이 답변했어요」(68 계획 AK-48 ①) — 브랜드 · 인플루언서 모두. 보조 줄은 답한 요청 이름, 없으면 「운영팀 채널」. */
    private void notifyReply(MessageThread thread, Long messageId, String body) {
        boolean brand = thread.getConnection().getType() == ConnectionType.OPERATOR_MARKET;
        notificationPublisher.publish((brand
                ? NotificationCommand.toSeller(thread.getConnection().getMarket().getId(), NotificationType.OPERATOR_CHANNEL_REPLY)
                : NotificationCommand.toCreator(thread.getConnection().getCreator().getId(), NotificationType.OPERATOR_CHANNEL_REPLY))
                .actorType(NotificationActorType.OPERATOR).title("운영팀이 답변했어요").body(body)
                .targetType(NotificationTargetType.THREAD).targetId(thread.getId()).targetSub(String.valueOf(messageId)).build());
    }

    /** [확인 완료](68 계획 AJ-50 ④) — 답하지 않아도 되는 글을 「답할 것」에서 뺀다. 탈퇴 회원의 채널도 된다. */
    public AwaitingState confirm(Long threadId, Long operatorId, Long lastMessageId) {
        access.operatorName(operatorId);
        MessageThread thread = access.requireOperatorChannel(threadId);
        channelRequests.confirm(thread, lastMessageId, operatorId, LocalDateTime.now());
        return queries.awaitingState(threadId);
    }

    /** [확인 취소]. */
    public AwaitingState cancelConfirm(Long threadId, Long operatorId) {
        access.operatorName(operatorId);
        channelRequests.cancelConfirm(access.requireOperatorChannel(threadId));
        return queries.awaitingState(threadId);
    }

    /**
     * 누가 열든 운영팀의 읽음 위치가 앞으로 간다(0-5). 이슈 쌍의 1:1 스레드는 no-op 이다 — PAIR 스레드에 운영팀 참가자 행을
     * 두지 않는다(44 이슈 스레드 설계서 4-5 · 13-14 §13-4 모니터링 열람 규칙).
     */
    public void markRead(Long threadId) {
        MessageThread thread = access.requireReadable(threadId);
        if (AdminThreadAccess.isPairThread(thread)) {
            return;
        }
        messageThreadService.markReadByOperatorTeam(thread);
    }

    public PresignResponse presign(Long threadId, Long operatorId, PresignRequest request) {
        access.operatorName(operatorId);
        MessageThread thread = access.requireWritableChannel(threadId);
        return attachmentService.createPresignedUpload(thread, ParticipantType.ADMIN, operatorId, request);
    }

    public AttachmentSummary completeUpload(Long attachmentId, Long operatorId, CompleteAttachmentRequest request) {
        return attachmentService.completeUpload(ParticipantType.ADMIN, operatorId, attachmentId,
                request.getDurationSeconds());
    }

    /**
     * 다운로드 URL 일괄 발급(파트너센터 · 스튜디오와 같은 규칙) — 첨부가 속한 스레드를 열람할 수 있는지로 판정한다
     * (운영팀 채널 · 이슈 스레드 · 사유를 골라 연 브랜드 · 인플루언서 스레드 — 근거 자료는 말풍선 첨부에 있다 §42-1).
     * 상대가 보낸 첨부도 받을 수 있어야 한다. 하나라도 안 되면 전체를 거절한다.
     */
    @Transactional(readOnly = true)
    public List<AttachmentDownloadResponse> download(List<Long> attachmentIds, Long operatorId) {
        List<MessageAttachment> targets = attachmentService.loadForDownload(attachmentIds);
        targets.stream()
                .map(attachment -> attachment.getThread().getId())
                .distinct()
                .forEach(threadId -> access.requireContentReadable(threadId, operatorId));
        return attachmentService.createDownloadUrls(targets, ParticipantType.ADMIN, operatorId);
    }

    /**
     * [재발송 완료 알림 보내기](36 설계 5-2) — <b>전송과 카드 상태 전환이 한 번에 일어난다.</b>
     *
     * <p>요청 행을 잠그고 들어간다. 운영자 둘이 동시에 눌러도 뒤쪽은 이미 처리된 행을 보고, 오류가 아니라
     * 굳은 카드 상태(누가 · 언제)를 받는다 — 화면이 같은 결과로 수렴하면 되고 운영자가 할 일이 없다.
     *
     * <p>이 버튼은 「보냈다」는 운영자의 신고다. 모두싸인 API를 쓰지 않아 실제 재발송을 검증하지 못한다.
     * 계약 상태도, 계약 이력도 바꾸지 않는다(2026.09.28 확정 — 계약 관리에 처리 기록 없음).
     */
    public ResendNoticeResponse sendResendNotice(Long threadId, Long messageId, Long operatorId) {
        access.operatorName(operatorId);
        MessageThread thread = access.requireOperatorChannel(threadId);
        Message card = messages.findById(messageId)
                .filter(m -> m.getThread().getId().equals(thread.getId()))
                .filter(m -> m.isCard() && m.getCardType() == MessageCardType.CONTRACT_RESEND_REQUEST)
                .orElseThrow(() -> new BusinessException(ErrorCode.MESSAGE_CARD_NOT_FOUND));
        ContractResendRequest request = resendRequests.findForNotice(card.getRefId())
                .orElseThrow(() -> new BusinessException(ErrorCode.MESSAGE_CARD_NOT_FOUND));

        if (request.isHandled()) {
            Message notice = request.getNoticeMessageId() == null ? null
                    : messages.findById(request.getNoticeMessageId()).orElse(null);
            return new ResendNoticeResponse(true, messageAssembler.assembleOne(thread, card),
                    notice == null ? null : messageAssembler.assembleOne(thread, notice));
        }
        // 서명 단계를 벗어난 계약에는 다시 보낼 안내가 없다 — 「다시 보냈다」는 거짓 안내를 막는다.
        if (request.getContract().getStatus() != ContractStatus.SIGNING) {
            throw new BusinessException(ErrorCode.CONTRACT_STATUS_CONFLICT);
        }
        if (!AdminThreadAccess.memberStatusOf(thread).isWritable()) {
            throw new BusinessException(ErrorCode.THREAD_READ_ONLY);
        }

        Message notice = messageThreadService.sendAutoNotice(thread, ParticipantType.ADMIN, operatorId,
                RESEND_NOTICE_KEY.formatted(request.getId()), RESEND_NOTICE_MESSAGE).message();
        request.markNotified(operatorId, notice.getId(), LocalDateTime.now());
        channelRequests.answered(thread.getId(), card.getId(), notice.getId(), operatorId, LocalDateTime.now());
        resendRequests.flush();
        return new ResendNoticeResponse(false, messageAssembler.assembleOne(thread, card),
                messageAssembler.assembleOne(thread, notice));
    }
}
