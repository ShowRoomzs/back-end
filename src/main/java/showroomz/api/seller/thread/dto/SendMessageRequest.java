package showroomz.api.seller.thread.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import showroomz.domain.message.type.MessageRequestType;
import showroomz.domain.message.type.MessageTargetType;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class SendMessageRequest {

    @Schema(description = "FE가 발급한 멱등키(UUID 권장) — 재전송 시 동일 값으로 재요청(§13-10)",
            requiredMode = Schema.RequiredMode.REQUIRED,
            example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    @NotBlank
    @Size(max = 64)
    private String clientMessageId;

    @Schema(description = "메시지 본문 — attachmentIds가 있으면 생략 가능(§13-11)",
            example = "촬영본 보내드렸습니다", nullable = true)
    private String content;

    @Schema(description = "complete까지 마친 첨부 ID 목록 — 배열 순서가 곧 표시 순서(§4-5)",
            example = "[501, 502]", nullable = true)
    private List<Long> attachmentIds;

    @Schema(description = "[운영팀 채널] 무엇에 대한 글인가(68 계획 AJ-51) — 화면이 붙인다. 보통 글이면 생략", example = "CONTRACT_INQUIRY", nullable = true)
    private MessageRequestType requestType;

    @Schema(description = "[운영팀 채널] 요청의 대상 종류 — `targetId`와 함께. 요청 이름에 맞는 종류이고 내 것이어야 한다"
            + "(400 `MESSAGE_REQUEST_TARGET_INVALID`)", example = "CONTRACT", nullable = true)
    private MessageTargetType targetType;

    @Schema(description = "[운영팀 채널] 요청의 대상 id", example = "41", nullable = true)
    private Long targetId;

    @Schema(description = "[운영팀 채널] 이 글이 답하는 카드의 메시지 id — 계약 취소 · 해지 동의 확인 · 공구 중단 예고 · 이용 정지 카드. "
            + "`requestType`과 함께 보내지 않는다", example = "9001", nullable = true)
    private Long replyToMessageId;
}
