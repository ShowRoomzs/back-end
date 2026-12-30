package showroomz.api.admin.creator.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import showroomz.api.admin.creator.type.CreatorRejectionReasonType;

@Getter
@Setter
@Schema(description = "크리에이터 심사 반려 처리 요청")
public class CreatorApplicationRejectRequest {

    @NotNull(message = "반려 사유(유형) 선택은 필수입니다.")
    @Schema(description = "반려 사유 유형", example = "CHANNEL_PERFORMANCE_UNVERIFIABLE")
    private CreatorRejectionReasonType rejectReasonType;

    @Size(max = 100, message = "신청자에게 보낼 사유는 100자까지 쓸 수 있습니다.")
    @Schema(description = "신청자에게 보낼 사유(최대 100자) — `OTHER` 일 때 필수, 다른 사유면 보내지 않는다(400). "
            + "메일 · 스튜디오 로그인 화면에 「기타」 대신 그대로 보인다", example = "활동 채널이 신청자 본인 계정인지 확인되지 않았습니다.", nullable = true)
    private String applicantNotice;

    @Schema(description = "상세 사유 — 내부 기록용. 신청자에게 보내지 않는다. 모든 사유에서 선택", example = "본인 확인 요청 메일에 답이 없음", nullable = true)
    private String rejectReasonDetail;
}
