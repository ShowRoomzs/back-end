package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;

@Schema(description = "보낸 사람 한 줄(P4a) — 그 사람에게 보낸 최신 건")
public record ProposalRecipientItem(
        @Schema(description = "보낸 건 — 연락처를 남긴 사람은 null", example = "88", nullable = true) Long sendId,
        @Schema(description = "[연락처를 남긴 사람] 연락처 id — [연락처 보기]", nullable = true) Long contactId,
        Recipient recipient,
        @Schema(description = "보낸 길") ProposalSendChannel channel,
        @Schema(description = "처음 보낸 때") LocalDateTime sentAt,
        @Schema(description = "상태 — 기한이 지났는데 배치가 아직이면 EXPIRED 로 보인다") ProposalSendStatus status,
        @Schema(description = "상태 날짜(PENDING 은 null)", nullable = true) LocalDateTime statusAt,
        @Schema(description = "회신 기한 — 「링크를 닫을 때까지」면 null", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "회신 기한이 「링크를 닫을 때까지」인가") boolean replyUntilClosed,
        @Schema(description = "[수락만] 스레드", nullable = true) Long threadId,
        @Schema(description = "[연락처를 남긴 사람] 번호 · 인스타그램 · 보관 기한 — 수락한 날은 statusAt", nullable = true) ContactInfo contact) {

    @Schema(name = "ProposalRecipientContact")
    public record ContactInfo(
            @Schema(description = "휴대폰 번호 — 숫자만", example = "01012345678") String phone,
            @Schema(description = "인스타그램 아이디 — @ 없음", example = "daily.yuna") String instagramId,
            @Schema(description = "보관 기한 — 이때 줄과 연락처가 함께 지워진다") LocalDateTime purgeAt) {

        /** 로그에 연락처가 남지 않게 한다. */
        @Override
        public String toString() {
            return "ContactInfo[masked]";
        }
    }

    @Schema(name = "ProposalRecipient")
    public record Recipient(
            @Schema(description = "CREATOR(입점 인플루언서) · CONTACT(링크에서 연락처를 남긴 사람). HANDLE · APPLICANT 는 1230 이전 기록의 상세에만") String type,
            @Schema(nullable = true) Long creatorId,
            @Schema(nullable = true) String handle,
            @Schema(description = "쇼룸명 · 연락처에 적은 이름") String name,
            @Schema(nullable = true) String profileImageUrl,
            @Schema(description = "미가입(입점 전)") boolean unregistered,
            @Schema(description = "탈퇴한 쇼룸") boolean withdrawn) {
    }
}
