package showroomz.api.common.thread.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.thread.dto.MessageRequestInfo;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.entity.GroupBuy;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.inquiry.repository.ProductInquiryRepository;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageContext;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.service.MessageCardReader;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.order.repository.OrderClaimRepository;
import showroomz.domain.post.repository.PostRepository;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 브랜드 · 인플루언서가 운영팀 채널로 보내는 글의 요청 이름 · 대상 · 답한 카드(68 계획 3-17 · AJ-51)를 검사해 저장할 값으로 바꾼다.
 * 파트너센터와 스튜디오가 같이 쓴다. 대상이 그 회원의 것이 아니면 있는지도 알려 주지 않는다(400 하나).
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ThreadRequestComposer {

    /** 회원이 그 카드에 답할 수 있는 카드 */
    private static final Set<MessageCardType> REPLYABLE_CARDS = EnumSet.of(MessageCardType.CONTRACT_CLOSE_CONSENT_REQUEST,
            MessageCardType.GROUP_BUY_SUSPENSION_NOTICE, MessageCardType.ACCOUNT_SUSPENDED);

    private final MessageRepository messages;
    private final MessageCardReader cardReader;
    private final ProductRepository products;
    private final ProductInquiryRepository productInquiries;
    private final ContractRepository contracts;
    private final GroupBuyRepository groupBuys;
    private final OrderClaimRepository claims;
    private final PostRepository posts;

    /** @param memberId 브랜드는 마켓 id, 인플루언서는 크리에이터 id */
    public MessageContext compose(MessageThread thread, ParticipantType member, Long memberId, MessageRequestType requestType,
                                  MessageTargetType targetType, Long targetId, Long replyToMessageId) {
        if (requestType == null && targetType == null && targetId == null && replyToMessageId == null) {
            return MessageContext.NONE;
        }
        if (!thread.isOperatorChannel() || (requestType != null && replyToMessageId != null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        if (replyToMessageId != null) {
            messages.findById(replyToMessageId)
                    .filter(m -> m.getThread().getId().equals(thread.getId()) && REPLYABLE_CARDS.contains(m.getCardType()))
                    .orElseThrow(() -> new BusinessException(ErrorCode.MESSAGE_REPLY_TARGET_INVALID));
            return MessageContext.replyTo(replyToMessageId);
        }
        if (requestType == null || requestType.isServerOnly() || (targetType == null) != (targetId == null)) {
            throw new BusinessException(ErrorCode.MESSAGE_REQUEST_TARGET_INVALID);
        }
        if (targetType == null) {
            return MessageContext.request(requestType, null, null, null, null);
        }
        if (!requestType.getTargetTypes().contains(targetType)) {
            throw new BusinessException(ErrorCode.MESSAGE_REQUEST_TARGET_INVALID);
        }
        Target target = find(targetType, targetId, member == ParticipantType.SELLER, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.MESSAGE_REQUEST_TARGET_INVALID));
        return MessageContext.request(requestType, targetType, targetId, target.name(), target.number());
    }

    /** 답한 글 위에 붙는 이름 — 메시지 id → 답한 요청 · 카드. */
    public Map<Long, MessageRequestInfo.ReplyTo> replyTos(Collection<Message> page) {
        List<Long> ids = page.stream().map(Message::getReplyToMessageId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<Message> targets = messages.findAllById(ids);
        Map<Long, MessageCardReader.CardView> cards = cardReader.read(targets);
        Map<Long, MessageRequestInfo.ReplyTo> byTarget = new HashMap<>();
        for (Message target : targets) {
            MessageCardReader.CardView card = cards.get(target.getId());
            String label = target.getRequestType() != null ? target.getRequestType().getLabel()
                    : card != null ? card.title() : null;
            byTarget.put(target.getId(), new MessageRequestInfo.ReplyTo(target.getId(), label,
                    card != null && card.inquiryCheck() != null && card.inquiryCheck().snapshot() != null
                            ? card.inquiryCheck().snapshot().orderNumber() : target.getTargetName()));
        }
        Map<Long, MessageRequestInfo.ReplyTo> result = new HashMap<>();
        for (Message m : page) {
            if (m.getReplyToMessageId() != null && byTarget.containsKey(m.getReplyToMessageId())) {
                result.put(m.getId(), byTarget.get(m.getReplyToMessageId()));
            }
        }
        return result;
    }

    private record Target(String name, String number) {
    }

    private Optional<Target> find(MessageTargetType type, Long id, boolean seller, Long memberId) {
        return switch (type) {
            case PRODUCT -> !seller ? Optional.empty() : products.findById(id)
                    .filter(p -> p.getMarket() != null && memberId.equals(p.getMarket().getId()))
                    .map(p -> new Target(p.getName(), p.getProductNumber()));
            case PRODUCT_INQUIRY -> !seller ? Optional.empty() : productInquiries.findById(id)
                    .filter(i -> i.getProduct().getMarket() != null && memberId.equals(i.getProduct().getMarket().getId()))
                    .map(i -> new Target(i.getProduct().getName(), null));
            case CONTRACT -> contracts.findById(id).filter(c -> c.getDeletedAt() == null && ownsContract(c, seller, memberId))
                    .map(c -> new Target(c.getTitle(), c.getContractNumber()));
            case GROUP_BUY -> groupBuys.findById(id).filter(g -> ownsGroupBuy(g, seller, memberId))
                    .map(g -> new Target(g.getContract().getTitle(), g.getGroupBuyNumber()));
            case POST -> seller ? Optional.empty() : posts.findById(id).filter(p -> memberId.equals(p.getCreator().getId()))
                    .map(p -> new Target("일반 게시물", null));
            case CLAIM -> !seller ? Optional.empty() : claims.findById(id).filter(c -> memberId.equals(c.getMarketId()))
                    .map(c -> new Target(c.getOrderProduct() == null ? null : c.getOrderProduct().getProductName(), c.claimNumber()));
        };
    }

    /** 인플루언서는 도착한 계약만 — 브랜드가 작성 중이거나 검토 중인 계약은 인플루언서에게 없는 계약이다. */
    private static boolean ownsContract(Contract c, boolean seller, Long memberId) {
        return seller ? memberId.equals(c.getMarket().getId())
                : c.getCreator() != null && memberId.equals(c.getCreator().getId())
                        && ContractStatus.RECEIVED_BY_CREATOR.contains(c.getStatus());
    }

    private static boolean ownsGroupBuy(GroupBuy g, boolean seller, Long memberId) {
        return seller ? g.getMarket() != null && memberId.equals(g.getMarket().getId())
                : g.getCreator() != null && memberId.equals(g.getCreator().getId());
    }
}
