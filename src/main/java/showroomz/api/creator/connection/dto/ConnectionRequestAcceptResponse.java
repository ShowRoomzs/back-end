package showroomz.api.creator.connection.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 수락 뒤 화면은 연결된 대화방을 연다. */
public record ConnectionRequestAcceptResponse(@Schema(example = "31") Long requestId,
                                              @Schema(example = "55") Long threadId) {
}
