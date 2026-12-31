package showroomz.domain.common;

/**
 * 어드민 거래 화면의 한 칸 검색(68 계획 3-9 · AH-21 · AH-28 · AH-30) — 주문 · 반품·교환 · 환불이 같은 규칙을 쓴다.
 *
 * <ul>
 *   <li>두 글자부터 찾는다 — 그보다 짧으면 0건({@link #tooShort()})</li>
 *   <li>기간 · 탭 · 조건을 무시하고 전체에서 찾는다(호출자가 조건을 걸지 않는다)</li>
 *   <li>숫자뿐이면 번호 계열도 함께 본다 — 네 자리면 연락처 뒤 4자리, 네 자리부터 송장번호 일부</li>
 * </ul>
 *
 * 연락처는 평문 열이라 뒤 4자리를 따로 저장하지 않고 끝 일치로 찾는다.
 *
 * @param text   앞뒤 공백을 뺀 검색어
 * @param digits 숫자 · 하이픈 · 공백뿐인 검색어의 숫자 — 그 밖이면 null
 */
public record AdminKeywordQuery(String text, String digits) {

    public static final int MIN_LENGTH = 2;
    private static final int PHONE_TAIL = 4;
    private static final int INVOICE_MIN = 4;

    /** @return 검색어가 비었으면 null — 검색하지 않는다 */
    public static AdminKeywordQuery of(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        String digits = text.matches("[0-9\\-\\s]*[0-9][0-9\\-\\s]*") ? text.replaceAll("[^0-9]", "") : null;
        return new AdminKeywordQuery(text, digits);
    }

    public boolean tooShort() {
        return text.length() < MIN_LENGTH;
    }

    /** 연락처 뒤 4자리 — 숫자 네 자리일 때만. 아니면 null. */
    public String phoneTail() {
        return digits != null && digits.length() == PHONE_TAIL ? digits : null;
    }

    /** 송장번호 일부 — 숫자 네 자리부터. 아니면 null. */
    public String invoiceDigits() {
        return digits != null && digits.length() >= INVOICE_MIN ? digits : null;
    }

    /** 접두사 번호({@code CLM-3012} · {@code RFD-918}) 또는 숫자만 적은 번호의 id. 아니면 null. */
    public Long idOf(String prefix) {
        String value = text.regionMatches(true, 0, prefix, 0, prefix.length())
                ? text.substring(prefix.length()).replaceFirst("^-", "") : digits;
        if (value == null || !value.matches("\\d{1,18}")) {
            return null;
        }
        return Long.parseLong(value);
    }
}
