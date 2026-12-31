package showroomz.domain.message.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.repository.MessageRepository;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.type.MessageRequestCompletion;
import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 운영팀 채널의 요청 완료 · 확인 완료(68 계획 3-17 · AJ-50 · AJ-51). 요청은 답변 · 관리 화면 처리 · 확인 완료로만 빠진다 — 운영자가 그냥
 * 보낸 글로는 빠지지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OperatorChannelRequests {

    private final MessageRepository messages;
    private final MessageThreadRepository threads;

    /**
     * 관리 화면에서 그 대상을 처리했다 — 그 대상으로 온 요청을 모두 완료한다(어느 채널에서 왔든).
     *
     * @param types  이 처리로 끝나는 요청 이름
     * @param result 카드 아래 한 줄 — 「계약을 취소함」
     */
    public void handled(MessageTargetType targetType, Long targetId, Set<MessageRequestType> types, String result, Long operatorId,
                        LocalDateTime now) {
        complete(messages.findOpenRequestsByTarget(targetType, targetId, types), result, operatorId, now);
    }

    /** 계약이 취소 · 해지됐다 — 그 계약으로 온 문의와 「서명 안내 다시 받기」가 함께 끝난다. */
    public void contractClosed(Long contractId, String result, Long operatorId, LocalDateTime now) {
        handled(MessageTargetType.CONTRACT, contractId, Set.of(MessageRequestType.CONTRACT_INQUIRY, MessageRequestType.SIGN_RESEND),
                result, operatorId, now);
    }

    /**
     * 서명 안내를 다시 보냈거나 계약이 서명 단계를 벗어났다 — 다시 보낼 안내가 없으므로 「서명 안내 다시 받기」만 완료한다. 계약 문의는
     * 답할 때까지 남는다.
     */
    public void signingEnded(Long contractId, String result, Long operatorId, LocalDateTime now) {
        handled(MessageTargetType.CONTRACT, contractId, Set.of(MessageRequestType.SIGN_RESEND), result, operatorId, now);
    }

    /** 운영자가 그 요청에 답했다 — 요청이 완료된다. */
    public void answered(Long threadId, Long requestMessageId, Long answerMessageId, Long operatorId, LocalDateTime now) {
        messages.findInThreadForUpdate(requestMessageId, threadId)
                .ifPresent(m -> m.answerRequest(answerMessageId, operatorId, now));
        threads.refreshAwaiting(threadId);
    }

    /** 대상이 없는 요청(이용 정지 이의 신청) — 그 회원의 채널에서 완료한다. */
    public void handledInThread(Long threadId, MessageRequestType type, String result, Long operatorId, LocalDateTime now) {
        complete(messages.findOpenRequestsInThread(threadId).stream().filter(m -> m.getRequestType() == type).toList(), result,
                operatorId, now);
    }

    private void complete(List<Message> requests, String result, Long operatorId, LocalDateTime now) {
        requests.forEach(m -> m.completeRequest(MessageRequestCompletion.HANDLED, operatorId, result, now));
        requests.stream().map(m -> m.getThread().getId()).distinct().sorted().forEach(threads::refreshAwaiting);
    }

    /**
     * [확인 완료](AJ-50 ④) — 지금까지의 글과 요청을 답하지 않아도 되는 것으로 뺀다.
     *
     * @param upToMessageId 운영자가 본 마지막 메시지 — 누르는 사이에 온 글은 「답할 것」에 남는다. null 이면 지금 마지막 메시지까지
     */
    public void confirm(MessageThread thread, Long upToMessageId, Long operatorId, LocalDateTime now) {
        Long latest = messages.findTopByThreadOrderByIdDesc(thread).map(Message::getId).orElse(null);
        if (latest == null) {
            throw new BusinessException(ErrorCode.THREAD_NOTHING_TO_CONFIRM);
        }
        long upTo = upToMessageId == null ? latest : Math.min(upToMessageId, latest);
        // 확인 취소가 같은 시각으로 되돌릴 요청을 찾는다 — DB 정밀도(마이크로초)로 맞춘다.
        LocalDateTime at = now.truncatedTo(ChronoUnit.MICROS);
        for (Message request : messages.findOpenRequestsInThread(thread.getId())) {
            if (request.getId() <= upTo) {
                request.completeRequest(MessageRequestCompletion.CONFIRMED, operatorId, null, at);
            }
        }
        thread.confirm(upTo, operatorId, at);
        threads.refreshAwaiting(thread.getId());
    }

    /** [확인 취소] — 확인으로 완료했던 요청을 다시 연다. 그 뒤에 누가 글을 썼으면 되돌릴 확인이 없다. */
    public void cancelConfirm(MessageThread thread) {
        if (!isConfirmed(thread)) {
            throw new BusinessException(ErrorCode.THREAD_CONFIRM_NOT_FOUND);
        }
        messages.reopenConfirmedRequests(thread.getId(), thread.getOperatorConfirmedAt());
        thread.cancelConfirm();
        threads.refreshAwaiting(thread.getId());
    }

    /** 확인 완료가 지금도 살아 있는가 — 그 뒤에 사람이 쓴 글이 없을 때만. */
    @Transactional(readOnly = true)
    public boolean isConfirmed(MessageThread thread) {
        return thread.getOperatorConfirmedMessageId() != null
                && !messages.existsHumanMessageAfter(thread.getId(), thread.getOperatorConfirmedMessageId());
    }

    /** 채널마다 가장 오래 기다린 요청 — 목록 미리보기. */
    @Transactional(readOnly = true)
    public Map<Long, Message> oldestOpenRequests(Collection<Long> threadIds) {
        Map<Long, Message> oldest = new HashMap<>();
        if (!threadIds.isEmpty()) {
            messages.findOpenRequests(threadIds).forEach(m -> oldest.putIfAbsent(m.getThread().getId(), m));
        }
        return oldest;
    }
}
