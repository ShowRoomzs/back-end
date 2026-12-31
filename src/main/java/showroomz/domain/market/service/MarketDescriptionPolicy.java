package showroomz.domain.market.service;

/** 브랜드 소개({@code Market.marketDescription}) 정리 — 앞뒤 공백 제거 · 줄바꿈 허용 · 빈 값이면 null. 새 제안서의 소개 처음 값으로 쓴다. */
public final class MarketDescriptionPolicy {

    private MarketDescriptionPolicy() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.replace("\r\n", "\n").strip();
        return s.isEmpty() ? null : s;
    }
}
