package showroomz.domain.product.type;

/**
 * 상품 정보 제공 고시 칸 하나(64 설계서 3절) — 모든 칸은 글 입력이다. 뜻이 같은 칸은 양식이 달라도 키가 같아, 양식을 바꿔도 적은 내용이 남는다.
 *
 * @param key         {@code productNotice} JSON 의 키
 * @param required    필수 칸
 * @param multiline   긴 칸 — 여러 줄 입력
 * @param placeholder 입력칸 안 회색 예시 — 없으면 null
 */
public record ProductNoticeField(String key, String label, boolean required, boolean multiline, String placeholder) {

    static ProductNoticeField required(String key, String label) {
        return new ProductNoticeField(key, label, true, false, null);
    }

    static ProductNoticeField requiredLong(String key, String label) {
        return new ProductNoticeField(key, label, true, true, null);
    }

    static ProductNoticeField optional(String key, String label, String placeholder) {
        return new ProductNoticeField(key, label, false, false, placeholder);
    }

    ProductNoticeField asRequired() {
        return required ? this : new ProductNoticeField(key, label, true, multiline, placeholder);
    }
}
