package showroomz.domain.order.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 발주서 컬럼 — 고정 양식 없음(§34-4 rev.6). 브랜드가 컬럼을 골라 순서까지 지정하고,
 * 선택 순서 = 엑셀 좌→우 열 순서다.
 *
 * <p>「소비자 요청 배송일」은 만들지 않는다 — 소비자 앱에 해당 입력이 없다(시안 정정 #21).
 */
@Getter
@RequiredArgsConstructor
public enum PurchaseOrderColumn {

    ORDER_NUMBER("주문번호", true),
    /** 상품주문번호(하위주문번호-N) — 발주서가 항목마다 한 줄이라 송장 파일에 그대로 옮겨 적는다(68 계획 · AH-15 요청서 10번). */
    PRODUCT_ORDER_NUMBER("상품주문번호", false),
    RECIPIENT("받는 사람", true),
    PHONE("연락처", true),
    ZIP_CODE("우편번호", true),
    /** 기본주소 + 상세주소 한 칸 — 헤더는 「전체주소」, 칸을 나눠 받는 택배사 양식은 아래 두 컬럼을 쓴다. */
    ADDRESS("전체주소", true),
    BASE_ADDRESS("주소", false),
    DETAIL_ADDRESS("상세주소", false),
    PRODUCT_NAME("상품명", true),
    OPTION("옵션", true),
    QUANTITY("수량", true),
    /** 같은 하위주문의 항목 전부를 한 칸으로 — 「상품명 [옵션] - 수량개」를 「, 」로 잇는다. 행마다 같은 값이 반복된다. */
    PRODUCT_SUMMARY("상품정보", false),
    DELIVERY_MEMO("배송 요청사항", false),
    GROUP_BUY_NAME("공구명", false),
    ORDERED_AT("주문 일시", false),
    PAID_AMOUNT("결제 금액", false),
    SUB_ORDER_NUMBER("하위주문번호", false);

    private final String header;
    /** 기본 8종 — 템플릿이 없을 때 미리 선택되는 구성. */
    private final boolean basic;
}
