package showroomz.api.delivery1229;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.settlement.service.SettlementAmounts;
import showroomz.domain.settlement.service.SettlementCalculator;
import showroomz.domain.settlement.service.SettlementInput;
import showroomz.domain.settlement.service.SettlementRates;
import showroomz.domain.settlement.service.WithholdingRateSchedule;
import showroomz.global.config.properties.SettlementProperties;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 68 계획 1단계 — 원천징수 세율표(AI-29) · 원천세를 브랜드에게(AI-31) · 승인번호 형식(AI-36).
 */
@DisplayName("68 1단계 — 원천징수 2.2% · 브랜드 입금 금액 · 승인번호")
class Delivery1229Stage1TaxTest {

    private final WithholdingRateSchedule schedule = new WithholdingRateSchedule(new SettlementProperties());
    private final SettlementCalculator calculator = new SettlementCalculator();

    @Test
    @DisplayName("AI-29 — 2026-12-31 지급은 3.3%, 2027-01-01 지급부터 2.2%")
    void rateBoundary() {
        WithholdingRateSchedule.Rate dec = schedule.rateOn(LocalDate.of(2026, 12, 31));
        WithholdingRateSchedule.Rate jan = schedule.rateOn(LocalDate.of(2027, 1, 1));

        assertThat(dec.income()).isEqualByComparingTo("0.03");
        assertThat(dec.local()).isEqualByComparingTo("0.003");
        assertThat(jan.income()).isEqualByComparingTo("0.02");
        assertThat(jan.local()).isEqualByComparingTo("0.002");
        assertThat(WithholdingRateSchedule.label(dec.total())).isEqualTo("3.3%");
        assertThat(WithholdingRateSchedule.label(jan.total())).isEqualTo("2.2%");
        assertThat(schedule.labelOn(LocalDate.of(2027, 6, 1))).isEqualTo("2.2%");
    }

    @Test
    @DisplayName("AI-29 예시 — 리워드 548,000원 · 소득세 10,960 + 지방소득세 1,096 → 인플루언서 535,944 · 브랜드 입금 = 브랜드 몫 + 12,056")
    void example548000() {
        WithholdingRateSchedule.Rate jan = schedule.rateOn(LocalDate.of(2027, 1, 5));
        SettlementRates rates = new SettlementRates(new BigDecimal("0.03"), BigDecimal.ZERO, new BigDecimal("0.10"),
                jan.income(), jan.local(), true);
        SettlementAmounts a = calculator.calculate(new SettlementInput(5_480_000, 548_000, 0, 0, 0, 0,
                CreatorBusinessType.INDIVIDUAL, rates));

        assertThat(a.withholdingIncomeAmount()).isEqualTo(10_960);
        assertThat(a.withholdingLocalAmount()).isEqualTo(1_096);
        assertThat(a.withholdingAmount()).isEqualTo(12_056);
        assertThat(a.creatorPayoutAmount()).isEqualTo(535_944);
        assertThat(a.brandDepositAmount()).isEqualTo(a.brandPayoutAmount() + 12_056);
        calculator.verify(a);
    }

    @Test
    @DisplayName("AI-31 — 사업자 인플루언서는 원천징수가 없어 브랜드 입금 = 브랜드 몫")
    void businessCreatorNoWithholding() {
        SettlementRates rates = new SettlementRates(new BigDecimal("0.03"), BigDecimal.ZERO, new BigDecimal("0.10"),
                new BigDecimal("0.02"), new BigDecimal("0.002"), true);
        SettlementAmounts a = calculator.calculate(new SettlementInput(5_480_000, 548_000, 0, 0, 0, 0,
                CreatorBusinessType.BUSINESS, rates));

        assertThat(a.withholdingAmount()).isZero();
        assertThat(a.brandDepositAmount()).isEqualTo(a.brandPayoutAmount());
    }

    @ParameterizedTest
    @ValueSource(strings = {"20270105-41000000-0a1b2c3d", "2027010541000000AB12CD34", " 20270105 41000000 0a1b2c3d "})
    @DisplayName("AI-36 — 뒤 16자리에 영어가 있어도 받고 하이픈 · 대소문자와 관계없이 XXXXXXXX-XXXXXXXX-XXXXXXXX 소문자로 저장")
    void approvalNumberAccepted(String input) throws Exception {
        String stored = approval(input);
        assertThat(stored).matches("^\\d{8}-[0-9a-z]{8}-[0-9a-z]{8}$");
        assertThat(stored.replace("-", "")).hasSize(24);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027010A-41000000-0a1b2c3d", "20270105-41000000-0a1b2c3", "20270105-41000000-0a1b2c3d9",
            "20270105_41000000_0a1b2c3d"})
    @DisplayName("AI-36 — 앞 8자리에 영어 · 자릿수 틀림 · 다른 기호는 400")
    void approvalNumberRejected(String input) {
        assertThatThrownBy(() -> approval(input)).hasRootCauseInstanceOf(
                showroomz.global.error.exception.BusinessException.class);
    }

    private static String approval(String input) throws Exception {
        Method m = Class.forName("showroomz.domain.settlement.service.SettlementTaxDocumentService")
                .getDeclaredMethod("requireApprovalNumber", String.class);
        m.setAccessible(true);
        return (String) m.invoke(null, input);
    }
}
