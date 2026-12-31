package showroomz.api.delivery1229;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.common.AdminDuePolicy;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 68 계획 5단계 · AH-5 — 지연배상금. */
@DisplayName("[단위] 68 5단계 — 지연배상금(AH-5)")
class Delivery1229Stage5DueTest {

    private static final LocalDateTime DUE = LocalDateTime.of(2027, 1, 6, 23, 59, 59);

    @Test
    @DisplayName("환불액 × 15% × 늦은 날수 ÷ 365 · 원 미만 올림 — 기한 안이면 0")
    void compensation() {
        assertThat(AdminDuePolicy.delayCompensation(30_000, DUE, DUE.minusHours(1))).isZero();
        // 30,000 × 0.15 × 1 ÷ 365 = 12.33 → 13
        assertThat(AdminDuePolicy.delayCompensation(30_000, DUE, DUE.plusHours(10))).isEqualTo(13);
        // 30,000 × 0.15 × 10 ÷ 365 = 123.28 → 124
        assertThat(AdminDuePolicy.delayCompensation(30_000, DUE, DUE.plusDays(10))).isEqualTo(124);
        assertThat(AdminDuePolicy.delayCompensation(0, DUE, DUE.plusDays(10))).isZero();
        assertThat(AdminDuePolicy.delayCompensation(30_000, null, DUE)).isZero();
    }
}
