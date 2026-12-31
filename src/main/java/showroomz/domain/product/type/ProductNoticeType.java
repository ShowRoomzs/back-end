package showroomz.domain.product.type;

import lombok.Getter;

import java.util.ArrayList;
import java.util.List;

import static showroomz.domain.product.type.ProductNoticeField.optional;
import static showroomz.domain.product.type.ProductNoticeField.required;
import static showroomz.domain.product.type.ProductNoticeField.requiredLong;

/**
 * 상품 정보 제공 고시 양식 22종(수정요청 AE · 64 설계서 3절). 칸은 이름과 필수 여부만 정하고 전부 글로 받는다(12.20 결정).
 *
 * <p>화장품 11칸의 키는 예전 {@code productNotice} 와 같다 — 이미 저장된 상품과 소비자 앱이 그대로 읽는다.
 */
@Getter
public enum ProductNoticeType {

    COSMETICS("화장품", required("capacityWeight", "용량 · 중량"), required("mainSpecs", "제품 주요 사양"),
            required("expirationPeriod", "사용기한 · 개봉 후 사용기간"), required("usageMethod", "사용방법"),
            required("manufacturerSeller", "화장품제조업자 · 책임판매업자"), required("origin", "제조국"),
            requiredLong("ingredients", "전성분"), required("functionalCosmeticApproval", "기능성 화장품 식약처 심사필 여부"),
            requiredLong("precautions", "사용할 때 주의사항"), required("qualityAssurance", "품질보증기준"),
            required("customerServicePhone", "소비자상담 전화번호")),

    CLOTHING("의류", required("productMaterial", "제품 소재"), required("color", "색상"), required("dimensions", "치수"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("careInstructions", "세탁방법 · 취급 주의사항"), required("manufacturedMonth", "제조연월"),
            required("qualityAssurance", "품질보증기준"), required("afterService", "A/S 책임자 · 전화번호")),

    SHOES("구두/신발", required("mainMaterial", "제품 주소재"), required("color", "색상"), required("footSize", "치수 · 발길이"),
            optional("heelHeight", "굽 높이", "굽이 있는 여성화면 적어요(cm)"), required("manufacturer", "제조자(수입자)"),
            required("origin", "제조국"), requiredLong("handlingPrecautions", "취급 시 주의사항"),
            required("qualityAssurance", "품질보증기준"), required("afterService", "A/S 책임자 · 전화번호")),

    BAG("가방", required("kind", "종류"), required("material", "소재"), required("color", "색상"), required("size", "크기"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("handlingPrecautions", "취급 시 주의사항"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    FASHION_GOODS("패션잡화", required("kind", "종류"), required("material", "소재"), required("size", "크기 · 치수"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("handlingPrecautions", "취급 시 주의사항"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    AGRICULTURAL("농수축산물", required("itemName", "품목 또는 명칭"), required("packageContents", "포장단위별 내용물의 용량(중량) · 수량 · 크기"),
            required("producer", "생산자(수입자)"), required("placeOfOrigin", "원산지"),
            required("producedAt", "제조연월일(포장일 · 생산연도)"), required("expiryDate", "소비기한"),
            optional("legalLabel", "관련 법상 표시사항", "유전자변형 · 지리적 표시 · 축산물 등급 · 이력번호가 있으면 적어요"),
            optional("importNotice", "수입신고 문구", "수입 식품이면 「수입식품안전관리 특별법에 따른 수입신고를 필함」"),
            required("composition", "상품 구성"), required("storageMethod", "보관방법 · 취급방법"),
            requiredLong("safetyPrecautions", "소비자 안전 주의사항"), required("customerServicePhone", "소비자상담 전화번호")),

    PROCESSED_FOOD("가공식품", required("productName", "제품명"), required("foodType", "식품의 유형"),
            required("producerAddress", "생산자 · 소재지"), required("manufacturedExpiry", "제조연월일 · 소비기한"),
            required("contents", "내용량 · 수량"), requiredLong("rawMaterials", "원재료명 · 함량"),
            optional("nutrition", "영양성분", "영양성분 표시 대상이면 적어요"),
            optional("geneticallyModified", "유전자변형식품 여부", "해당하면 적어요"),
            requiredLong("safetyPrecautions", "소비자 안전 주의사항"),
            optional("importNotice", "수입식품 문구", "수입 식품이면 「수입식품안전관리 특별법에 따른 수입신고를 필함」"),
            required("customerServicePhone", "소비자상담 전화번호")),

    HEALTH_FOOD("건강기능식품", required("productName", "제품명"), required("producerAddress", "제조업소 명칭 · 소재지"),
            required("expiryStorage", "소비기한 · 보관방법"), required("contents", "내용량 · 수량"),
            requiredLong("rawMaterials", "원료명 · 함량"), required("nutrition", "영양정보"), required("functionality", "기능정보"),
            requiredLong("intakeGuide", "섭취량 · 방법 · 주의사항"), required("notMedicineNotice", "의약품 아님 문구"),
            optional("geneticallyModified", "유전자변형 건강기능식품 여부", "해당하면 적어요"),
            optional("importNotice", "수입 문구", "수입 제품이면 적어요"),
            requiredLong("safetyPrecautions", "소비자 안전 주의사항"),
            required("customerServicePhone", "소비자상담 전화번호")),

    KITCHENWARE("주방용품", required("modelName", "품명 · 모델명"), required("material", "재질"), required("components", "구성품"),
            required("size", "크기"), required("releaseMonth", "동일모델 출시년월"), required("manufacturer", "제조자(수입자)"),
            required("origin", "제조국"),
            optional("importNotice", "수입 식품용 기구 신고 문구", "수입 제품이면 「수입식품안전관리 특별법에 따른 수입신고를 필함」"),
            required("qualityAssurance", "품질보증기준"), required("afterService", "A/S 책임자 · 전화번호")),

    ETC_GOODS("기타 재화", required("modelName", "품명 · 모델명"),
            optional("certification", "법에 의한 인증 · 허가 사항", "인증 · 허가를 받은 제품이면 번호까지 적어요"),
            required("origin", "제조국 또는 원산지"), required("manufacturer", "제조자(수입자)"),
            required("afterService", "A/S 책임자 · 소비자상담 전화번호")),

    HOUSEHOLD_CHEMICAL("생활화학제품", required("chemicalItem", "품목"), required("productName", "제품명"),
            required("purposeForm", "용도 · 제형"), requiredLong("usageMethod", "사용방법"),
            required("manufacturedExpiry", "제조연월 · 유통기한"), required("contents", "중량 · 용량 · 매수"),
            optional("effect", "효과 · 효능", "승인 대상 제품이면 적어요"), required("childProtection", "어린이 보호포장 여부"),
            requiredLong("chemicalSubstances", "사용 화학물질 명칭"), required("manufacturer", "제조자(수입자)"),
            required("origin", "제조국"), requiredLong("precautions", "사용상 주의사항"),
            required("safetyApprovalNumber", "안전기준 적합확인 신고번호 또는 승인번호"),
            optional("qualityAssurance", "품질보증기준", null), required("customerServicePhone", "소비자상담 전화번호")),

    /** 생활화학제품과 칸이 다르다(AK-15) — 뜻이 같은 칸(어린이보호포장 · 승인번호 · 상담 전화)만 키를 같이 쓴다. */
    BIOCIDE("살생물제품", required("productNameType", "제품명 · 살생물제품 유형"), required("expirationPeriod", "유통기한"),
            required("contentsStandardUsage", "중량 · 용량 · 표준사용량"),
            requiredLong("effectScope", "효과 · 효능 · 사용대상자 · 사용범위"),
            required("manufacturerOriginImporter", "제조사 · 제조국 · 수입자"), required("childProtection", "어린이보호포장 여부"),
            requiredLong("biocidalSubstances", "살생물물질 · 나노물질 · 그 밖의 화학물질 명칭"),
            requiredLong("hazardLabel", "유해성 · 위해성 표시"), requiredLong("usagePrecautions", "사용방법 · 사용상 주의사항"),
            required("biocideApprovalNumber", "승인번호"), required("customerServicePhone", "소비자상담 전화번호")),

    JEWELRY_WATCH("귀금속/보석/시계류", required("modelName", "품명 · 모델명"), required("material", "소재 · 순도"),
            optional("bandMaterial", "밴드 재질", "시계면 적어요"), required("weight", "중량"),
            optional("placeOfOrigin", "원산지 · 가공지", "원산지와 가공지가 다르면 함께 적어요"), required("dimensions", "치수"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("handlingPrecautions", "착용 시 주의사항"), required("detailSpecs", "주요 사양"),
            required("warrantyCard", "보증서 제공 여부"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    FURNITURE("가구", required("modelName", "품명 · 모델명"),
            optional("kcCertification", "KC 인증", "인증 대상 제품이면 번호까지 적어요"), required("color", "색상"),
            required("components", "구성품"), required("material", "주요 소재"), required("manufacturer", "제조자(수입자)"),
            required("origin", "제조국"),
            optional("componentOrigin", "구성품별 제조자 · 원산지", "구성품마다 제조자나 원산지가 다르면 적어요"),
            required("size", "크기"), optional("refurbished", "재공급(리퍼브) 사유 · 하자 부위", "리퍼브 가구면 적어요"),
            required("deliveryInstallCost", "배송 · 설치비용"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    BEDDING("침구류/커튼", required("modelName", "품명 · 모델명"), required("productMaterial", "제품 소재(충전재 포함)"),
            required("color", "색상"), required("dimensions", "치수"), required("composition", "제품 구성"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("careInstructions", "세탁방법 · 취급 주의사항"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    HOME_APPLIANCE("가정용 전기제품", appliance(required("size", "크기 · 용량 · 형태"))),

    SEASONAL_APPLIANCE("계절가전", appliance(required("size", "크기 · 형태(실외기 포함)"),
            optional("coolingHeatingArea", "냉난방 면적", "냉난방 제품이면 적어요"))),

    SMALL_ELECTRONICS("소형전자", required("modelName", "품명 · 모델명"), required("kcCertification", "KC 인증"),
            required("ratedPower", "정격전압 · 소비전력"), required("releaseMonth", "동일모델 출시년월"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"), required("size", "크기 · 무게"),
            required("detailSpecs", "주요 사양"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    MEDICAL_DEVICE("의료기기", required("modelName", "품명 · 모델명"), required("medicalApprovalNumber", "의료기기 허가 · 인증 · 신고 번호"),
            optional("ratedPower", "정격전압 · 소비전력", "전기 제품이면 적어요"), required("releaseMonth", "동일모델 출시년월"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("purposeUsage", "사용목적 · 사용방법"), requiredLong("handlingPrecautions", "취급 시 주의사항"),
            required("qualityAssurance", "품질보증기준"), required("afterService", "A/S 책임자 · 전화번호")),

    CHILD_PRODUCT("어린이제품", required("modelName", "품명 · 모델명"), required("kcCertification", "KC 인증"),
            required("size", "크기 · 중량"), required("color", "색상"), required("material", "재질"),
            required("ageRange", "사용연령"), optional("bodyLimit", "크기 · 체중 한계", "한계가 있는 제품이면 적어요"),
            required("releaseMonth", "동일모델 출시년월"), required("manufacturer", "제조자(수입자)"), required("origin", "제조국"),
            requiredLong("handlingPrecautions", "취급방법 · 주의사항 · 안전표시"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    SPORTS_GOODS("스포츠용품", required("modelName", "품명 · 모델명"),
            optional("kcCertification", "KC 인증", "인증 대상 제품이면 번호까지 적어요"), required("size", "크기 · 중량"),
            required("color", "색상"), required("material", "재질"), required("composition", "제품 구성"),
            required("releaseMonth", "동일모델 출시년월"), required("detailSpecs", "세부 사양"),
            required("manufacturer", "제조자(수입자)"), required("origin", "제조국"), required("qualityAssurance", "품질보증기준"),
            required("afterService", "A/S 책임자 · 전화번호")),

    BOOK("서적", required("bookTitle", "도서명"), required("authorPublisher", "저자 · 출판사"), required("size", "크기"),
            required("pages", "쪽수"), optional("composition", "제품 구성", "여러 권이거나 부록이 있으면 적어요"),
            required("publishedAt", "발행일"), requiredLong("bookIntroduction", "목차 또는 책 소개"),
            optional("ageRange", "사용연령", "학습교재면 적어요"));

    static final ProductNoticeField KC = required("kcCertification", "KC 인증");
    static final ProductNoticeField CERTIFICATION = required("certification", "법에 의한 인증 · 허가 사항");

    private final String label;
    private final List<ProductNoticeField> fields;

    ProductNoticeType(String label, ProductNoticeField... fields) {
        this.label = label;
        this.fields = List.of(fields);
    }

    /** 이 소분류에서 받는 칸 — 추가 규칙이 없으면 양식 칸 그대로. */
    public List<ProductNoticeField> fieldsFor(ProductNoticeExtraRule rule) {
        return rule == null ? fields : rule.apply(this, fields);
    }

    /** 저장된 값을 보여 줄 때의 칸 순서 — 추가 규칙으로 붙은 칸까지 모두. */
    public List<ProductNoticeField> displayFields() {
        List<ProductNoticeField> result = new ArrayList<>(fields);
        for (ProductNoticeExtraRule rule : ProductNoticeExtraRule.values()) {
            for (ProductNoticeField field : fieldsFor(rule)) {
                if (result.stream().noneMatch(f -> f.key().equals(field.key()))) {
                    result.add(field);
                }
            }
        }
        return result;
    }

    private static ProductNoticeField[] appliance(ProductNoticeField... own) {
        List<ProductNoticeField> fields = new ArrayList<>(List.of(required("modelName", "품명 · 모델명"),
                required("kcCertification", "KC 인증"), required("ratedPower", "정격전압 · 소비전력"),
                optional("energyGrade", "에너지소비효율등급", "표시 대상 제품이면 적어요"),
                required("releaseMonth", "동일모델 출시년월"), required("manufacturer", "제조자(수입자)"),
                required("origin", "제조국")));
        fields.addAll(List.of(own));
        fields.addAll(List.of(optional("installCost", "추가 설치비용", "설치비를 따로 받으면 적어요"),
                required("qualityAssurance", "품질보증기준"), required("afterService", "A/S 책임자 · 전화번호")));
        return fields.toArray(ProductNoticeField[]::new);
    }
}
