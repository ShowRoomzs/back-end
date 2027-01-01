package showroomz.global.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 공구 제안서 운영 값(69 계획 3-6 · 3-9). 배치를 켜고 끄는 값은 각 스케줄러가 따로 읽는다. */
@Getter
@Setter
@ConfigurationProperties(prefix = "proposal")
public class ProposalProperties {

    /**
     * 공구 전용 링크 제안에서 연락처를 받는가. 기본은 켜짐이고, 멈춰야 하면 {@code PROPOSAL_CONTACT_ACCEPT_ENABLED=false} 로 끈다.
     * 꺼져 있는 동안은 「공구 전용 링크로 판매」도 새로 고를 수 없다(링크를 받은 사람이 수락할 방법이 없다).
     */
    private boolean contactAcceptEnabled = true;
    /** 연락처 화면의 동의 글 판 번호 — 받은 연락처와 함께 남긴다. */
    private String contactConsentVersion = "v1.1";
    private VisitorCookie visitorCookie = new VisitorCookie();
    private RateLimit rateLimit = new RateLimit();

    /** 제안 링크를 연 브라우저를 구분하는 쿠키 — 임의 값뿐이고 DB 에는 해시만 남는다. */
    @Getter
    @Setter
    public static class VisitorCookie {
        private String name = "showroomz_pv";
        private String path = "/v1";
        /** 스튜디오와 API 가 같은 사이트면 Lax, 다른 사이트(개발 주소)면 None. */
        private String sameSite = "Lax";
        private boolean secure = true;
        private int maxAgeDays = 180;
    }

    /** 제안 링크의 IP 당 1분 요청 수 — 앱 안에서 여러 사람이 같은 IP 를 쓸 수 있어 조회는 넉넉하다. */
    @Getter
    @Setter
    public static class RateLimit {
        private int readPerMinute = 60;
        private int answerPerMinute = 10;
    }
}
