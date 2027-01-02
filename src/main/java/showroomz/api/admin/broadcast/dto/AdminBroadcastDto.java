package showroomz.api.admin.broadcast.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import showroomz.api.admin.thread.type.AdminChannelTab;
import showroomz.domain.message.type.AttachmentStatus;
import showroomz.domain.message.type.AttachmentType;

import java.time.LocalDateTime;
import java.util.List;

/** 운영팀 전체 메시지(68 계획 · AJ-52). */
public final class AdminBroadcastDto {

    private AdminBroadcastDto() {
    }

    @Schema(name = "AdminBroadcastCandidates", description = "받는 사람 고르기 — 승인 전 · 탈퇴한 회원은 없고 정지 중인 회원은 있다. 이름순")
    public record Candidates(List<Candidate> brands, List<Candidate> influencers) {
    }

    @Schema(name = "AdminBroadcastCandidate")
    public record Candidate(
            @Schema(description = "그 회원의 운영팀 채널 — 보낼 때 이 값을 넣는다", example = "55") Long threadId,
            @Schema(example = "벨라코스") String name,
            @Schema(description = "「공구 판매 중」 — 지금 판매 중인 공구가 있는가", example = "true") boolean selling) {
    }

    @Schema(name = "AdminBroadcastSendRequest", description = "전체 메시지 보내기")
    public record SendRequest(
            @Schema(description = "화면이 만든 멱등키(UUID) — 같은 값으로 다시 보내면 처음 보낸 것을 그대로 돌려준다",
                    example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 64) String clientKey,
            @Schema(description = "100자까지", example = "추석 연휴 정산 지급일 안내", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank(message = "제목을 입력해 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있어요.") String title,
            @Schema(description = "길이 제한 없음", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank(message = "내용을 입력해 주세요.") String content,
            @Schema(description = "받는 회원의 운영팀 채널", example = "[55, 61]", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotEmpty(message = "받는 사람을 골라 주세요.") List<Long> threadIds,
            @Schema(description = "complete 까지 마친 첨부 — 순서대로 · 20개까지", example = "[7]", nullable = true) List<Long> attachmentIds) {
    }

    @Schema(name = "AdminBroadcastItem", description = "보낸 메시지 한 줄")
    public record Item(
            @Schema(example = "12") Long broadcastId,
            @Schema(example = "추석 연휴 정산 지급일 안내") String title,
            LocalDateTime sentAt,
            @Schema(example = "김운영") String operatorName,
            @Schema(description = "받은 브랜드 수", example = "7") long brandCount,
            @Schema(description = "받은 인플루언서 수", example = "8") long influencerCount,
            @Schema(example = "12") long readCount,
            @Schema(description = "아직 읽지 않은 곳 — 보내는 중인 곳도 센다", example = "3") long unreadCount) {
    }

    @Schema(name = "AdminBroadcastDetail")
    public record Detail(
            Item summary,
            String content,
            List<Attachment> attachments,
            @Schema(description = "읽지 않은 곳 — 브랜드 · 인플루언서 순, 이름순") List<Recipient> unread,
            List<Recipient> read) {
    }

    @Schema(name = "AdminBroadcastRecipient")
    public record Recipient(
            @Schema(description = "누르면 여는 운영팀 채널", example = "55") Long threadId,
            @Schema(description = "BRAND · INFLUENCER") AdminChannelTab tab,
            @Schema(example = "담은주방") String name,
            @Schema(description = "브랜드 담당자 · 인플루언서 이름", example = "박지훈", nullable = true) String personName,
            @Schema(example = "010-5127-3348", nullable = true) String phoneNumber) {
    }

    @Schema(name = "AdminBroadcastAttachment")
    public record Attachment(
            @Schema(example = "7") Long attachmentId,
            @Schema(description = "UPLOADED · REJECTED(크기나 형식이 어긋나 버림)") AttachmentStatus status,
            AttachmentType type,
            @Schema(example = "유료광고표시_예시.pdf") String originalName,
            @Schema(example = "pdf") String extension,
            @Schema(example = "1258291") Long sizeBytes) {
    }

    @Schema(name = "AdminQuickReply", description = "자주 쓰는 답변(68 계획 · AJ-53)")
    public record QuickReply(
            @Schema(example = "3") Long quickReplyId,
            @Schema(example = "계약 검토 기간") String name,
            @Schema(example = "계약은 검토를 요청하신 날부터 3영업일 내에 확인해요.") String content,
            @Schema(description = "마지막에 고친 운영자", example = "김운영") String updatedByName,
            LocalDateTime updatedAt) {
    }

    @Schema(name = "AdminQuickReplyRequest")
    public record QuickReplyRequest(
            @NotBlank(message = "이름을 입력해 주세요.") @Size(max = 100, message = "이름은 100자까지 쓸 수 있어요.") String name,
            @NotBlank(message = "내용을 입력해 주세요.") @Size(max = 1000, message = "내용은 1,000자까지 쓸 수 있어요.") String content) {
    }
}
