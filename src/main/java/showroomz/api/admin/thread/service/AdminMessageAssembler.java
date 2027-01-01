package showroomz.api.admin.thread.service;

import showroomz.api.admin.thread.dto.AdminThreadDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.admin.thread.dto.AdminThreadDto.Card;
import showroomz.api.admin.thread.dto.AdminThreadDto.CardAction;
import showroomz.api.admin.thread.dto.AdminThreadDto.CardDetail;
import showroomz.api.admin.thread.dto.AdminThreadDto.MessageItem;
import showroomz.api.common.attachment.dto.AttachmentSummary;
import showroomz.api.common.attachment.service.MessageAttachmentService;
import showroomz.api.common.thread.dto.MessageCardResponse;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.service.OperatorChannelService;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageAttachment;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageAttachmentRepository;
import showroomz.domain.message.service.MessageCardReader.AdjustmentCard;
import showroomz.domain.message.service.MessageCardReader;
import showroomz.domain.message.service.MessageCardReader.CardView;
import showroomz.domain.message.type.MessageCardActionState;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.ParticipantType;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 어드민 메시지 응답 조립(36 설계 3-5 · 4절) — 운영자 이름이 붙는 유일한 지점이다.
 *
 * <p>이름은 페이지의 운영자 id 집합을 한 번에 읽는다(메시지당 조회 금지). 현재 이름이다 — 스냅샷하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AdminMessageAssembler {

    private final MessageAttachmentRepository attachments;
    private final MessageAttachmentService attachmentService;
    private final MessageCardReader cardReader;
    private final SellerRepository sellers;
    private final showroomz.api.common.thread.service.ThreadRequestComposer requestComposer;

    public List<MessageItem> assemble(MessageThread thread, List<Message> messages) {
        if (messages.isEmpty()) {
            return List.of();
        }
        Map<Long, List<AttachmentSummary>> attachmentsByMessage = loadAttachments(messages);
        Map<Long, CardView> cards = cardReader.read(messages);
        Map<Long, String> operatorNames = loadOperatorNames(messages, cards);
        Map<Long, showroomz.api.common.thread.dto.MessageRequestInfo.ReplyTo> replyTos = requestComposer.replyTos(messages);
        return messages.stream()
                .map(m -> toItem(m, senderNameOf(m, thread), attachmentsByMessage.getOrDefault(m.getId(), List.of()),
                        cards.get(m.getId()), operatorNames, replyTos.get(m.getId())))
                .toList();
    }

    public MessageItem assembleOne(MessageThread thread, Message message) {
        return assemble(thread, List.of(message)).get(0);
    }

    /**
     * 상대 말풍선의 이름 — 보낸 쪽으로 정한다(브랜드명 · 쇼룸명). 운영팀 채널은 상대가 한 명이라 회원 이름과 같고,
     * 이슈 스레드 · 쌍 스레드는 두 당사자를 가른다(44 이슈 스레드 설계서 4-4).
     */
    private static String senderNameOf(Message m, MessageThread thread) {
        Connection connection = thread.getConnection();
        return switch (m.getSenderType()) {
            case SELLER -> connection.getMarket() == null ? null : connection.getMarket().getMarketName();
            case CREATOR -> connection.getCreator() == null ? null : connection.getCreator().getShowroomName();
            case ADMIN -> null;
        };
    }

    private MessageItem toItem(Message m, String senderName, List<AttachmentSummary> attachmentSummaries,
                               CardView card, Map<Long, String> operatorNames,
                               showroomz.api.common.thread.dto.MessageRequestInfo.ReplyTo replyTo) {
        boolean byOperator = m.getSenderType() == ParticipantType.ADMIN;
        boolean systemSender = byOperator && isSystemOperator(m.getSenderId());
        boolean bubbleByOperator = byOperator && !m.isCard();
        return new MessageItem(m.getId(), m.getMessageType(), m.getSenderType(),
                bubbleByOperator,
                byOperator ? null : senderName,
                bubbleByOperator ? operatorNames.get(m.getSenderId()) : null,
                bubbleByOperator && (m.isAutoNotice() || systemSender),
                m.getContent(), attachmentSummaries, toCard(card, operatorNames), m.getCreatedAt(),
                toRequest(m, operatorNames), replyTo);
    }

    /** 요청 이름 · 대상과 완료 표시(68 계획 AJ-51) — 「08.14 10:40에 계약을 취소함 · 김운영」. */
    private static AdminThreadDto.Request toRequest(Message m, Map<Long, String> operatorNames) {
        if (!m.isRequest()) {
            return null;
        }
        return new AdminThreadDto.Request(m.getRequestType(), m.getRequestType().getLabel(), m.getTargetType(), m.getTargetId(),
                m.getTargetName(), m.getTargetNumber(), m.getRequestCompletedAt() == null ? null
                : new AdminThreadDto.RequestCompletion(m.getRequestCompletion(), m.getRequestCompletedAt(),
                        nameOf(m.getRequestCompletedBy(), operatorNames), m.getRequestResult(), m.getRequestAnswerMessageId()));
    }

    private Card toCard(CardView view, Map<Long, String> operatorNames) {
        if (view == null) {
            return null;
        }
        AdjustmentCard adjustment = view.adjustment();
        if (adjustment != null) {
            // 정산 조정 카드 — 당사자 화면과 같은 사실 · 운영자는 답하지 않는다(respondable 항상 false · 조치자 이름 없음).
            CardAction action = adjustment.actionState() == null ? null
                    : new CardAction(MessageCardResponse.ADJUSTMENT_RESPOND, adjustment.actionState(), false,
                    adjustment.respondedAt(), null, null, adjustment.resultLabel(), false);
            return new Card(view.cardType(), view.title(), view.tone(), view.contractId(), view.contractNumber(),
                    view.groupBuyTitle(), new CardDetail(null, null, null, null, null, null, null,
                    MessageCardResponse.AdjustmentDetail.of(adjustment.snapshot(), view.cardType()), null, null), action, null);
        }
        if (view.event() != null) {
            return new Card(view.cardType(), view.title(), view.tone(), null, null, null,
                    new CardDetail(null, null, null, null, null, null, null, null, null, null), null,
                    MessageCardResponse.EventDetail.of(view.event(), null));
        }
        if (view.connectionRequest() != null || view.proposalSend() != null || view.proposalState() != null) {
            // 연결 요청 수락 첫 카드 · 제안서 카드(61 설계서 5-6) — 어드민은 제목만 읽기 전용으로 본다(버튼 없음 · 내용은 당사자 대화).
            return new Card(view.cardType(), view.title(), view.tone(), null, null, null,
                    new CardDetail(null, null, null, null, null, null, null, null, null, null), null, null);
        }
        boolean resend = view.cardType() == MessageCardType.CONTRACT_RESEND_REQUEST;
        CardDetail detail = resend
                ? new CardDetail(view.requesterType(), view.requesterName(), view.requestedAt(), null, null, null, null,
                        null, null, null)
                : view.notice() != null
                ? new CardDetail(view.requesterType(), view.requesterName(), view.requestedAt(), view.reasonLabel(),
                        view.processedAt(), nameOf(view.processedBy(), operatorNames), null, null, null,
                        MessageCardResponse.NoticeDetail.of(view.notice(), view.groupBuyState()))
                : view.product() != null
                ? new CardDetail(null, null, null, null, view.processedAt(), nameOf(view.processedBy(), operatorNames), null, null,
                        null, null, MessageCardResponse.ProductDetail.of(view.product()), null, null)
                : view.inquiryCheck() != null
                ? new CardDetail(null, null, null, null, null, null, null, null, null, null, null,
                        MessageCardResponse.InquiryCheckDetail.of(view.inquiryCheck(), true), null)
                : view.broadcast() != null
                ? new CardDetail(null, null, null, null, view.processedAt(), nameOf(view.processedBy(), operatorNames), null, null,
                        null, null, null, null, new MessageCardResponse.BroadcastDetail(view.broadcast().broadcastId(),
                        view.broadcast().content()))
                : new CardDetail(null, null, null, view.reasonLabel(), view.processedAt(),
                        nameOf(view.processedBy(), operatorNames), true, null,
                        MessageCardResponse.SanctionDetail.of(view.sanction(), view.processedAt()), null);
        CardAction action = view.actionState() == null ? null
                : new CardAction(MessageCardResponse.RESEND_NOTICE, view.actionState(),
                        view.actionState() == MessageCardActionState.PENDING,
                        view.doneAt(), nameOf(view.doneBy(), operatorNames), view.noticeMessageId(), null, false);
        return new Card(view.cardType(), view.title(), view.tone(), view.contractId(), view.contractNumber(),
                view.groupBuyTitle(), detail, action, null);
    }

    private Map<Long, String> loadOperatorNames(List<Message> messages, Map<Long, CardView> cards) {
        Set<Long> ids = new HashSet<>();
        for (Message m : messages) {
            if (m.getSenderType() == ParticipantType.ADMIN && !isSystemOperator(m.getSenderId())) {
                ids.add(m.getSenderId());
            }
            if (m.getRequestCompletedBy() != null) {
                ids.add(m.getRequestCompletedBy());
            }
        }
        for (CardView card : cards.values()) {
            if (card.doneBy() != null) ids.add(card.doneBy());
            if (card.processedBy() != null) ids.add(card.processedBy());
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (Seller seller : sellers.findAllById(ids)) {
            names.put(seller.getId(), seller.getName());
        }
        return names;
    }

    private static String nameOf(Long operatorId, Map<Long, String> operatorNames) {
        return operatorId == null ? null : operatorNames.get(operatorId);
    }

    /** 가입 안내처럼 개별 운영자가 아니라 시스템이 운영팀 이름으로 보낸 메시지. */
    private static boolean isSystemOperator(Long senderId) {
        return senderId == null || senderId == OperatorChannelService.SYSTEM_OPERATOR_ID;
    }

    private Map<Long, List<AttachmentSummary>> loadAttachments(List<Message> messages) {
        List<Long> messageIds = messages.stream().map(Message::getId).toList();
        return attachments.findByMessage_IdInOrderBySortOrderAsc(messageIds).stream()
                .collect(Collectors.groupingBy(
                        a -> a.getMessage().getId(),
                        Collectors.collectingAndThen(
                                Collectors.toList(),
                                list -> list.stream()
                                        .sorted(Comparator.comparing(MessageAttachment::getSortOrder,
                                                Comparator.nullsLast(Comparator.naturalOrder())))
                                        .map(attachmentService::toSummary)
                                        .toList())));
    }
}
