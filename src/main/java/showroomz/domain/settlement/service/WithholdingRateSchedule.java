package showroomz.domain.settlement.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.global.config.properties.SettlementProperties;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;

/**
 * 비사업자 원천징수 세율표(68 계획 3-1 · AI-29 · 결정 7-38) — 지급일(한국 날짜)에 맞는 소득세 · 지방소득세율을 고른다.
 *
 * <p>정산을 만들 때는 지급 예정일로, 확정할 때는 확정으로 정해진 지급 예정일로, 지급 직전에는 실제 지급일로 다시 본다. 고른 세율은 정산 행에
 * 저장되고, 원천징수영수증 · 원천세 신고 자료는 저장된 값을 쓴다.
 */
@Component
@RequiredArgsConstructor
public class WithholdingRateSchedule {

    private final SettlementProperties properties;

    /** 원천징수 세율 한 쌍. */
    public record Rate(BigDecimal income, BigDecimal local) {

        /** 소득세 + 지방소득세 — 화면 표기용(예: 2.2%). */
        public BigDecimal total() {
            return income.add(local);
        }

        public boolean sameAs(BigDecimal otherIncome, BigDecimal otherLocal) {
            return otherIncome != null && otherLocal != null
                    && income.compareTo(otherIncome) == 0 && local.compareTo(otherLocal) == 0;
        }
    }

    /** {@code payDate} 에 적용할 세율 — 시작일이 {@code payDate} 이하인 줄 가운데 가장 늦은 것. */
    public Rate rateOn(LocalDate payDate) {
        return properties.getWithholdingRates().stream()
                .filter(r -> r.getFrom() != null && !r.getFrom().isAfter(payDate))
                .max(Comparator.comparing(SettlementProperties.WithholdingRate::getFrom))
                .map(r -> new Rate(r.getIncome(), r.getLocal()))
                .orElseThrow(() -> new IllegalStateException("원천징수 세율표에 " + payDate + " 에 적용할 줄이 없다"));
    }

    /** 세율 표기 — 0.022 → 「2.2%」, 0.033 → 「3.3%」. 서버가 「3.3%」를 글자로 박지 않는다(AI-30). */
    public static String label(BigDecimal totalRate) {
        if (totalRate == null) {
            return null;
        }
        BigDecimal percent = totalRate.movePointRight(2).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return percent.toPlainString() + "%";
    }

    /** 오늘 지급한다면 쓸 세율의 표기 — 정산이 없는 화면(변경 요청 · 계약 · 성과)의 안내용. */
    public String labelOn(LocalDate date) {
        return label(rateOn(date).total());
    }

    /**
     * 지급 방식 표기 — 원천징수면 오늘 세율을 붙여 「원천징수 2.2%」, 세금계산서면 그대로. 계약 · 회원 상세처럼 아직 정산이 없는 화면용
     * (정산이 있는 화면은 정산 행에 저장된 세율을 쓴다).
     */
    public String typeLabel(showroomz.domain.contract.type.WithholdingType type) {
        if (type == null) {
            return null;
        }
        return type == showroomz.domain.contract.type.WithholdingType.WITHHOLDING_3_3
                ? type.getLabel() + " " + labelOn(showroomz.global.utils.KstDates.today())
                : type.getLabel();
    }
}
