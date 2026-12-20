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
 * 이벤트(과세유형 · 사업자 전환)는 인플루언서 운영팀 채널에 같은 형식으로 남긴다. 양쪽이 같은 행을 읽으므로 문장은 하나다.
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
     * 1:1 스레드에 안내 — 커밋 뒤.
     *
     * @param linkId     링크 대상 id(코드의 {@code linkType} — 계약 · 공구 · 정산)
     * @param linkNumber 표기 번호(계약번호 · 공구번호 · 정산번호) — 없으면 null
     * @param dedupKey   같은 사건을 가리키는 고정 키(보통 링크 id)
     * @param actionable null 이면 코드의 기본값
     */
    public void publishPair(Long marketId, Long creatorId, ThreadEventCode code, Long linkId, String linkNumber,
                            String dedupKey, Boolean actionable) {
        if (marketId == null || creatorId == null || code.getScope() != ThreadEventCode.Scope.PAIR) {
            return;
        }
        boolean act = actionable == null ? code.isActionable() : actionable;
        AfterCommit.run(() -> safely(code, () -> writer.writePair(marketId, creatorId, code, act, linkId, linkNumber, dedupKey)));
    }

    /** 인플루언서 운영팀 채널에 안내 — 커밋 뒤. */
    public void publishOperator(Long creatorId, ThreadEventCode code, Long refId, String dedupKey) {
        if (creatorId == null || code.getScope() != ThreadEventCode.Scope.OPERATOR) {
            return;
        }
        AfterCommit.run(() -> safely(code, () -> writer.writeOperator(creatorId, code, refId, dedupKey)));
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

    static MessageCardPayload payload(ThreadEventCode code, boolean actionable, Long linkId, String linkNumber) {
        return MessageCardPayload.threadEvent(new MessageCardPayload.ThreadEvent(code.name(), code.getEventNumber(),
                actionable, code.getText(), code.getLinkType() == null ? null : code.getLinkType().name(),
                code.getLinkType() == null ? null : linkId, linkNumber));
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
        public void writePair(Long marketId, Long creatorId, ThreadEventCode code, boolean actionable, Long linkId,
                              String linkNumber, String dedupKey) {
            Optional<MessageThread> thread = connectionRepository.findByTypeAndMarketAndCreator(ConnectionType.PAIR,
                            marketRepository.getReferenceById(marketId), creatorRepository.getReferenceById(creatorId))
                    .flatMap(c -> messageThreadRepository.findByConnectionAndKind(c, ThreadKind.CONNECTION));
            if (thread.isEmpty()) {
                log.info("[스레드 자동 안내] 1:1 스레드 없음 - market {} creator {} {}", marketId, creatorId, code);
                return;
            }
            messageThreadService.postThreadEvent(thread.get(), ParticipantType.ADMIN, OperatorChannelService.SYSTEM_OPERATOR_ID,
                    clientMessageId(code, dedupKey), code, actionable, code.getLinkType(),
                    code.getLinkType() == null ? null : linkId, code.getText(),
                    payload(code, actionable, linkId, linkNumber));
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void writeOperator(Long creatorId, ThreadEventCode code, Long refId, String dedupKey) {
            creatorRepository.findById(creatorId).ifPresent(creator -> {
                MessageThread channel = operatorChannelService.requireCreatorChannel(creator);
                messageThreadService.postThreadEvent(channel, ParticipantType.ADMIN, OperatorChannelService.SYSTEM_OPERATOR_ID,
                        clientMessageId(code, dedupKey), code, code.isActionable(), null, null, code.getText(),
                        payload(code, code.isActionable(), refId, null));
            });
        }
    }
}
