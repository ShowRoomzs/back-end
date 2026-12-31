package showroomz.global.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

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

    private Metrics metrics = new Metrics();

    @Getter
    @Setter
    public static class Metrics {
        /** 재공구 · 재계약 판정 기간(일) — 시안 ⓐ [근거 대기] 가정값. */
        private int regroupbuyWindowDays = 60;

        /** 플랫폼 수수료 정상 요율 — 베타 0% 동안 「예상」 수익 계산에만 쓴다. */
        private BigDecimal standardFeeRate = new BigDecimal("0.02");
    }
}
