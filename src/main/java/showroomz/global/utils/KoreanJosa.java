package showroomz.global.utils;

/** 받침에 따라 조사를 고른다 — 「퓨어랩이」 · 「소연이가」가 아니라 「소연이」. 한글이 아닌 끝 글자는 받침 없음으로 본다. */
public final class KoreanJosa {

    private KoreanJosa() {
    }

    /** 주격 「이/가」. */
    public static String iGa(String word) {
        return word == null ? "" : word + (hasFinal(word) ? "이" : "가");
    }

    /** 목적격 「을/를」. */
    public static String eulReul(String word) {
        return word == null ? "" : word + (hasFinal(word) ? "을" : "를");
    }

    /** 따옴표로 감싼 말 뒤에 붙일 목적격 조사만 — 「'릴스 1차 초안'을」. */
    public static String eulReulOnly(String word) {
        return hasFinal(word == null ? "" : word) ? "을" : "를";
    }

    /** 따옴표로 감싼 말 뒤에 붙일 주격 조사만. */
    public static String iGaOnly(String word) {
        return hasFinal(word == null ? "" : word) ? "이" : "가";
    }

    static boolean hasFinal(String word) {
        if (word.isEmpty()) {
            return false;
        }
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return false;
        }
        return (last - 0xAC00) % 28 != 0;
    }
}
