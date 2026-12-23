package showroomz.domain.market.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 브랜드 소개({@code Market.marketDescription}) 규칙(61 설계서 0-8) — 1,000자 · 앞뒤 공백 제거 · 줄바꿈 허용 · 빈 값이면 null.
 * 제안서 저장과 프로필 화면(Y-15)이 같이 쓴다. 기획 제외 {@code MarketService} 의 30자 검사는 고치지 않는다.
 */
public final class MarketDescriptionPolicy {

    public static final int MAX_LENGTH = 1000;

    private MarketDescriptionPolicy() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.replace("\r\n", "\n").strip();
        return s.isEmpty() ? null : s;
    }

    public static boolean isTooLong(String normalized) {
        return normalized != null && normalized.codePointCount(0, normalized.length()) > MAX_LENGTH;
    }

    /** 덮어쓰기 방지용 해시(3-5) — 화면이 읽은 값과 지금 값이 같은지만 본다. null 은 빈 문자열로 본다. */
    public static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
