package showroomz.api.seller.auth.DTO;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 파트너센터 약관 v1.1 제7조② — 면세사업자는 입점 신청을 받지 않는다(12-03_1 수정요청 E). */
@DisplayName("브랜드 입점 신청 — 사업자 구분")
class SellerSignUpRequestBusinessTypeTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"일반과세자", "간이과세자", "법인 사업자", "법인사업자"})
    @DisplayName("법인 · 일반과세 · 간이과세는 받는다")
    void allowed(String businessType) {
        assertThat(validator.validateValue(SellerSignUpRequest.class, "businessType", businessType)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"면세사업자", "면세 사업자"})
    @DisplayName("면세사업자는 400 — 「면세사업자는 입점할 수 없습니다.」")
    void taxExemptRejected(String businessType) {
        Set<ConstraintViolation<SellerSignUpRequest>> violations =
                validator.validateValue(SellerSignUpRequest.class, "businessType", businessType);
        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .containsExactly("면세사업자는 입점할 수 없습니다.");
    }
}
