package showroomz.api.seller.product.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.category.entity.Category;
import showroomz.domain.category.repository.CategoryRepository;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.type.ProductGroupBuyStatus;
import showroomz.domain.product.type.ProductNoticeField;
import showroomz.domain.product.type.ProductNoticeType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 상품의 카테고리 · 고시 양식 · 고시 칸 저장(수정요청 AE · 64 설계서 4절). 등록과 수정이 같은 규칙을 쓴다.
 *
 * <ol>
 *   <li>새로 고르는 카테고리는 새 목록의 소분류여야 한다(옛 목록 · 하위가 있는 카테고리 불가).</li>
 *   <li>양식을 보내지 않으면 소분류 기본 양식이다. 기본과 다른 양식이면 「직접 변경」으로 남긴다(사유 없음).</li>
 *   <li>공구에 연결된 동안에는 진열 여부와 관계없이 카테고리 · 양식을 바꿀 수 없다.</li>
 *   <li>양식이 달라지면 고시 칸도 함께 받는다 — 필수 칸이 빠졌거나 그 양식에 없는 칸이면 400.</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
public class ProductNoticeWriter {

    private static final int MAX_VALUE_LENGTH = 5_000;

    private final CategoryRepository categoryRepository;
    private final ObjectMapper objectMapper;

    public void applyNew(Product product, Long categoryId, ProductNoticeType requested, Map<String, String> notice) {
        Category category = selectable(categoryId);
        product.setCategory(category);
        setType(product, category, requested != null ? requested : category.noticeTypeOrDefault());
        if (notice == null) {
            throw new BusinessException(ErrorCode.PRODUCT_NOTICE_REQUIRED);
        }
        product.setProductNotice(toJson(product, notice));
    }

    /** 수정 — 보내지 않은 값은 그대로 둔다. */
    public void applyChange(Product product, Long categoryId, ProductNoticeType requested, Map<String, String> notice) {
        Category current = product.getCategory();
        boolean categoryChanged = categoryId != null
                && (current == null || !Objects.equals(current.getCategoryId(), categoryId));
        ProductNoticeType previous = product.getNoticeType();
        Category category = categoryChanged ? selectable(categoryId) : current;
        ProductNoticeType next = requested != null ? requested
                : categoryChanged ? category.noticeTypeOrDefault() : previous;
        if ((categoryChanged || next != previous) && isConnected(product)) {
            throw new BusinessException(ErrorCode.PRODUCT_CATEGORY_LOCKED);
        }
        product.setCategory(category);
        if (categoryChanged || next != previous) {
            setType(product, category, next);
        }
        if (notice != null) {
            product.setProductNotice(toJson(product, notice));
        } else if (next != previous) {
            throw new BusinessException(ErrorCode.PRODUCT_NOTICE_REQUIRED);
        }
    }

    private Category selectable(Long categoryId) {
        Category category = categoryRepository.findByCategoryId(categoryId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        if (category.isLegacy() || categoryRepository.existsByParent(category)) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_SELECTABLE);
        }
        return category;
    }

    private static void setType(Product product, Category category, ProductNoticeType type) {
        product.setNoticeType(type);
        product.setNoticeTypeOverridden(category != null && type != category.noticeTypeOrDefault());
    }

    private static boolean isConnected(Product product) {
        ProductGroupBuyStatus status = product.getGroupBuyStatus();
        return status != null && status.isConnected();
    }

    private String toJson(Product product, Map<String, String> notice) {
        Category category = product.getCategory();
        List<ProductNoticeField> fields = product.getNoticeType()
                .fieldsFor(category == null ? null : category.getNoticeExtraRule());
        Set<String> keys = fields.stream().map(ProductNoticeField::key).collect(Collectors.toSet());
        Map<String, String> values = new LinkedHashMap<>();
        notice.forEach((key, value) -> {
            if (value == null || value.isBlank()) {
                return;
            }
            if (!keys.contains(key)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        "%s 양식에 없는 고시 칸이에요: %s".formatted(product.getNoticeType().getLabel(), key));
            }
            if (value.length() > MAX_VALUE_LENGTH) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "고시 칸은 5,000자까지 적을 수 있어요.");
            }
        });
        for (ProductNoticeField field : fields) {
            String value = notice.get(field.key());
            boolean blank = value == null || value.isBlank();
            if (blank && field.required()) {
                throw new BusinessException(ErrorCode.PRODUCT_NOTICE_REQUIRED,
                        "상품 정보 제공 고시의 「%s」 칸을 적어 주세요.".formatted(field.label()));
            }
            if (!blank) {
                values.put(field.key(), value.strip());
            }
        }
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
