package showroomz.api.common.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;

import java.time.LocalDateTime;

/** 글 위에 붙는 요청 이름 · 대상(68 계획 3-17 · AJ-51) — 파트너센터 · 스튜디오 응답용. 누가 처리했는지는 싣지 않는다. */
@Schema(description = "무엇에 대한 글인가 — 요청이 아닌 글은 null")
public record MessageRequestInfo(
        @Schema(example = "CONTRACT_INQUIRY") MessageRequestType type,
        @Schema(example = "계약 문의") String label,
        @Schema(description = "대상 종류 — 대상 없이 보낸 요청은 null", example = "CONTRACT", nullable = true) MessageTargetType targetType,
        @Schema(example = "41", nullable = true) Long targetId,
        @Schema(description = "보낸 때의 대상 이름", example = "가을 리페어 크림 공구", nullable = true) String targetName,
        @Schema(description = "보낸 때의 대상 번호", example = "CTR-20260813-041", nullable = true) String targetNumber,
        @Schema(description = "완료된 요청인가 — 운영팀이 답했거나 처리했거나 확인했다", example = "false") boolean completed,
        @Schema(nullable = true) LocalDateTime completedAt) {

    public static MessageRequestInfo of(Message m) {
        return m.getRequestType() == null ? null : new MessageRequestInfo(m.getRequestType(), m.getRequestType().getLabel(),
                m.getTargetType(), m.getTargetId(), m.getTargetName(), m.getTargetNumber(), m.getRequestCompletedAt() != null,
                m.getRequestCompletedAt());
    }

    /** 어느 글에 답했는가 — 글 위에 「{label}에 답변」. */
    @Schema(name = "MessageReplyTo", description = "어느 글에 답했는가 — 글 위에 「{label}에 답변」. 답한 글이 아니면 null")
    public record ReplyTo(
            @Schema(description = "답한 요청 · 카드의 메시지 id", example = "9001") Long messageId,
            @Schema(description = "요청 이름 또는 카드 제목", example = "계약 문의") String label,
            @Schema(description = "요청의 대상 이름 — 「소비자 문의 확인」 카드는 주문번호", example = "가을 리페어 크림 공구", nullable = true) String targetName) {
    }
}
