package showroomz.domain.message.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.connection.service.OperatorChannelService;
import showroomz.domain.connection.type.ConnectionType;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.message.entity.MessageCardPayload;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.ParticipantType;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.domain.message.type.ThreadKind;
import showroomz.domain.settlement.service.AfterCommit;

import java.util.Optional;

/**
 * 소통 스레드 자동 안내 발행(개편정리 12-10 2-4) — 계약 · 공구 · 정산 이벤트는 그 브랜드 ↔ 인플루언서 1:1 스레드 한 곳에, 플랫폼 ↔ 인플루언서
 * 이벤트(과세유형 · 사업자 전환)는 인플루언서 운영팀 채널에 같은 형식으로 남긴다. 양쪽이 같은 행을 읽는다 —
 * 문장은 하나이고, 쪽마다 다른 것(E16)만 브랜드 쪽 문장을 따로 싣는다. 할 일이 있는 쪽만 안 읽음 수에 센다.
 *
 * <p><b>커밋 뒤 · 별도 트랜잭션</b>이다 — 안내 한 줄이 실패해도 상태 전이(확정 · 지급 · 승인)는 되돌리지 않는다. 멱등키는
 * {@code event-{코드}-{키}}라 같은 사건이 두 번 불려도 한 줄이다. 1:1 스레드가 없는 짝(연결 전 백필 데이터 등)은 건너뛴다.
 *
 * <p>보내는 사람은 운영팀 시스템 계정({@link OperatorChannelService#SYSTEM_OPERATOR_ID}) — 시스템 카드와 같은 관례다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ThreadEventPublisher {

    private final Writer writer;

    /**
     * 1:1 스레드에 안내 — 커밋 뒤. 할 일은 코드가 정한 쪽이다.
     *
     * @param linkId     링크 대상 id(코드의 {@code linkType} — 계약 · 공구 · 정산)
     * @param linkNumber 표기 번호(계약번호 · 공구번호 · 정산번호) — 없으면 null
     * @param dedupKey   같은 사건을 가리키는 고정 키(보통 링크 id)
     * @param args       문장 틀에 넣을 값
     */
    public void publishPair(Long marketId, Long creatorId, ThreadEventCode code, Long linkId, String linkNumber,
                            String dedupKey, Object... args) {
        publishPairFor(marketId, creatorId, code, code.getTodoFor(), linkId, linkNumber, dedupKey, args);
    }

    /** 할 일이 있는 쪽을 발행할 때 정하는 안내(정산 조정 요청 — 요청받은 쪽). {@code todoFor}가 null 이면 할 일 없음. */
    public void publishPairFor(Long marketId, Long creatorId, ThreadEventCode code, ParticipantType todoFor, Long linkId,
                               String linkNumber, String dedupKey, Object... args) {
        if (marketId == null || creatorId == null || code.getScope() != ThreadEventCode.Scope.PAIR) {
            return;
        }
        String text = code.text(args);
        String sellerText = code.sellerText(args);
        AfterCommit.run(() -> safely(code, () -> writer.writePair(marketId, creatorId, code, todoFor, linkId, linkNumber,
                dedupKey, text, sellerText)));
    }

    /** 인플루언서 운영팀 채널에 안내 — 커밋 뒤. */
    public void publishOperator(Long creatorId, ThreadEventCode code, Long refId, String dedupKey) {
        if (creatorId == null || code.getScope() != ThreadEventCode.Scope.OPERATOR) {
            return;
        }
        AfterCommit.run(() -> safely(code, () -> writer.writeOperator(creatorId, code, refId, dedupKey)));
    }

    /** 안내 문장에 쓰는 공구 이름 — 「신제품 세럼 공구」. 이름이 이미 「공구」로 끝나면 그대로 쓴다. */
    public static String groupBuyName(String title, String fallbackNumber) {
        if (title == null || title.isBlank()) {
            return fallbackNumber == null ? "공구" : fallbackNumber + " 공구";
        }
        String trimmed = title.trim();
        return trimmed.endsWith("공구") ? trimmed : trimmed + " 공구";
    }

    private static void safely(ThreadEventCode code, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            log.warn("[스레드 자동 안내] 발행 실패 - {}", code, e);
        }
    }

    static String clientMessageId(ThreadEventCode code, String dedupKey) {
        return "event-" + code.name() + "-" + dedupKey;
    }

    static MessageCardPayload payload(ThreadEventCode code, ParticipantType todoFor, Long linkId, String linkNumber,
                                      String text, String sellerText) {
        String linkType = code.isChangeRequest() ? MessageCardPayload.ThreadEvent.CHANGE_REQUEST
                : code.getLinkType() == null ? null : code.getLinkType().name();
        return MessageCardPayload.threadEvent(new MessageCardPayload.ThreadEvent(code.name(), code.getEventNumber(),
                todoFor != null, text, linkType, linkType == null ? null : linkId, linkNumber,
                todoFor == null ? null : todoFor.name(), sellerText));
    }

    /** 실제 쓰기 — 커밋 뒤에 새 트랜잭션으로 연다(호출자의 트랜잭션은 이미 끝났다). */
    @Component
    @RequiredArgsConstructor
    public static class Writer {

        private final MarketRepository marketRepository;
        private final CreatorRepository creatorRepository;
        private final ConnectionRepository connectionRepository;
        private final MessageThreadRepository messageThreadRepository;
        private final OperatorChannelService operatorChannelService;
        private final MessageThreadService messageThreadService;

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void writePair(Long marketId, Long creatorId, ThreadEventCode code, ParticipantType todoFor, Long linkId,
                              String linkNumber, String dedupKey, String text, String sellerText) {
            Optional<MessageThread> thread = connectionRepository.findByTypeAndMarketAndCreator(ConnectionType.PAIR,
                            marketRepository.getReferenceById(marketId), creatorRepository.getReferenceById(creatorId))
                    .flatMap(c -> messageThreadRepository.findByConnectionAndKind(c, ThreadKind.CONNECTION));
            if (thread.isEmpty()) {
                log.info("[스레드 자동 안내] 1:1 스레드 없음 - market {} creator {} {}", marketId, creatorId, code);
                return;
            }
            messageThreadService.postThreadEvent(thread.get(), ParticipantType.ADMIN, OperatorChannelService.SYSTEM_OPERATOR_ID,
                    clientMessageId(code, dedupKey), code, todoFor, code.getLinkType(),
                    code.getLinkType() == null ? null : linkId, text,
                    payload(code, todoFor, linkId, linkNumber, text, sellerText));
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void writeOperator(Long creatorId, ThreadEventCode code, Long refId, String dedupKey) {
            creatorRepository.findById(creatorId).ifPresent(creator -> {
                MessageThread channel = operatorChannelService.requireCreatorChannel(creator);
                messageThreadService.postThreadEvent(channel, ParticipantType.ADMIN, OperatorChannelService.SYSTEM_OPERATOR_ID,
                        clientMessageId(code, dedupKey), code, code.getTodoFor(), null, null, code.text(),
                        payload(code, code.getTodoFor(), refId, null, code.text(), null));
            });
        }
    }
}
