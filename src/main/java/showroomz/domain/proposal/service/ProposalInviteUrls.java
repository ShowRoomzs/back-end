package showroomz.domain.proposal.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 초대 링크 주소(61 설계서 12-1 · Q19) — 스튜디오 도메인은 환경마다 다르므로 설정값으로 둔다.
 * 기본값은 운영 스튜디오(CORS 기준 {@code studio.showroomz.co.kr}). 시안의 {@code .com} 은 쓰지 않는다.
 */
@Component
public class ProposalInviteUrls {

    private final String baseUrl;

    public ProposalInviteUrls(@Value("${proposal.invite-base-url:https://studio.showroomz.co.kr/invite/}") String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
    }

    public String of(String code) {
        return code == null ? null : baseUrl + code;
    }
}
