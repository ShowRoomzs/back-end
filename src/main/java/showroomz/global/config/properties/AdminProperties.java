package showroomz.global.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 어드민 운영 정책값(1017 설계서 6 · 7) — 홈 할 일 · 운영 지표가 같은 기준을 읽는다. 시안 [근거 대기] 항목은 가정값이며 여기서만 바꾼다.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "admin")
public class AdminProperties {

    /** 1:1 문의 답변 기한(영업 시간 · 주말 · 공휴일 제외) — 계산은 {@code AdminDuePolicy} 한 곳. 나머지 기한은 3영업일로 고정이다(AF-3). */
    private int inquirySlaHours = 24;

    /** 세금계산서 발행 마감 몇 영업일 전부터 「기한 임박」으로 올리는가(어드민 홈 rev.4 ②). */
    private int taxInvoiceDueSoonBusinessDays = 5;

    /**
     * 상품 문의 답변 기한을 켠 날(한국 날짜 · 68 계획 AJ-30 ⑤) — 이보다 먼저 들어온 답변 대기 문의는 이날부터 3영업일로 센다. 비워 두면 문의한
     * 날부터 센다.
     */
    private LocalDate productInquiryDueStartDate;

    private Metrics metrics = new Metrics();

    @Getter
    @Setter
    public static class Metrics {
        /**
         * 서비스를 연 날(한국 날짜 · AI-39) — 이보다 앞 기간은 볼 수 없고, 앞 기간이 이보다 먼저 시작하면 견주지 않는다. 비워 두면 둘 다
         * 하지 않는다.
         */
        private LocalDate serviceOpenDate;

        /** 플랫폼 수수료 정상 요율 — 베타 0% 동안 「예상」 수익 계산에만 쓴다. */
        private BigDecimal standardFeeRate = new BigDecimal("0.02");
    }
}
