package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalContactService;

@Schema(description = "연락처로 수락(01m I6) — 공구 전용 링크로 판매하는 제안만")
public record ProposalInviteContactRequest(
        @Schema(description = "이름 — 한글 · 영문 · 빈칸 2 ~ 30자", example = "김소연") String name,
        @Schema(description = "휴대폰 번호 — 010 으로 시작하는 11자리(하이픈은 있어도 된다)", example = "010-1234-5678") String phone,
        @Schema(description = "인스타그램 아이디 — 앞 @ 는 있어도 된다", example = "soyeon.beauty") String instagramId,
        @Schema(description = "[필수] 개인정보 수집 · 이용 동의", example = "true") Boolean privacyAgreed,
        @Schema(description = "[필수] 개인정보 제3자 제공 동의", example = "true") Boolean thirdPartyAgreed) {

    public ProposalContactService.Input toInput() {
        return new ProposalContactService.Input(name, phone, instagramId, Boolean.TRUE.equals(privacyAgreed),
                Boolean.TRUE.equals(thirdPartyAgreed));
    }

    /** 로그에 연락처가 남지 않게 한다. */
    @Override
    public String toString() {
        return "ProposalInviteContactRequest[masked]";
    }
}
