package showroomz.domain.proposal.service;

import java.security.SecureRandom;

/**
 * 초대 코드(61 설계서 0-7 · Q4) — Crockford Base32 8자(헷갈리는 I · L · O · U 없음). 로그인 없이 조건이 다 보이는 주소라
 * 추측하기 어렵게 8자(32^8 ≈ 1조)로 둔다. 겹치면 부른 쪽이 다시 뽑는다.
 */
public final class InviteCodeGenerator {

    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public static final int LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private InviteCodeGenerator() {
    }

    public static String next() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** 받은 코드 정리 — 대문자 · 헷갈리는 글자 바꿈(O→0 · I/L→1). 형식이 틀리면 null. */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.strip().toUpperCase().replace('O', '0').replace('I', '1').replace('L', '1');
        if (s.length() != LENGTH) {
            return null;
        }
        for (char c : s.toCharArray()) {
            if (ALPHABET.indexOf(c) < 0) {
                return null;
            }
        }
        return s;
    }
}
