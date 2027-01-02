package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.api.common.connection.dto.ConnectionRequestAttachmentItem;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 보낸 제안 한 건(04 A15 · 스튜디오 S19 · 61 설계서 7-2 · 7-4) — 제안서 내용 전체 + 건의 상태. 스튜디오 판에도 담당자를 준다
 * (이름 · 이메일 · 보여 주기를 켠 전화 — 탈퇴한 브랜드면 뺀다). 회신 줄(회신 기한)은 건마다 다르므로 사본이 아니라 {@code replyDeadlineAt} 에 있다.
 */
@Schema(description = "보낸 제안 상세 — 사본 + 상태")
public record ProposalSendDetailResponse(
        @Schema(example = "88") Long sendId,
        @Schema(example = "12") Long proposalId,
        @Schema(description = "상태 — 기한이 지났는데 배치가 아직이면 EXPIRED") ProposalSendStatus status,
        @Schema(description = "보낸 길 — 「연결 요청으로 받음」 · 「스레드로 받음」") ProposalSendChannel channel,
        @Schema(description = "처음 보낸 때") LocalDateTime sentAt,
        @Schema(description = "회신 기한 — 「링크를 닫을 때까지」면 null", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가 — true 면 「마감 전까지」") boolean replyUntilClosed,
        @Schema(description = "상태 날짜", nullable = true) LocalDateTime statusAt,
        @Schema(description = "[파트너센터] 받는 사람", nullable = true) Party recipient,
        @Schema(description = "[스튜디오] 보낸 브랜드", nullable = true) Party brand,
        @Schema(description = "연결된 스레드(스레드 건 · 수락한 첫 카드)", nullable = true) Long threadId,
        @Schema(description = "붙은 연결 요청(연결 요청으로 보낸 건)", nullable = true) Long connectionRequestId,
        @Schema(description = "연결 요청 첨부(연결 요청으로 보낸 건만) — 받기는 …/connection-requests/attachments/{id}/download")
        List<ConnectionRequestAttachmentItem> attachments,
        @Schema(description = "인사말 — 보낼 때 적은 글. 적지 않았으면 null", example = "안녕하세요, 퓨어랩입니다.", nullable = true) String message,
        @Schema(description = "지금 내용의 사본 번호 — 수락할 때 그대로 보낸다", example = "512") Long snapshotId,
        @Schema(description = "보낸 뒤 브랜드가 내용을 고친 때 — 없으면 null", nullable = true) LocalDateTime contentModifiedAt,
        @Schema(description = "제안서 내용 — 기다리는 동안 브랜드가 고치면 고친 내용, 답한 뒤에는 답한 때 내용. contact 는 담당자 이름 · 이메일 · (보여 주기를 켠 때) 전화 — 스튜디오 판에서 탈퇴한 브랜드면 null") ProposalSnapshotContent content,
        Actions actions) {

    @Schema(name = "ProposalSendParty")
    public record Party(@Schema(description = "CREATOR · HANDLE · APPLICANT · BRAND") String type, Long id,
                        @Schema(description = "쇼룸명 · @handle · 브랜드명") String name,
                        @Schema(nullable = true) String imageUrl, boolean withdrawn) {
    }

    @Schema(name = "ProposalSendActions")
    public record Actions(
            @Schema(description = "[스튜디오] [거절] [수락] — 기다리는 중 · 기한 안 · 연결됨(요청함 건은 요청함에서)") boolean canRespond,
            @Schema(description = "[스튜디오] 요청함에서 답해야 하는 건 — 연결 요청이 아직 기다리는 중") boolean answerInRequestInbox,
            @Schema(description = "[파트너센터] 「보내기 취소」 — 연결 요청이 기다리는 중이면 요청 취소로") boolean canCancel,
            @Schema(description = "[파트너센터] [이 조건으로 계약 작성] — 수락한 건(공구 전용 링크로 판매하는 제안은 계약하지 않는다)") boolean canCreateContract) {
    }
}
