package showroomz.domain.member.seller.service;

import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * 브랜드 대표자 생년월일 입력 규칙 — 온보딩(12-03new 수정요청 I-6)과 기본정보 직접 수정이 같은 규칙을 쓴다. 저장 형식은 {@code yyyyMMdd}
 * 이고 {@code PersonalDataCipher} 로 암호화한다(이니시스 서브몰 {@code bthDt} · 60 이니시스 전환 계획서 D-4).
 */
public final class RepresentativeBirthdates {

    private static final DateTimeFormatter BASIC = DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    private RepresentativeBirthdates() {
    }

    /** {@code yyyyMMdd} → {@code yyyy.MM.dd}(화면 표기). */
    public static String display(String basic) {
        return basic == null || basic.length() != 8 ? null
                : basic.substring(0, 4) + "." + basic.substring(4, 6) + "." + basic.substring(6);
    }

    /** 어드민 대조표 표기 — 연도만 남긴다(「1985.**.**」). 대표자명과 함께 사업자등록증과 맞춰 보는 최소한이다. */
    public static String mask(String basic) {
        return basic == null || basic.length() != 8 ? null : basic.substring(0, 4) + ".**.**";
    }

    /** {@code yyyy-MM-dd} · {@code yyyyMMdd} → {@code yyyyMMdd}. 비었으면 null · 실제 날짜가 아니거나 미래 · 1900년 이전이면 400. */
    public static String normalize(String value, LocalDate today) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String digits = value.replaceAll("[^0-9]", "");
        try {
            LocalDate date = LocalDate.parse(digits, BASIC);
            if (date.isAfter(today) || date.getYear() < 1900) {
                throw new BusinessException(ErrorCode.INVALID_BIRTHDAY_FORMAT);
            }
            return digits;
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_BIRTHDAY_FORMAT);
        }
    }
}
