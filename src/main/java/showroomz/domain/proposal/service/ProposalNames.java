package showroomz.domain.proposal.service;

import java.util.List;
import java.util.Objects;

/**
 * 인플루언서에게 보이는 이름(AK-77 · 69 계획 3-3) — 담은 상품으로 만든다. 브랜드가 적은 제목은 브랜드만 보는 메모라
 * 링크 · 스레드 · 알림 · PDF 에는 이 이름만 쓴다.
 */
public final class ProposalNames {

    /** 계약 공구명 칸의 길이. */
    public static final int GROUP_BUY_TITLE_MAX = 40;
    private static final String FALLBACK = "상품";

    private ProposalNames() {
    }

    /** 「글로우 세럼 50ml 공구 제안」 · 「수분 크림 60ml 외 2종 공구 제안」. */
    public static String proposalName(List<String> productNames) {
        return first(productNames) + others(productNames) + " 공구 제안";
    }

    /** 계약 공구명 「수분 크림 60ml 외 2종 공구」 — 40자를 넘으면 상품명만 줄이고 뒤는 남긴다. */
    public static String groupBuyTitle(List<String> productNames) {
        String tail = others(productNames) + " 공구";
        String name = first(productNames);
        int room = GROUP_BUY_TITLE_MAX - tail.length();
        if (name.length() > room) {
            int end = room - 1;
            if (Character.isHighSurrogate(name.charAt(end - 1))) {
                end--;
            }
            name = name.substring(0, end).stripTrailing() + "…";
        }
        return name + tail;
    }

    static List<String> namesOf(ProposalSnapshotContent content) {
        return content.items() == null ? List.of()
                : content.items().stream().map(ProposalSnapshotContent.Item::name).toList();
    }

    private static String first(List<String> names) {
        String name = names == null ? null : names.stream().filter(Objects::nonNull).findFirst().orElse(null);
        return name == null || name.isBlank() ? FALLBACK : name.strip();
    }

    private static String others(List<String> names) {
        return names == null || names.size() <= 1 ? "" : " 외 " + (names.size() - 1) + "종";
    }
}
