package showroomz.domain.message.service;

import showroomz.domain.connection.service.OperatorChannelService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.product.entity.Product;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * 상품 처리 결과를 브랜드의 운영팀 채널에 잇는다(68 계획 AJ-51 · AJ-58) — 다시 진열하면 「상품을 다시 진열했어요」 카드를 붙이고, 그 상품으로
 * 온 요청을 완료한다. 호출자의 트랜잭션에 합류한다.
 */
@Component
@RequiredArgsConstructor
@Transactional
public class MessageProductChannelGateway {

    private final OperatorChannelService operatorChannelService;
    private final MessageThreadService messageThreadService;
    private final OperatorChannelRequests channelRequests;

    public void relisted(Product product, Long operatorId, LocalDateTime now) {
        if (product.getMarket() == null) {
            return;
        }
        MessageThread channel = operatorChannelService.requireMarketChannel(product.getMarket());
        // 한 상품을 여러 번 다시 진열할 수 있어 멱등키는 매번 새로 만든다 — 상태가 실제로 바뀐 때에만 불린다.
        messageThreadService.postSystemCard(channel, ParticipantType.ADMIN, operatorId,
                "product-relisted-" + UUID.randomUUID(), MessageCardType.PRODUCT_RELISTED, MessageRefType.PRODUCT, product.getProductId(),
                MessageCardPayload.product(new MessageCardPayload.ProductCard(product.getProductId(), product.getName(),
                        product.getProductNumber()), now, operatorId));
        channelRequests.handled(MessageTargetType.PRODUCT, product.getProductId(), Set.of(MessageRequestType.PRODUCT_RELIST),
                "상품을 다시 진열함", operatorId, now);
    }

    public void hidden(Product product, Long operatorId, LocalDateTime now) {
        channelRequests.handled(MessageTargetType.PRODUCT, product.getProductId(), Set.of(MessageRequestType.PRODUCT_STOP_SALE),
                "상품 판매를 중지함", operatorId, now);
    }
}
