package showroomz.global.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 메일 버튼 주소(AF-26 ② · AF-62) — 화면 주소가 바뀌면 설정({@code app.mail-links})만 고친다. */
@Component
public class MailLinks {

    private final String partnerLoginUrl;
    private final String partnerSignupUrl;
    private final String partnerAccountUrl;
    private final String studioLoginUrl;
    private final String studioAccountUrl;
    private final String claimDetailUrl;

    public MailLinks(
            @Value("${app.mail-links.partner-login:https://seller.showroomz.co.kr/login}") String partnerLoginUrl,
            @Value("${app.mail-links.partner-signup:https://seller.showroomz.co.kr/register/market}") String partnerSignupUrl,
            @Value("${app.mail-links.partner-account:https://seller.showroomz.co.kr/store/basic?tab=account}") String partnerAccountUrl,
            @Value("${app.mail-links.studio-login:https://studio.showroomz.co.kr/login}") String studioLoginUrl,
            @Value("${app.mail-links.studio-account:https://studio.showroomz.co.kr/basic-info?tab=account}") String studioAccountUrl,
            @Value("${app.mail-links.claim-detail:https://m.showroomz.co.kr/claim}") String claimDetailUrl) {
        this.partnerLoginUrl = partnerLoginUrl;
        this.partnerSignupUrl = partnerSignupUrl;
        this.partnerAccountUrl = partnerAccountUrl;
        this.studioLoginUrl = studioLoginUrl;
        this.studioAccountUrl = studioAccountUrl;
        this.claimDetailUrl = claimDetailUrl;
    }

    public String partnerLogin() {
        return partnerLoginUrl;
    }

    public String partnerSignup() {
        return partnerSignupUrl;
    }

    /** 파트너센터 기본정보 관리 › 계정 탭. */
    public String partnerAccount() {
        return partnerAccountUrl;
    }

    public String studioLogin() {
        return studioLoginUrl;
    }

    /** 쇼룸 스튜디오 기본정보 관리 › 계정 탭. */
    public String studioAccount() {
        return studioAccountUrl;
    }

    /** 소비자 웹의 반품·교환 상세. */
    public String claimDetail(Long claimId) {
        return claimDetailUrl + "/" + claimId;
    }
}
