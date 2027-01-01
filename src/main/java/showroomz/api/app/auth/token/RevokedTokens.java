package showroomz.api.app.auth.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;

/**
 * 유출되어 못 쓰게 막은 토큰 — 공개 API 명세에 실려 있던 샘플 4개(만료 2027-08 · 2027-01-01 요청 2절).
 *
 * <p>서명 키를 바꾸면 전원이 로그아웃되고, 개인정보 암호화 키가 비어 있는 환경은 서명 키로 복호화하므로 키 교체 대신 이 토큰들만
 * 거절한다. 원문은 저장소에 남기지 않고 SHA-256 만 둔다. 만료일이 지나면 지워도 된다.
 */
final class RevokedTokens {

    private static final Set<String> SHA256 = Set.of(
            "1b7517ae16ac1809dce3a67f8958446e946fefc75266e8476eacc6c9e77bdb1a",
            "d16f1aab7218d052b9817c1347eb04693eb1647412aff79bbea5cb8e9de83eb4",
            "914a163e04a87578c519ac4d8b6b5882a1ec23e0ccfcee06709d135c98632340",
            "e6a722b8d9ed74c525a5d1b22e7f84b1d9fe0428fd4cb0a706611eed228f687e");

    private RevokedTokens() {
    }

    static boolean contains(String token) {
        return token != null && SHA256.contains(sha256(token));
    }

    private static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
