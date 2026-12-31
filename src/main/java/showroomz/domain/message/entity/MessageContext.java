package showroomz.domain.message.entity;

import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;

/**
 * 말풍선에 함께 저장하는 것(68 계획 3-17 · AJ-51) — 무엇에 대한 글인지(요청 이름 · 대상)와 어느 글에 답한 것인지.
 *
 * @param targetName   보낸 때의 대상 이름 — 나중에 이름이 바뀌어도 그대로다
 * @param targetNumber 보낸 때의 대상 번호(계약번호 · 공구번호 …)
 */
public record MessageContext(MessageRequestType requestType, MessageTargetType targetType, Long targetId, String targetName,
                             String targetNumber, Long replyToMessageId) {

    public static final MessageContext NONE = new MessageContext(null, null, null, null, null, null);

    public static MessageContext replyTo(Long messageId) {
        return messageId == null ? NONE : new MessageContext(null, null, null, null, null, messageId);
    }

    public static MessageContext request(MessageRequestType type, MessageTargetType targetType, Long targetId, String targetName,
                                         String targetNumber) {
        return new MessageContext(type, targetType, targetId, targetName, targetNumber, null);
    }
}
