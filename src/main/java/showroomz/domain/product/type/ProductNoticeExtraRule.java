package showroomz.domain.product.type;

import java.util.ArrayList;
import java.util.List;

import static showroomz.domain.product.type.ProductNoticeField.required;

/** 소분류에 걸린 추가 칸 규칙(64 설계서 3-3) — 양식은 같아도 이 소분류의 상품은 칸이 더 필요하다. */
public enum ProductNoticeExtraRule {

    /** 아동 의류 · 신발 — KC 인증 칸이 필수로 붙는다. */
    KC_REQUIRED {
        @Override
        List<ProductNoticeField> apply(ProductNoticeType type, List<ProductNoticeField> fields) {
            return withRequired(fields, ProductNoticeType.KC);
        }
    },

    /** 의약외품(생리대 · 땀 억제 데오드란트) — 기타 재화 양식의 인증 · 허가 칸이 필수가 된다. */
    PERMIT_REQUIRED {
        @Override
        List<ProductNoticeField> apply(ProductNoticeType type, List<ProductNoticeField> fields) {
            return type == ProductNoticeType.ETC_GOODS ? withRequired(fields, ProductNoticeType.CERTIFICATION) : fields;
        }
    },

    /** 반려동물 사료 · 간식 — 사료관리법 표시 칸 5개가 붙는다. */
    FEED {
        @Override
        List<ProductNoticeField> apply(ProductNoticeType type, List<ProductNoticeField> fields) {
            if (type != ProductNoticeType.ETC_GOODS) {
                return fields;
            }
            List<ProductNoticeField> result = new ArrayList<>(fields);
            result.addAll(FEED_FIELDS);
            return List.copyOf(result);
        }
    };

    static final List<ProductNoticeField> FEED_FIELDS = List.of(
            required("feedName", "사료의 명칭 · 형태"), required("feedRegistrationNumber", "성분등록번호"),
            required("feedRegisteredContent", "등록성분량"), required("feedMaterials", "사용한 원료의 명칭"),
            required("feedExpiry", "유통기한"));

    abstract List<ProductNoticeField> apply(ProductNoticeType type, List<ProductNoticeField> fields);

    /** 이미 있는 칸이면 필수로 바꾸고 없으면 끝에 붙인다. */
    private static List<ProductNoticeField> withRequired(List<ProductNoticeField> fields, ProductNoticeField target) {
        List<ProductNoticeField> result = new ArrayList<>();
        boolean found = false;
        for (ProductNoticeField field : fields) {
            boolean same = field.key().equals(target.key());
            found |= same;
            result.add(same ? field.asRequired() : field);
        }
        if (!found) {
            result.add(target.asRequired());
        }
        return List.copyOf(result);
    }
}
