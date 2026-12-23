package showroomz.domain.product.type;

/**
 * 화장품 개봉 시 청약철회 제한 표시(수정요청 C · 전자상거래법 제17조②③) — 상품별 적용 여부로 소비자에게 보일 문장을 정한다.
 * 문구는 고정이다 — 브랜드가 직접 쓰는 문구는 다음 버전이라 저장값이 있어도 보이지 않는다(1220 수정계획 6-2 · AA-11).
 * 고시 양식이 화장품이면 등록할 때 기본 켬 · 그 밖은 기본 끔이고, 화장품이 아닌 상품은 첫 마디 「화장품은」을 뺀 문구를 쓴다(64 설계서 4-4).
 */
public final class WithdrawalRestrictionPolicy {

    public static final String DEFAULT_NOTICE = "화장품은 포장을 개봉하거나 사용하면 상품 가치가 현저히 줄어 단순 변심 반품(청약철회)이 제한돼요. "
            + "상품 하자 · 오배송은 개봉했어도 반품할 수 있어요.";

    /** 화장품이 아닌 상품의 문구. */
    public static final String GENERAL_NOTICE = DEFAULT_NOTICE.substring("화장품은 ".length());

    private WithdrawalRestrictionPolicy() {
    }

    /** 표시할 문장 — 제한하지 않는 상품이면 null. */
    public static String noticeOf(boolean restricted, ProductNoticeType type) {
        if (!restricted) {
            return null;
        }
        return type == ProductNoticeType.COSMETICS ? DEFAULT_NOTICE : GENERAL_NOTICE;
    }

    /** 등록할 때 고르지 않았으면 이 값 — 화장품 양식만 처음부터 켠다. */
    public static boolean defaultFor(ProductNoticeType type) {
        return type == ProductNoticeType.COSMETICS;
    }
}
