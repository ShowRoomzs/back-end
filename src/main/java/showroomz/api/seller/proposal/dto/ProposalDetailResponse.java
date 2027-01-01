package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.domain.proposal.service.ProposalForm;
import showroomz.domain.proposal.service.ProposalSendability;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "제안서 상세(P4)")
public record ProposalDetailResponse(
        @Schema(example = "12") Long proposalId,
        @Schema(description = "고칠 때 그대로 보낸다", example = "4") Long version,
        LocalDateTime createdAt,
        LocalDateTime modifiedAt,
        @Schema(description = "원본 — 폼 모양 그대로") ProposalForm form,
        @Schema(description = "담은 상품의 지금 값(정가 · 썸네일 · 옵션) — 담은 순") List<ContractFormSourcesResponse.ProductOption> products,
        ProposalBrandView brand,
        ProposalShippingView shipping,
        ProposalSendability sendability,
        @Schema(description = "수락 · 거절 인원 — 사람마다 최신 건. 수락은 링크에서 연락처로 수락한 사람(지운 연락처 포함)을 더한다. 링크에서 이름 없이 거절한 사람은 publicLink.declinedCount 에만") Stats stats,
        @Schema(description = "보낸 사람 앞 5명(최근 순) — 가입한 인플루언서와 연락처를 남긴 사람") List<ProposalRecipientItem> recentRecipients,
        @Schema(description = "「N명에게 보냈어요」 — 직접 보낸 사람 + 링크에서 연락처로 수락한 사람(지운 연락처 포함). 이름 없는 거절은 넣지 않는다", example = "12") long recipientCount,
        PublicLink publicLink,
        @Schema(description = "[저장 전 확인 창] 답을 기다리는 사람 수 — 저장하면 이 사람들이 받은 내용도 바뀐다", example = "4") long waitingCount,
        @Schema(description = "[저장 전 확인 창] 지금 답할 수 있는 링크가 있는가 — 저장하면 링크 내용도 바뀐다. 제목 · 회신 기한만 고치면 아무것도 바뀌지 않는다")
        boolean hasOpenPublicLink) {

    @Schema(name = "ProposalStats")
    public record Stats(long acceptCount, long rejectCount) {
    }

    @Schema(name = "ProposalPublicLinkState")
    public record PublicLink(
            @Schema(description = "NONE(만든 적 없음) · OPEN · CLOSED") String status,
            @Schema(description = "[OPEN] 열린 공용 링크 주소", nullable = true) String url,
            @Schema(description = "[OPEN] 회신 기한 — 마지막으로 복사한 날 + N일. 「링크를 닫을 때까지」거나 아직 복사하지 않은 새 링크면 null", nullable = true) LocalDateTime replyDeadlineAt,
            @Schema(description = "[OPEN] 회신 기한이 「링크를 닫을 때까지」인가 — false 인데 replyDeadlineAt 이 null 이면 아직 복사하지 않은 링크") boolean replyUntilClosed,
            @Schema(description = "[OPEN] 회신 기한이 지났는가 — 다시 복사하면 그날부터 새로 센다") boolean deadlinePassed,
            @Schema(description = "열람 — 링크를 연 브라우저 수(닫은 링크 포함)", example = "18") long openedCount,
            @Schema(description = "가입 신청 인원 — 심사 결과와 상관없다", example = "3") long appliedCount,
            @Schema(description = "링크에서 거절한 인원", example = "6") long declinedCount,
            @Schema(description = "[공용 링크 닫기]를 누르면 함께 마감되는 사람 — 회신 기한 「링크를 닫을 때까지」로 보내 기다리는 인원", example = "2")
            long waitingUntilClosedCount,
            @Schema(description = "[CLOSED] 닫은 때", nullable = true) LocalDateTime closedAt) {
    }
}
