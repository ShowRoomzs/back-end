package showroomz.api.common.product.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.common.product.dto.ProductNoticeDto;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.type.ProductNoticeExtraRule;
import showroomz.domain.product.type.ProductNoticeField;
import showroomz.domain.product.type.ProductNoticeType;

import java.util.Arrays;
import java.util.List;

/** 저장된 고시 JSON → 칸 이름이 붙은 줄(64 설계서 5절). 소비자 상세 · 운영팀 계약 검토 · 상품 상세가 같이 쓴다. */
@Component
@RequiredArgsConstructor
public class ProductNoticeViews {

    private final ObjectMapper objectMapper;

    /** 적은 칸만 양식 순서대로 — 고시가 없거나 읽을 수 없으면 빈 목록. */
    public List<ProductNoticeDto.Item> items(Product product) {
        String json = product.getProductNotice();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode values;
        try {
            values = objectMapper.readTree(json);
            if (values.isTextual()) {
                values = objectMapper.readTree(values.asText());
            }
        } catch (JsonProcessingException e) {
            return List.of();
        }
        JsonNode source = values;
        return product.getNoticeType().displayFields().stream()
                .filter(field -> !source.path(field.key()).asText("").isBlank() && !source.path(field.key()).isNull())
                .map(field -> new ProductNoticeDto.Item(field.key(), field.label(), source.path(field.key()).asText()))
                .toList();
    }

    public static List<ProductNoticeDto.Form> forms() {
        return Arrays.stream(ProductNoticeType.values()).map(type -> new ProductNoticeDto.Form(type, type.getLabel(),
                fields(type.getFields()), Arrays.stream(ProductNoticeExtraRule.values())
                .filter(rule -> !type.fieldsFor(rule).equals(type.getFields()))
                .filter(rule -> rule != ProductNoticeExtraRule.KC_REQUIRED
                        || type == ProductNoticeType.CLOTHING || type == ProductNoticeType.SHOES)
                .map(rule -> new ProductNoticeDto.RuleFields(rule, fields(type.fieldsFor(rule)))).toList())).toList();
    }

    private static List<ProductNoticeDto.Field> fields(List<ProductNoticeField> fields) {
        return fields.stream().map(f -> new ProductNoticeDto.Field(f.key(), f.label(), f.required(), f.multiline(),
                f.placeholder())).toList();
    }
}
