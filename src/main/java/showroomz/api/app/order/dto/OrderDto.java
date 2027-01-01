package showroomz.api.app.order.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.api.app.cart.dto.CartDto;
import showroomz.api.app.product.DTO.ProductDto;
import showroomz.domain.order.type.OrderStatus;
import showroomz.domain.payment.type.CardIssuer;
import showroomz.domain.payment.type.EasyPayProvider;
import showroomz.domain.payment.type.PaymentMethod;
import showroomz.domain.payment.type.PaymentStatus;

import java.time.LocalDateTime;
import java.util.List;

/** C9 결제 화면 DTO(결제 계획서 5절). 시각은 다른 API 와 같은 UTC {@code yyyy-MM-dd'T'HH:mm:ss'Z'}다(58 계획 1-6). */
public class OrderDto {

    /** C9 요청사항 프리셋 4종. */
    public static final List<String> MEMO_PRESETS = List.of(
            "문 앞에 놓아주세요", "경비실에 맡겨주세요", "부재 시 연락해주세요", "배송 전 미리 연락해주세요");

    /**
     * 소비자 주문 · 클레임 · 취소 응답의 시각 형식 — 전역 직렬화(JacksonConfig)와 같은 UTC + {@code Z}. 서버 시각은 UTC 라 {@code Z} 없이 내리면
     * 앱이 KST 로 읽어 날짜가 하루 앞당겨졌다(58 계획 1-6 ①).
     */
    public static final String TIME_PATTERN = "yyyy-MM-dd'T'HH:mm:ss'Z'";

    // ------------------------------------------------------------------ 요청

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "바로 구매 한 줄 — C7 [바로 구매]. 공구는 필수다(4-6)")
    public static class DirectItem {
        @NotNull(message = "옵션(Variant) ID는 필수입니다.")
        @Schema(description = "옵션(Variant) ID", example = "301")
        private Long variantId;

        @NotNull(message = "수량은 필수입니다.")
        @Min(value = 1, message = "수량은 1 이상이어야 합니다.")
        @Max(value = CartDto.MAX_QUANTITY, message = "수량은 " + CartDto.MAX_QUANTITY + " 이하여야 합니다.")
        @Schema(description = "수량", example = "1")
        private Integer quantity;

        @NotNull(message = "공구를 지정해 주세요.")
        @Schema(description = "진입한 공구 — 상품 상세 응답의 groupBuyId", example = "41")
        private Long groupBuyId;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문서 조회 요청 — cartItemIds 와 direct 중 하나만 채운다")
    public static class CheckoutRequest {
        @Schema(description = "C8에서 선택한 장바구니 항목 ID", example = "[11, 12, 15]")
        private List<Long> cartItemIds;

        @Valid
        @Schema(description = "바로 구매 한 줄")
        private DirectItem direct;

        @Schema(description = "배송지 ID — 생략하면 기본 배송지", example = "7")
        private Long deliveryAddressId;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "결제수단 선택 — CARD 면 cardIssuer, EASY_PAY 면 easyPayProvider")
    public static class PaymentSelection {
        @NotNull(message = "결제수단은 필수입니다.")
        @Schema(description = "결제수단 — CARD(카드) · EASY_PAY(간편결제)만. 계좌이체 · 휴대폰 결제 · 할부 선택은 지원하지 않는다(1021 기-26)",
                example = "CARD")
        private PaymentMethod method;

        @Schema(description = "카드사 — method=CARD 일 때 필수", example = "SHINHAN")
        private CardIssuer cardIssuer;

        @Schema(description = "간편결제 — method=EASY_PAY 일 때 필수", example = "KAKAOPAY")
        private EasyPayProvider easyPayProvider;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 생성 요청")
    public static class CreateOrderRequest {
        @NotBlank(message = "idempotencyKey는 필수입니다.")
        @Size(max = 64)
        @Schema(description = "앱이 주문 생성마다 새로 만드는 UUID — 같은 키의 재요청은 같은 주문을 돌려준다", example = "5f1e2b3c-0a1d-4c2e-9b7f-1234567890ab")
        private String idempotencyKey;

        @Schema(description = "장바구니 항목 ID — direct 와 둘 중 하나만", example = "[11, 12, 15]")
        private List<Long> cartItemIds;

        @Valid
        private DirectItem direct;

        @Schema(description = "배송지 ID — 생략하면 기본 배송지. 없으면 400 ORDER_ADDRESS_REQUIRED", example = "7")
        private Long deliveryAddressId;

        @Size(max = 50, message = "배송 요청사항은 50자 이내여야 합니다.")
        @Schema(description = "요청사항 — 프리셋 4종 또는 직접 입력 50자", example = "문 앞에 놓아주세요")
        private String deliveryMemo;

        @NotNull(message = "결제수단은 필수입니다.")
        @Valid
        private PaymentSelection payment;

        @Schema(description = "주문서 응답의 summary.totalAmount — 서버 계산과 다르면 409 ORDER_AMOUNT_CHANGED", example = "27900")
        private Long expectedTotalAmount;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 배송지 변경 요청")
    public static class ChangeAddressRequest {
        @NotNull(message = "배송지를 선택해 주세요.")
        @Schema(description = "내 배송지 ID — 새 주소는 배송지 추가 API 로 먼저 만든다", example = "55")
        private Long addressId;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 배송지 변경 결과")
    public static class ChangeAddressResponse {
        @Schema(description = "바뀐 배송지(마스킹)")
        private UserOrderDto.MaskedAddress maskedAddress;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 취소 요청")
    public static class CancelRequest {
        @Size(max = 255, message = "취소 사유는 255자 이내여야 합니다.")
        @Schema(description = "취소 사유", example = "단순 변심")
        private String reason;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "결제 재시도 요청 — 다른 수단으로 새 paymentId 를 받는다")
    public static class RetryPaymentRequest {
        @NotNull(message = "결제수단은 필수입니다.")
        @Valid
        private PaymentSelection payment;
    }

    // ------------------------------------------------------------------ 주문서 · 상세

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "배송지 — 주문서는 저장된 배송지, 주문 상세는 주문 시점 스냅샷")
    public static class AddressInfo {
        @Schema(description = "배송지 ID — 스냅샷이면 null", example = "7", nullable = true)
        private Long id;
        private String recipientName;
        private String phoneNumber;
        private String zipCode;
        private String address;
        private String detailAddress;
        @Schema(description = "저장된 배송 메모 — 요청사항의 초기값", nullable = true)
        private String memo;
        @Schema(description = "기본 배송지 여부", example = "true")
        private Boolean isDefault;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 상품 한 줄")
    public static class Item {
        @Schema(description = "장바구니 항목 ID — 바로 구매·주문 상세는 null", nullable = true)
        private Long cartId;
        @Schema(description = "주문 상품 ID — 주문 상세에만", nullable = true)
        private Long orderProductId;
        private Long variantId;
        private Long productId;
        private String productName;
        private String optionName;
        private String thumbnailUrl;
        private Integer quantity;
        @Schema(description = "정가·판매가·할인율 — 공구 계약의 옵션 가격")
        private ProductDto.PriceInfo price;
        @Schema(description = "주문 상품 상태 — 주문 상세에만", nullable = true)
        private String status;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "그룹 배송비")
    public static class Shipping {
        private Long productTotal;
        @Schema(description = "실제 부과 배송비 — 무료면 0. 제주 · 도서산간 추가비가 있으면 더한 값(1021 설계서 3-2)")
        private Integer deliveryFee;
        @Schema(nullable = true)
        private Integer freeShippingThreshold;
        private Boolean isFreeShipping;
        @Schema(description = "배송 권역 — STANDARD · JEJU · REMOTE. 배송지를 모르면 STANDARD", example = "STANDARD")
        private String deliveryRegion;
        @Schema(description = "권역 추가비(편도) — deliveryFee 에 포함. 무료배송이어도 부과된다", example = "0")
        private Integer regionSurcharge;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "공구(쇼룸) 단위 그룹 — 배송비는 그룹마다 매긴다")
    public static class Group {
        private Long marketId;
        private String marketName;
        private Long groupBuyId;
        @Schema(nullable = true)
        private String groupBuyNumber;
        private List<Item> items;
        private Shipping shipping;
        @Schema(description = "발송 예정일 — 주문서는 공구 마감 예정 기준의 예상값, 주문 뒤에는 확정 기한(마감 전이면 예상값)",
                example = "2026-09-29", nullable = true)
        private java.time.LocalDate expectedShipDueDate;
        @Schema(description = "발송 예정 고지 문구 — C9 「발송 예정일 09.29 · 공구 종료 후 3영업일 이내 발송 (주말·공휴일 제외)」의 뒷부분",
                example = "공구 종료 후 3영업일 이내 발송 (주말·공휴일 제외)")
        private String shipDueText;
        @Schema(description = "전체 항목 수 — 취소된 항목은 뺀다(AH-15). 주문서는 null", nullable = true, example = "3")
        private Integer itemCount;
        @Schema(description = "보낸 항목 수(AH-15). 주문서는 null", nullable = true, example = "2")
        private Integer shippedItemCount;
        @Schema(description = "송장 목록 — 상품마다 다른 송장(AH-15 · 요청서 11번). 주문서는 null", nullable = true)
        private List<showroomz.domain.order.service.OrderShipmentService.ShipmentLine> shipments;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "C9 「결제 금액」 4줄")
    public static class Summary {
        @Schema(description = "상품 금액(정가 합)", example = "38000")
        private Long productTotal;
        @Schema(description = "할인 금액", example = "13100")
        private Long discountTotal;
        @Schema(description = "배송비", example = "3000")
        private Long deliveryFeeTotal;
        @Schema(description = "총 결제 금액", example = "27900")
        private Long totalAmount;
        private Integer itemCount;
        @Schema(description = "할인율(%) — 상품 금액 기준, 배송비 제외. 주문 상세에만", example = "34", nullable = true)
        private Integer discountRate;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "지금 열려 있는 결제수단 — 채널이 꺼진 간편결제는 목록에서 빠진다")
    public static class PaymentMethods {
        private List<CardIssuer> cardIssuers;
        private List<EasyPayProvider> easyPayProviders;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문서 응답 — 저장하지 않는다")
    public static class CheckoutResponse {
        @Schema(description = "배송지 — 없으면 null(C9 「배송지 없음」, CTA 잠금)", nullable = true)
        private AddressInfo deliveryAddress;
        private List<String> memoPresets;
        private List<Group> groups;
        private Summary summary;
        private PaymentMethods paymentMethods;
        @Schema(example = "27,900원 결제하기")
        private String ctaLabel;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "결제창 재료 — 포트원 RN SDK <Payment request> 의 값. 평평하게 내리므로 앱이 cardCompany → card.cardCompany, "
            + "easyPayProvider → easyPay.easyPayProvider 로 중첩한다(null 인 쪽은 뺀다). redirectUrl 은 SDK 가 정한다(2-4)")
    public static class PaymentWindow {
        private String paymentId;
        private String storeId;
        private String channelKey;
        private String orderName;
        private Long totalAmount;
        private String currency;
        @Schema(description = "포트원 payMethod — CARD · EASY_PAY", example = "CARD")
        private String payMethod;
        @Schema(description = "포트원 CardCompany 코드 — 카드일 때. SDK 요청에는 card: { cardCompany } 로 넣는다", nullable = true)
        private String cardCompany;
        @Schema(description = "포트원 easyPayProvider — 간편결제일 때. SDK 요청에는 easyPay: { easyPayProvider } 로 넣는다", nullable = true)
        private String easyPayProvider;
        @Schema(description = "카드 고정 할부 개월 — 1 이면 일시불만(할부 선택 불가 · 2026-11-26 통합 요청 A2 · 이니시스 카드사 심사 중). "
                + "SDK 요청에는 card: { installment: { monthOption: { fixedMonth } } } 로 넣는다. null 이면 넣지 않는다(구매자 선택)",
                nullable = true, example = "1")
        private Integer cardInstallmentFixedMonth;
        private Customer customer;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Customer {
        private String fullName;
        private String phoneNumber;
        @Schema(nullable = true)
        private String email;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 생성·결제 재시도 응답")
    public static class CreateOrderResponse {
        private Long orderId;
        private String orderNumber;
        private OrderStatus status;
        @Schema(description = "결제 대기 만료 시각(UTC)", example = "2026-09-27T05:41:00Z")
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIME_PATTERN)
        private LocalDateTime expiresAt;
        private PaymentWindow payment;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문의 결제 정보 — 수단 라벨 · 상태 · 결제 시각")
    public static class PaymentInfo {
        private String paymentId;
        private PaymentStatus status;
        private PaymentMethod method;
        @Schema(description = "화면 라벨 — 「신한카드」·「카카오페이」", example = "신한카드")
        private String methodLabel;
        @Schema(nullable = true)
        private CardIssuer cardIssuer;
        @Schema(nullable = true)
        private EasyPayProvider easyPayProvider;
        private Long amount;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIME_PATTERN)
        private LocalDateTime paidAt;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 상세 — 결제 완료 화면 · 마이 진입점 · 문의 카드")
    public static class OrderDetailResponse {
        private Long orderId;
        private String orderNumber;
        private OrderStatus status;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIME_PATTERN)
        private LocalDateTime orderedAt;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIME_PATTERN)
        private LocalDateTime paidAt;
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TIME_PATTERN)
        private LocalDateTime expiresAt;
        private AddressInfo deliveryAddress;
        private String deliveryMemo;
        private List<Group> groups;
        private Summary summary;
        @Schema(description = "주문의 결제 — 완료된 결제, 없으면 살아 있는 결제, 그것도 없으면 마지막 시도", nullable = true)
        private PaymentInfo payment;
        @Schema(description = "지금 취소할 수 있는가(결제 전 · 배송 전)")
        private Boolean cancellable;
        @Schema(description = "배송지를 바꿀 수 있는가 — 결제완료이고 브랜드가 준비를 시작하기 전. 거짓이면 [배송지 변경]을 그리지 않는다")
        private Boolean addressChangeable;
        @Schema(description = "C10-1 주문 상품 — 쇼룸 그룹 없는 평면 행. 항목별 표시 상태·보조 문구·버튼을 서버가 내린다")
        private List<UserOrderDto.ItemRow> items;
        @Schema(description = "주문 상품 수 — items 의 크기", example = "2")
        private Integer itemCount;
        @Schema(description = "마스킹된 배송지 — C10-1 은 deliveryAddress 대신 이것을 그린다")
        private UserOrderDto.MaskedAddress maskedAddress;
        @Schema(description = "상단 안내 블록 — 없으면 빈 배열")
        private List<UserOrderDto.Notice> notices;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(description = "주문 취소 응답 — 200 이면 취소 완료, 202 면 취소 처리 중(PG 응답 대기)")
    public static class CancelResponse {
        private Long orderId;
        private OrderStatus status;
        @Schema(nullable = true)
        private PaymentStatus paymentStatus;
        private String message;
    }
}
