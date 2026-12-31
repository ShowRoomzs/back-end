package showroomz.api.seller.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalContactService;

import java.time.LocalDateTime;

@Schema(description = "[연락처 보기] 창(P4g) — 링크에서 수락하며 남긴 연락처")
public record ProposalContactResponse(
        @Schema(example = "7") Long contactId,
        @Schema(example = "이유나") String name,
        @Schema(description = "휴대폰 번호 — 숫자만", example = "01012345678") String phone,
        @Schema(description = "인스타그램 아이디 — @ 없음", example = "daily.yuna") String instagramId,
        @Schema(description = "수락한 날") LocalDateTime acceptedAt,
        @Schema(description = "보관 기한 — 이때 줄과 연락처가 함께 지워진다") LocalDateTime purgeAt) {

    public static ProposalContactResponse of(ProposalContactService.Contact c) {
        return new ProposalContactResponse(c.contactId(), c.name(), c.phone(), c.instagramId(), c.acceptedAt(), c.purgeAt());
    }

    /** 로그에 연락처가 남지 않게 한다. */
    @Override
    public String toString() {
        return "ProposalContactResponse[contactId=" + contactId + "]";
    }
}
