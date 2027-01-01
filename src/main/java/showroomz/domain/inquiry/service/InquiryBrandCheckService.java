package showroomz.domain.inquiry.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.service.OperatorChannelService;
import showroomz.domain.inquiry.entity.InquiryBrandCheck;
import showroomz.domain.inquiry.entity.OneToOneInquiry;
import showroomz.domain.inquiry.repository.InquiryBrandCheckRepository;
import showroomz.domain.inquiry.type.InquiryBrandCheckCloseReason;
import showroomz.domain.inquiry.type.InquiryBrandCheckState;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.type.MarketStatus;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.entity.MessageContext;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.service.MessageThreadService;
import showroomz.domain.message.service.MessageThreadService.SendResult;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.order.entity.Order;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.OrderRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 소비자 1:1 문의를 브랜드에 확인(68 계획 · AJ-28 · AK-44) — 그 브랜드의 운영팀 채널에 「소비자 문의 확인」 카드를 보내고, 카드에서 쓴 답을
 * 문의에 붙인다. 소비자의 이름 · 연락처는 카드에 담지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class InquiryBrandCheckService {

    private final InquiryBrandCheckRepository checks;
    private final InquiryHandlingDeadlineService deadlineService;
    private final OrderRepository orders;
    private final OrderProductRepository orderProducts;
    private final OperatorChannelService operatorChannels;
    private final MessageThreadService messageThreads;
    private final MessageRepository messages;
    private final NotificationPublisher notifications;

    /**
     * 확인 요청 — 답변 기한이 접수 + 3영업일로 늘고, 소비자에게 확인 중이라고 알린다.
     *
     * @param inquiry 호출자가 잠근 문의
     */
    public InquiryBrandCheck request(OneToOneInquiry inquiry, Long marketId, String content, Long operatorId, LocalDateTime now) {
        if (!requestable(inquiry)) {
            throw new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_NOT_ALLOWED);
        }
        if (checks.existsByInquiryId(inquiry.getId())) {
            throw new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_ALREADY_REQUESTED);
        }
        Order order = orders.findById(inquiry.getOrderId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_NOT_ALLOWED));
        List<OrderProduct> lines = orderProducts.findByOrderIdsWithGroup(List.of(order.getId())).stream()
                .filter(p -> p.getDeliveryGroup() != null && p.getDeliveryGroup().getMarket().getId().equals(marketId)).toList();
        if (lines.isEmpty()) {
            throw new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_MARKET_INVALID);
        }
        Market market = lines.get(0).getDeliveryGroup().getMarket();
        if (market.getStatus() == MarketStatus.WITHDRAWN) {
            throw new BusinessException(ErrorCode.THREAD_READ_ONLY);
        }

        MessageThread channel = operatorChannels.requireMarketChannel(market);
        InquiryBrandCheck check = checks.saveAndFlush(InquiryBrandCheck.request(inquiry.getId(), marketId, order.getId(),
                channel.getId(), content, operatorId, now));
        String groupBuyTitle = lines.stream().map(p -> titleOf(p.getDeliveryGroup())).filter(Objects::nonNull).findFirst().orElse(null);
        Message card = messageThreads.postSystemCard(channel, ParticipantType.ADMIN, operatorId, "inquiry-check-" + check.getId(),
                MessageCardType.CONSUMER_INQUIRY_CHECK, MessageRefType.INQUIRY_BRAND_CHECK, check.getId(),
                MessageCardPayload.inquiryCheck(new MessageCardPayload.InquiryCheckCard(inquiry.getId(), order.getOrderNumber(),
                        groupBuyTitle, lines.stream().map(p -> new MessageCardPayload.InquiryCheckItem(p.getDeliveryGroup().getId(),
                        p.getProductName(), p.getOptionName(), p.getQuantity())).toList(), content))).message();
        check.attachCard(card.getId());
        // 목록 미리보기는 「소비자 문의 확인 · ORD-24162」.
        channel.recordLastMessage(MessageCardType.CONSUMER_INQUIRY_CHECK.getTitle() + " · " + order.getOrderNumber(),
                card.getCreatedAt(), ParticipantType.ADMIN);

        inquiry.markBrandCheckRequested(now);
        deadlineService.noticeInProgress(inquiry, now);
        notifications.publish(NotificationCommand.toSeller(marketId, NotificationType.CONSUMER_INQUIRY_CHECK)
                .actorType(NotificationActorType.OPERATOR).title("소비자 문의를 확인해 주세요")
                .body((groupBuyTitle == null ? lines.get(0).getProductName() : groupBuyTitle) + " · 주문 1건")
                .targetType(NotificationTargetType.THREAD).targetId(channel.getId()).targetSub(String.valueOf(card.getId())).build());
        return check;
    }

    /** 주문이 연결된 답변 대기 문의만 — 반려 이의는 반품·교환에서, 정지 소명은 회원 관리에서 판단한다. */
    public static boolean requestable(OneToOneInquiry inquiry) {
        return !inquiry.isAnswered() && inquiry.getOrderId() != null && inquiry.getClaimId() == null && !inquiry.isSanctionAppeal();
    }

    /**
     * 카드의 [답변 쓰기] — 답은 채널에 브랜드의 글로 남고 문의에도 붙는다. 한 번만 된다.
     *
     * @return 그 글이 「소비자 문의 확인」 카드가 아니면 비어 있다(다른 카드에 답한 보통 글이다)
     */
    public Optional<SendResult> answer(MessageThread thread, Long marketId, Long cardMessageId, String clientMessageId,
                                       String content, List<Long> attachmentIds, LocalDateTime now) {
        Message card = messages.findById(cardMessageId)
                .filter(m -> m.getThread().getId().equals(thread.getId()) && m.getCardType() == MessageCardType.CONSUMER_INQUIRY_CHECK)
                .orElse(null);
        if (card == null) {
            return Optional.empty();
        }
        InquiryBrandCheck check = checks.findByIdForUpdate(card.getRefId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_CLOSED));
        // 재전송은 먼저 저장된 답을 그대로 받는다.
        Message sent = messages.findByThreadAndClientMessageId(thread, clientMessageId).orElse(null);
        if (sent != null) {
            return Optional.of(new SendResult(sent, false));
        }
        if (check.getState() == InquiryBrandCheckState.ANSWERED) {
            throw new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_ALREADY_ANSWERED);
        }
        if (check.getState() == InquiryBrandCheckState.CLOSED) {
            throw new BusinessException(ErrorCode.INQUIRY_BRAND_CHECK_CLOSED);
        }
        String answer = content == null ? "" : content.trim();
        if (answer.isEmpty()) {
            throw new BusinessException(ErrorCode.MESSAGE_EMPTY);
        }
        if (answer.length() > InquiryBrandCheck.MAX_LENGTH || (attachmentIds != null && !attachmentIds.isEmpty())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "답변은 첨부 없이 1,000자까지 쓸 수 있어요.");
        }
        SendResult result = messageThreads.sendMessage(thread, ParticipantType.SELLER, marketId, clientMessageId, answer, null,
                MessageContext.replyTo(cardMessageId));
        check.answer(answer, result.message().getId(), now);
        return Optional.of(result);
    }

    /** 운영자가 소비자에게 답했다 — 기다리던 카드를 닫고 안 읽음에서 뺀다. 새 알림은 보내지 않는다. */
    public void closeByConsumerAnswer(Long inquiryId, LocalDateTime now) {
        close(inquiryId, InquiryBrandCheckCloseReason.CONSUMER_ANSWERED, now);
    }

    /** 소비자가 문의를 지웠다 — 더 확인할 것이 없다. */
    public void closeByDeletion(Long inquiryId, LocalDateTime now) {
        close(inquiryId, InquiryBrandCheckCloseReason.INQUIRY_DELETED, now);
    }

    private void close(Long inquiryId, InquiryBrandCheckCloseReason reason, LocalDateTime now) {
        checks.findByInquiryIdForUpdate(inquiryId).filter(c -> c.close(reason, now))
                .flatMap(c -> messages.findById(c.getMessageId())).ifPresent(Message::markNotActionable);
    }

    private static String titleOf(OrderDeliveryGroup group) {
        return group.getGroupBuy() == null || group.getGroupBuy().getContract() == null ? null
                : group.getGroupBuy().getContract().getTitle();
    }
}
