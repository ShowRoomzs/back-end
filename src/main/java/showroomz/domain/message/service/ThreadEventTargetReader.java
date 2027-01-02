package showroomz.domain.message.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.type.MessageCardType;
import showroomz.domain.message.type.MessageRefType;
import showroomz.domain.message.type.ThreadEventCode;
import showroomz.domain.settlement.adjustment.entity.SettlementAdjustment;
import showroomz.domain.settlement.adjustment.repository.SettlementAdjustmentRepository;
import showroomz.domain.settlement.repository.SettlementRepository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * 스레드 자동 안내가 가리키는 대상의 이름 · 이슈 스레드 — 카드에 박지 않고 읽을 때 찾는다(이미 쌓인 안내에도 붙는다).
 * 이름은 안내 문장과 같은 규칙({@link ThreadEventPublisher#groupBuyName})이라 문장 앞부분과 글자가 같다.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ThreadEventTargetReader {

    private final ContractRepository contractRepository;
    private final GroupBuyRepository groupBuyRepository;
    private final SettlementRepository settlementRepository;
    private final SettlementAdjustmentRepository adjustmentRepository;

    record Target(String name, Long issueThreadId) {
    }

    /** 메시지 id → 대상. 자동 안내가 아니거나 대상이 없는 안내(운영팀 채널)는 결과에 없다. */
    Map<Long, Target> read(List<Message> cards) {
        List<Message> events = cards.stream().filter(card -> card.getCardType() == MessageCardType.THREAD_EVENT
                && card.getRefId() != null && card.getRefType() != null).toList();
        if (events.isEmpty()) {
            return Map.of();
        }
        Map<MessageRefType, Map<Long, String>> names = Map.of(
                MessageRefType.CONTRACT, names(events, MessageRefType.CONTRACT, contractRepository::findTitlesByIds),
                MessageRefType.GROUP_BUY, names(events, MessageRefType.GROUP_BUY, groupBuyRepository::findContractTitlesByIds),
                MessageRefType.SETTLEMENT, names(events, MessageRefType.SETTLEMENT, settlementRepository::findContractTitlesByIds));
        Map<Long, Long> issueThreads = issueThreads(events);
        Map<Long, Target> targets = new HashMap<>();
        for (Message event : events) {
            String name = names.getOrDefault(event.getRefType(), Map.of()).get(event.getRefId());
            Long threadId = event.getEventCode() == ThreadEventCode.ADJUSTMENT_REQUESTED ? issueThreads.get(event.getRefId()) : null;
            if (name != null || threadId != null) {
                targets.put(event.getId(), new Target(name, threadId));
            }
        }
        return targets;
    }

    /** @param titles {@code [id, 계약 제목, 표기 번호]} 를 돌려주는 조회 */
    private static Map<Long, String> names(List<Message> events, MessageRefType type,
                                           Function<Collection<Long>, List<Object[]>> titles) {
        List<Long> ids = events.stream().filter(event -> event.getRefType() == type).map(Message::getRefId).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            titles.apply(ids).forEach(row -> names.put((Long) row[0],
                    ThreadEventPublisher.groupBuyName((String) row[1], (String) row[2])));
        }
        return names;
    }

    /** 정산 id → 조정 이슈 스레드 id. */
    private Map<Long, Long> issueThreads(List<Message> events) {
        List<Long> settlementIds = events.stream().filter(event -> event.getEventCode() == ThreadEventCode.ADJUSTMENT_REQUESTED)
                .map(Message::getRefId).filter(Objects::nonNull).distinct().toList();
        Map<Long, Long> threads = new HashMap<>();
        if (!settlementIds.isEmpty()) {
            for (SettlementAdjustment adjustment : adjustmentRepository.findBySettlementIdIn(settlementIds)) {
                threads.put(adjustment.getSettlementId(), adjustment.getThreadId());
            }
        }
        return threads;
    }
}
