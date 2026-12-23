package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 연결된 인플루언서에게 대화방으로 보내기(P3i · A16 · 61 설계서 4-2). 두 첨부 칸은 하나만 쓴다. */
public record ProposalThreadSendRequest(
        @Schema(example = "41") @NotNull Long creatorId,
        @Schema(description = "함께 보낼 말풍선 — 없어도 된다", nullable = true) @Size(max = 1000) String message,
        @Schema(description = "03a 보내기 창에서 올린 대기 첨부 id(…/connection-requests/attachments/presign) — 대화방 첨부로 옮긴다", nullable = true)
        @Size(max = 3) List<Long> stagedAttachmentIds,
        @Schema(description = "A16 대화방 패널에서 대화방 presign 으로 올린 첨부 id", nullable = true) @Size(max = 3) List<Long> attachmentIds,
        @Schema(description = "멱등키 — 같은 값으로 다시 보내면 같은 카드를 돌려준다", example = "c-7f3a") @NotBlank @Size(max = 64)
        String clientMessageId) {
}
