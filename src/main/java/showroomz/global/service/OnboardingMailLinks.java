package showroomz.global.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 입점 결과 메일의 버튼 주소(AF-26 ②) — 화면 주소가 바뀌면 설정만 고친다. */
@Component
public class OnboardingMailLinks {

    private final String partnerLoginUrl;
    private final String partnerSignupUrl;
    private final String studioLoginUrl;

    public OnboardingMailLinks(
            @Value("${app.mail-links.partner-login:https://seller.showroomz.co.kr/login}") String partnerLoginUrl,
            @Value("${app.mail-links.partner-signup:https://seller.showroomz.co.kr/register/market}") String partnerSignupUrl,
            @Value("${app.mail-links.studio-login:https://studio.showroomz.co.kr/login}") String studioLoginUrl) {
        this.partnerLoginUrl = partnerLoginUrl;
        this.partnerSignupUrl = partnerSignupUrl;
        this.studioLoginUrl = studioLoginUrl;
    }

    public String partnerLogin() {
        return partnerLoginUrl;
    }

    public String partnerSignup() {
        return partnerSignupUrl;
    }

    public String studioLogin() {
        return studioLoginUrl;
    }
}
