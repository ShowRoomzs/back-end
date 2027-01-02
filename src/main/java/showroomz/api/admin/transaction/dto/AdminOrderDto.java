package showroomz.api.admin.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import showroomz.domain.order.type.AdminOrderSearchType;
import showroomz.domain.order.type.AdminOrderSort;
import showroomz.domain.order.type.AdminOrderTab;
import showroomz.domain.order.type.ClaimChargeStatus;
import showroomz.domain.order.type.ClaimChargeType;
import showroomz.domain.order.type.ClaimResult;
import showroomz.domain.order.type.ClaimStatus;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OperatorRefundReason;
import showroomz.domain.order.type.OrderBadgeTone;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.RefundTaskOrigin;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.domain.order.type.RefundTaskStatus;
import showroomz.domain.order.type.SellerCancelReason;
import showroomz.domain.order.type.TrackingAlert;
import showroomz.domain.payment.type.PaymentMethod;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 어드민 거래 관리 · 주문 조회(06a · 1009 기획 수정본 8-1). 단위는 주문(결제 1건)이다. */
public final class AdminOrderDto {

    private AdminOrderDto() {
    }

    // ------------------------------------------------------------------ 목록

    @Schema(name = "AdminOrderListItem")
    public record ListItem(
            Long orderId,
            @Schema(example = "20261003-000123") String orderNumber,
            @Schema(description = "결제완료 시각") LocalDateTime paidAt,
            @Schema(description = "받는 사람 — 가운데 가림(AF-2)", example = "김*지") String recipientName,
            @Schema(description = "결제 금액", example = "54800") Integer totalAmount,
            @Schema(description = "하위주문(브랜드) — 행 확장(A2)") List<GroupSummary> groups,
            @Schema(description = "운영자가 볼 것이 있는 하위주문 수 — 배송 이상 · 발송 기한 지남 · 검토 중 취소 요청", example = "1")
            int attentionCount
    ) {
    }

    @Schema(name = "AdminOrderGroupSummary")
    public record GroupSummary(
            Long deliveryGroupId,
            @Schema(example = "20261003-000123-01") String subOrderNumber,
            @Schema(example = "○○ 브랜드") String brandName,
            FulfillmentStatus status,
            String statusLabel,
            OrderBadgeTone statusTone,
            @Schema(nullable = true) TrackingAlert trackingAlert,
            @Schema(nullable = true) String trackingAlertLabel,
            @Schema(description = "발송 기한 — 공구 진행 중이면 null", nullable = true) LocalDateTime shipDueAt,
            @Schema(description = "발송 기한 지남(발송 전 · 브랜드 책임)") boolean shipOverdue,
            @Schema(description = "검토 중 취소 요청") boolean cancelRequested,
            @Schema(description = "행 확장 항목 요약 — 첫 항목 상품명(1종이면 옵션까지) · 나머지는 「외 N종」", example = "데일리 선크림 외 1종")
            String itemSummary,
            @Schema(description = "항목 수량 합", example = "2") int itemQuantity,
            @Schema(description = "하위주문 금액 = 상품 합계 + 배송비 — 한 주문의 합이 결제 금액이다", example = "24400") int amount,
            @Schema(nullable = true) DeliveryCarrier carrier,
            @Schema(example = "CJ대한통운", nullable = true) String carrierLabel,
            @Schema(nullable = true) String trackingNumber,
            @Schema(description = "공구명(계약 제목) — 목록 「공구명」 열. 공구 밖 하위주문이면 null", example = "데일리 선크림 공구", nullable = true)
            String groupBuyTitle,
            @Schema(description = "배송 이상 기준 시각 — 택배 수거 확인 필요 = 송장 등록 · 배송 조회 멈춤 = 마지막 추적 · 반송 중 = 반송 감지. 이상이 없으면 null",
                    nullable = true) LocalDateTime issueSince,
            @Schema(description = "배송 이상 경과 문구 — 「등록 후 26시간」 · 「8일 무갱신」 · 「감지 09.12」. 이상이 없으면 null",
                    example = "8일 무갱신", nullable = true) String issueElapsedLabel,
            @Schema(description = "반품 · 교환 요약(56 C2) — 이 하위주문에 접수된 클레임 중 **가장 최근에 신청한 것**(신청 시각 · 클레임 id 최신). "
                    + "결제 대기(접수 전)와 요청 취소(소비자 철회 · 송장 미등록 자동 취소 · 운영자 취소)는 세지 않는다. 없으면 null. "
                    + "`status`(배송 이행 상태)는 그대로이고, 소비자 상세 「최근 주문」의 「반품완료」 · 「교환완료」는 이 값으로 그린다",
                    nullable = true)
            ClaimSummary claim,
            @Schema(description = "배송 조회 멈춤 · 소비자 선택 — 하위주문 상세 stallChoice 와 같은 값. 없으면 null", nullable = true)
            StallChoice stallChoice,
            @Schema(description = "마지막 배송 기록 시각(68 계획 · AH-21 ③) — 스캔 전이면 null. 송장이 여러 장이면 `shipments[]` 를 본다", nullable = true)
            LocalDateTime lastTrackingAt,
            @Schema(description = "마지막 배송 기록 문구 — 연동 업체 원문", example = "간선 상차", nullable = true) String lastTrackingLabel,
            @Schema(description = "배송완료일", nullable = true) LocalDateTime deliveredAt,
            @Schema(description = "구매확정 예정일 · 확정일 — 상세의 `purchaseConfirm` 과 같은 값", nullable = true)
            PurchaseConfirm purchaseConfirm,
            @Schema(description = "취소 종류와 일시 — 일부 상품만 취소된 하위주문은 가장 늦게 취소된 상품의 값이다", nullable = true) Cancel cancel,
            @Schema(description = "환불 결과 — 이 하위주문의 가장 최근 환불(거절된 것 제외). 환불이 없으면 null", nullable = true)
            RefundResult refund,
            @Schema(description = "전체 상품 수(취소 제외)", example = "3") int itemCount,
            @Schema(description = "보낸 상품 수", example = "2") int shippedItemCount,
            @Schema(description = "송장마다의 상품과 마지막 기록 — **송장이 2장 이상일 때만**. 그 밖은 빈 배열") List<ShipmentRow> shipments
    ) {
    }

    @Schema(name = "AdminOrderShipmentRow", description = "목록의 송장 한 장(68 계획 · AH-21 ③)")
    public record ShipmentRow(
            @Schema(example = "88") Long shipmentId,
            @Schema(example = "CJ대한통운") String carrierLabel,
            @Schema(example = "640012345678") String trackingNumber,
            @Schema(example = "배송중") String statusLabel,
            @Schema(description = "이 송장으로 보낸 상품 이름", example = "[\"글로우 크림 50ml\"]") List<String> itemNames,
            @Schema(nullable = true) LocalDateTime lastTrackingAt,
            @Schema(example = "간선 상차", nullable = true) String lastTrackingLabel
    ) {
    }

    @Schema(name = "AdminOrderRefundResult")
    public record RefundResult(
            @Schema(example = "RFD-918") String refundNo,
            RefundTaskStatus status,
            @Schema(description = "환불 대기 · 환불 처리 중 · 환불 완료 · 환불 실패", example = "환불 완료") String statusLabel,
            @Schema(example = "24900") Integer amount,
            @Schema(description = "환불한 시각 — 완료 전 null", nullable = true) LocalDateTime executedAt
    ) {
    }

    @Schema(name = "AdminOrderTodo", description = "주문 관리 「처리할 일」 한 줄(68 계획 · AH-18 ②)")
    public record Todo(
            @Schema(description = "SHIP_OVERDUE 발송 기한 지남 · CANCEL_REQUEST_OVERDUE 취소 요청 미응답 · STALL_CHOICE_OVERDUE 환불 기한 지남",
                    example = "SHIP_OVERDUE") String kind,
            @Schema(example = "발송 기한 지남") String kindLabel,
            @Schema(example = "5012") Long orderId,
            @Schema(example = "20261003-000123") String orderNumber,
            Long deliveryGroupId,
            @Schema(example = "20261003-000123-01") String subOrderNumber,
            LocalDateTime paidAt,
            @Schema(example = "김민지") String recipientName,
            Long marketId,
            @Schema(example = "글로우코스") String brandName,
            @Schema(nullable = true) Long groupBuyId,
            @Schema(description = "공구명(계약 제목)", example = "데일리 선크림 공구", nullable = true) String groupBuyTitle,
            @Schema(example = "데일리 선크림 외 1종") String itemSummary,
            @Schema(description = "하위주문 금액 = 상품 합계 + 배송비", example = "24400") int amount,
            @Schema(description = "넘긴 기한 — 발송 기한 · 취소 요청 응답 마감(요청 + 2영업일) · 환불 기한(고른 날 + 3영업일)") LocalDateTime dueAt,
            @Schema(description = "지난 영업일 수", example = "2") int overdueBusinessDays,
            @Schema(description = "취소 요청 — 취소 요청 미응답만. `POST /cancel-requests/{id}/approve`", nullable = true) Long cancelRequestId,
            @Schema(description = "소비자가 고른 송장 — 송장이 여러 장인 하위주문의 환불 기한 지남만", nullable = true) Long shipmentId,
            @Schema(description = "소비자가 고른 것 — 환불 기한 지남만. 「재발송」 · 「환불」", example = "환불", nullable = true) String stallChoiceLabel,
            @Schema(description = "마지막 운영자 메모 — 없으면 null", nullable = true)
            showroomz.api.admin.recordmemo.dto.AdminRecordMemoDto.Memo lastMemo
    ) {
    }

    @Schema(name = "AdminOrderClaimSummary", description = "하위주문의 반품 · 교환 요약 — 가장 최근에 신청한 클레임 1건 + 접수 건수")
    public record ClaimSummary(
            Long claimId,
            @Schema(example = "CLM-3021") String claimNumber,
            @Schema(example = "RETURN") ClaimType type,
            @Schema(description = "클레임 단계", example = "COMPLETED") ClaimStatus status,
            @Schema(description = "종료 결과 — 종료 전이면 null", example = "REFUNDED", nullable = true) ClaimResult result,
            @Schema(description = "상태 칸 문구 — 종료: 반품 환불 「반품완료」 · 교환 「교환완료」 · 교환을 환불로 닫음 「환불완료」 · 반려 「반품 반려」 「교환 반려」 / "
                    + "진행 중: 「반품 진행 중」 「교환 진행 중」", example = "반품완료") String label,
            @Schema(description = "신청 시각") LocalDateTime requestedAt,
            @Schema(description = "이 하위주문에 접수된 반품 · 교환 건수(항목 단위 · 결제 대기 · 요청 취소 제외) — 2 이상이면 「외 N건」", example = "1")
            int count
    ) {
    }

    @Schema(name = "AdminOrderSummaryResponse")
    public record SummaryResponse(
            @Schema(description = "탭 건수 — ALL · DELIVERY_ISSUE · CANCEL", example = "{\"ALL\": 120, \"DELIVERY_ISSUE\": 3, \"CANCEL\": 7}")
            Map<String, Long> tabCounts,
            @Schema(description = "상태 셀렉트 건수(전체 탭 기준) — 그 상태를 고르면 나오는 주문 수. 상태가 갈린 주문은 상태마다 세므로 합이 전체보다 클 수 있다",
                    example = "{\"NEW\": 18, \"PREPARING\": 31, \"SHIPPING\": 44, \"RETURNING\": 1, \"DELIVERED\": 27, \"CONFIRMED\": 15, \"CANCELLED\": 7}")
            Map<String, Long> statusCounts,
            @Schema(description = "이상 유형 셀렉트 건수(배송 이상 탭 기준) — PICKUP_UNCONFIRMED · STALLED 는 `trackingAlert`, "
                    + "RETURNING 은 `status=RETURNING` 으로 고른 건수와 같다",
                    example = "{\"PICKUP_UNCONFIRMED\": 1, \"STALLED\": 2, \"RETURNING\": 1}")
            Map<String, Long> deliveryIssueCounts,
            @Schema(description = "처리할 일 건수(68 계획 · AH-18) — `GET /v1/admin/orders/todo` 의 전체 건수이자 왼쪽 메뉴 「주문 관리」 숫자. "
                    + "조건 · 기간과 상관없다", example = "4") long todoCount
    ) {
    }

    /**
     * 목록 · 요약 조건(37 설계서 2-1 · 8절 #1 · #2). 요약은 탭 · 상태 · 정렬을 무시한다.
     *
     * @param cancelRequested 검토 중 취소 요청이 있는 하위주문만(56 C1) — 요약은 이 값도 무시한다
     * @param shipOverdue     발송 기한이 지났는데 아직 보내지 않은 하위주문만(1226 AF-30) — 요약은 이 값도 무시한다
     * @param cancelType      취소 종류(68 계획 · AH-21 ②)
     * @param q               한 칸 검색(AH-21 ①) — 있으면 나머지 조건 · 기간을 모두 무시한다
     */
    public record SearchParams(AdminOrderTab tab, FulfillmentStatus status, Long marketId, Long groupBuyId,
                               Long creatorId, Long userId, PaymentMethod paymentMethod, TrackingAlert trackingAlert,
                               AdminOrderSearchType searchType, String keyword, AdminOrderSort sort,
                               boolean cancelRequested, boolean shipOverdue, OrderCancelType cancelType, String q) {

        public SearchParams(AdminOrderTab tab, FulfillmentStatus status, Long marketId, String keyword) {
            this(tab, status, marketId, null, null, null, null, null, null, keyword, null, false, false, null, null);
        }

        /** 요약용 — 탭만 바꾼 같은 조건(상태 · 정렬 · 취소 요청 좁히기는 뺀다). */
        public SearchParams forTab(AdminOrderTab tab) {
            return new SearchParams(tab, null, marketId, groupBuyId, creatorId, userId, paymentMethod, trackingAlert,
                    searchType, keyword, null, false, false, null, null);
        }

        /** 요약용 — 상태 셀렉트 하나를 고른 같은 조건. */
        public SearchParams withStatus(FulfillmentStatus status) {
            return new SearchParams(tab, status, marketId, groupBuyId, creatorId, userId, paymentMethod, trackingAlert,
                    searchType, keyword, null, cancelRequested, shipOverdue, cancelType, q);
        }
    }

    // ------------------------------------------------------------------ 상세

    @Schema(name = "AdminOrderDetailResponse")
    public record DetailResponse(
            Long orderId,
            String orderNumber,
            String orderStatus,
            LocalDateTime paidAt,
            Consumer consumer,
            Recipient recipient,
            @Schema(nullable = true) Payment payment,
            @Schema(description = "모달 헤더 「문의 N건」 — 이 주문을 가리키는 1:1 문의 수(37 설계서 8절 #11)", example = "1") long inquiryCount,
            @Schema(description = "이 주문을 가리키는 1:1 문의 — 최신순. B3 수령일 이의의 「1:1 문의 #N」 링크용. `inquiryCount` 와 같은 집합")
            List<Inquiry> inquiries,
            @Schema(description = "① 추가 결제 — 클레임 재발송비(교환 선결제 · 반려 재발송비) 중 PG 결제가 붙은 것. 원래 결제와 PG 거래가 따로다")
            List<AdditionalPayment> additionalPayments,
            List<GroupDetail> groups
    ) {
    }

    @Schema(name = "AdminOrderInquiry")
    public record Inquiry(
            @Schema(example = "4518") Long inquiryId,
            @Schema(description = "문의번호 — 1:1 문의 관리와 같은 번호", example = "INQ-20261020-003") String inquiryNumber,
            @Schema(example = "배송") String typeLabel,
            LocalDateTime createdAt,
            @Schema(description = "답변 등록 여부") boolean answered,
            @Schema(description = "답변을 기다리는 문의의 글(68 계획 · AH-21 ⑤) — 답변한 문의는 null", nullable = true) String waitingContent
    ) {
    }

    @Schema(name = "AdminOrderAdditionalPayment", description = "클레임 결제 한 건 — 결제가 성립한 것만(결제 대기 · 실패는 없다)")
    public record AdditionalPayment(
            Long deliveryGroupId,
            @Schema(description = "클레임 요청(박스)") Long collectionId,
            @Schema(description = "그 요청의 첫 클레임 — 06b 상세 링크", example = "3015") Long claimId,
            @Schema(example = "CLM-3015") String claimNumber,
            Long chargeId,
            ClaimChargeType chargeType,
            @Schema(example = "교환 재발송비") String typeLabel,
            @Schema(example = "3000") int amount,
            @Schema(description = "청구 상태 — PAID 결제됨 · REFUNDED 결제 취소 등") ClaimChargeStatus status,
            @Schema(example = "결제됨") String statusLabel,
            String paymentId,
            @Schema(description = "PG 거래번호", example = "kakaopay_b204f9c1", nullable = true) String pgTxId,
            @Schema(example = "카카오페이") String methodLabel,
            @Schema(nullable = true) LocalDateTime paidAt,
            @Schema(description = "취소 가능 잔액 — 결제됐고 취소 전이면 결제액, 아니면 0(클레임 결제는 전액 취소만 한다)", example = "3000")
            int cancellableAmount
    ) {
    }

    @Schema(name = "AdminOrderConsumer", description = "주문한 소비자 — 이름은 가린 값이다. 전체 값은 소비자 상세의 [마스킹 해제]에서만(AF-2)")
    public record Consumer(Long userId, @Schema(example = "조*현", nullable = true) String name) {
    }

    @Schema(name = "AdminOrderRecipient", description = "받는 사람 — 이름은 가리지 않고, 연락처 · 주소 · 배송 메모는 [마스킹 해제] 전에는 가린다(68 계획 · AH-21 ④). "
            + "`privacy.unmasked` 가 true 면 전체 값이고 `zipCode` · `detailAddress` 도 채워진다")
    public record Recipient(@Schema(description = "받는 사람 — 가리지 않는다(AF-2)", example = "김민지") String name, @Schema(example = "010-****-8842") String phone,
                            @Schema(description = "해제 전에는 null", example = "04001", nullable = true) String zipCode,
                            @Schema(description = "해제 전에는 시 · 군 · 구까지", example = "서울특별시 마포구") String address,
                            @Schema(description = "해제 전에는 null", example = "101동 1203호", nullable = true) String detailAddress,
                            @Schema(description = "배송 메모 — 해제 전에는 null(있는지는 `hasMemo`)", nullable = true) String memo,
                            @Schema(description = "배송 메모가 있는가") boolean hasMemo,
                            Privacy privacy) {
    }

    @Schema(name = "AdminOrderPrivacy", description = "받는 사람 정보의 해제 상태 — 이 운영자 · 이 주문에만 적용된다(10분)")
    public record Privacy(
            @Schema(description = "[마스킹 해제] 버튼 활성 — 최고관리자만") boolean unmaskAllowed,
            boolean unmasked,
            @Schema(nullable = true) String operatorName,
            @Schema(nullable = true) LocalDateTime unmaskedAt,
            @Schema(nullable = true) LocalDateTime expiresAt,
            @Schema(description = "남은 초", example = "540", nullable = true) Long remainingSeconds
    ) {
    }

    @Schema(name = "AdminOrderUnmaskRequest")
    public record UnmaskRequest(
            @NotNull @Schema(description = "열람 사유 — 소비자 상세의 [마스킹 해제]와 같은 목록", example = "CS_RESPONSE")
            showroomz.domain.member.user.type.UserPrivacyAccessReason reason
    ) {
    }

    @Schema(name = "AdminOrderActiveClaim", description = "진행 중 반품·교환 — 06b 상세(`GET /v1/admin/claims/{claimId}`)로 간다")
    public record ActiveClaim(Long claimId, @Schema(example = "CLM-3015") String claimNumber, ClaimType type,
                              ClaimStatus status, @Schema(example = "재발송 대기") String statusLabel,
                              @Schema(description = "클레임 대상 주문 항목 — items[].orderProductId 와 같은 값", nullable = true)
                              Long orderProductId) {
    }

    @Schema(name = "AdminOrderPayment")
    public record Payment(
            String paymentId,
            String status,
            @Schema(example = "신한카드") String methodLabel,
            Integer amount,
            @Schema(description = "부분 취소 누적액 — 환불 큐 집행이 올린다", example = "24900") Integer cancelledAmount,
            LocalDateTime paidAt,
            @Schema(description = "운영자 사유 환불 상한 = 취소 가능 잔액 − 아직 나가지 않은 환불(대기 · 집행 중 · 실패). "
                    + "B5 다이얼로그의 「최대 N원」 — 넘기면 409 REFUND_AMOUNT_EXCEEDED", example = "0")
            int operatorRefundableAmount
    ) {
    }

    @Schema(name = "AdminOrderGroupDetail")
    public record GroupDetail(
            Long deliveryGroupId,
            String subOrderNumber,
            Long marketId,
            String brandName,
            @Schema(nullable = true) String groupBuyNumber,
            @Schema(description = "공구 — 공구 밖 하위주문이면 null", nullable = true) Long groupBuyId,
            @Schema(description = "공구명(계약 제목)", example = "데일리 선크림 공구", nullable = true) String groupBuyTitle,
            @Schema(description = "공구를 연 인플루언서", nullable = true) Long creatorId,
            @Schema(description = "인플루언서 쇼룸명", example = "소연 쇼룸", nullable = true) String creatorName,
            FulfillmentStatus status,
            String statusLabel,
            OrderBadgeTone statusTone,
            Shipping shipping,
            @Schema(description = "구매확정 — 배송완료 뒤에만", nullable = true) PurchaseConfirm purchaseConfirm,
            @Schema(nullable = true) Cancel cancel,
            @Schema(description = "검토 중 취소 요청(B7) — 응답 마감 · 자동 승인 예정", nullable = true) CancelRequest cancelRequest,
            List<Item> items,
            @Schema(description = "환불 — 이 하위주문의 환불 큐 전부(출처 · 상태)") List<Refund> refunds,
            @Schema(description = "진행 중 클레임(B8 교환 진행 중 등) — 06b 상세 링크용. 종료 · 결제 대기는 없다") List<ActiveClaim> activeClaims,
            @Schema(description = "처리 이력 — 오래된순. 준비 시작 사유(발주서 다운로드 / 개별 / 일괄) · 자동 알림 · 운영자 조치가 남는다")
            List<History> history,
            @Schema(description = "④ 정산 반영(37 설계서 8절 #4) — 이 하위주문이 어느 정산에 얼마로 들어갔나. 정산 생성 전이면 null",
                    nullable = true)
            Settlement settlement,
            Actions actions,
            @Schema(description = "배송 조회 멈춤 · 소비자 선택(06a · 06d · 1021 기-15) — 「선택 개방까지 N일」 · 소비자 선택. 없으면 null", nullable = true)
            StallChoice stallChoice,
            @Schema(description = "전체 항목 수 — 취소된 항목은 뺀다(AH-15)", example = "3") int itemCount,
            @Schema(description = "보낸 항목 수(AH-15)", example = "2") int shippedItemCount,
            @Schema(description = "송장 목록 — 등록 순(AH-15 · 요청서 11번)")
            List<showroomz.domain.order.service.OrderShipmentService.ShipmentLine> shipments,
            @Schema(description = "이 하위주문의 배송비(68 계획 · AH-21 ⑤)", example = "3000") int deliveryFee
    ) {
    }

    @Schema(name = "AdminOrderStallChoice")
    public record StallChoice(
            @Schema(description = "WAITING · OPEN · CHOSEN", example = "WAITING") String state,
            @Schema(nullable = true) LocalDateTime opensAt,
            @Schema(description = "선택 개방까지 N일", nullable = true, example = "3") Integer daysUntilOpen,
            @Schema(nullable = true, example = "9") Integer daysStalled,
            @Schema(nullable = true) showroomz.domain.order.type.StallChoice choice,
            @Schema(example = "재발송", nullable = true) String choiceLabel,
            @Schema(nullable = true) LocalDateTime chosenAt
    ) {
        public static StallChoice of(showroomz.domain.order.service.OrderStallChoiceService.View view) {
            return view == null ? null : new StallChoice(view.state().name(), view.opensAt(), view.daysUntilOpen(),
                    view.daysStalled(), view.choice(), view.choiceLabel(), view.chosenAt());
        }
    }

    @Schema(name = "AdminOrderSettlement", description = "하위주문의 정산 반영(44 어드민 정산관리 설계서 8-3)")
    public record Settlement(
            Long settlementId,
            @Schema(example = "STL-2610-004") String settlementNumber,
            @Schema(description = "정산 상태 — REVIEWING · ADJUSTING · PAYOUT_SCHEDULED · PAID · PAYOUT_FAILED", example = "PAYOUT_SCHEDULED")
            String status,
            @Schema(example = "지급 예정") String statusLabel,
            @Schema(description = "정산 확정 시각 — 확정 전 null", nullable = true) LocalDateTime confirmedAt,
            @Schema(description = "이 하위주문 항목들의 정산 반영액 합(원)", example = "51200") long settledAmount,
            @Schema(description = "이 하위주문 항목들의 리워드 합(원) — 항목 기준(합의 금액이 아니다)", example = "5664") long rewardAmount,
            @Schema(description = "정산 후 환불로 생긴 차감 — 없으면 빈 목록") List<SettlementClawback> clawbacks
    ) {
    }

    @Schema(name = "AdminOrderSettlementClawback")
    public record SettlementClawback(
            @Schema(example = "CLW-0003") String clawbackNumber,
            @Schema(description = "BRAND · CREATOR — 한 환불이 측별 2행을 만든다", example = "BRAND") String side,
            @Schema(description = "PENDING · APPLIED · UNRECOVERABLE", example = "PENDING") String status,
            @Schema(example = "차감 예정") String statusLabel,
            @Schema(example = "24336") long amount
    ) {
    }

    @Schema(name = "AdminOrderShipping")
    public record Shipping(
            @Schema(description = "발송 기한 = 공구 마감 + N영업일 — 공구 진행 중이면 null", nullable = true) LocalDateTime shipDueAt,
            @Schema(description = "이 주문에 적용된 발송 기한 N(영업일) — 주문 시점 값", example = "3") int shipDueBusinessDays,
            @Schema(description = "발송 기한 멈춤 — 취소 요청 검토 중. 멈춘 동안 기한 지남으로 세지 않는다") boolean shipDuePaused,
            boolean shipOverdue,
            @Schema(description = "발송 기한 지남 자동 알림 횟수 — 독촉 버튼은 없다", example = "2") int overdueNoticeCount,
            @Schema(description = "B4 「마지막 자동 알림」 시각 — 알림 전이면 null", nullable = true) LocalDateTime lastOverdueNoticeAt,
            @Schema(nullable = true) LocalDateTime prepareStartedAt,
            @Schema(nullable = true) LocalDateTime shippedAt,
            @Schema(nullable = true) DeliveryCarrier carrier,
            @Schema(nullable = true) String carrierLabel,
            @Schema(nullable = true) String trackingNumber,
            @Schema(description = "송장 출처 — SELLER(브랜드 등록) · ADMIN(운영자 대행). 송장이 없으면 null", example = "SELLER", nullable = true)
            String invoiceSource,
            @Schema(example = "브랜드 등록", nullable = true) String invoiceSourceLabel,
            @Schema(nullable = true) TrackingAlert trackingAlert,
            @Schema(nullable = true) String trackingAlertLabel,
            @Schema(nullable = true) LocalDateTime lastTrackingAt,
            @Schema(description = "마지막 스캔 문구 — 연동 업체 원문(파트너 주문 상세 우 레일과 같다). 스캔 전이면 null", example = "간선 상차",
                    nullable = true) String lastTrackingLabel,
            @Schema(nullable = true) LocalDateTime returnDetectedAt,
            @Schema(nullable = true) LocalDateTime returnCompletedAt,
            @Schema(nullable = true) LocalDateTime deliveredAt,
            @Schema(description = "배송완료 출처 — 자동 확인 · 운영자 수정", nullable = true) String deliveredSourceLabel,
            @Schema(description = "공구 마감 시각(어-12) — 실제 종료 시각(기간 종료 · 조기 마감 · 중단). 발송 기한의 기산점. 공구 진행 중 · 공구 주문이 아니면 null",
                    nullable = true) LocalDateTime groupBuyClosedAt,
            @Schema(description = "배송완료일 이의 처리 건수(어-13) — 소비자 수령일 이의로 운영자가 배송완료일을 정정한 횟수(B3 · 이력 DELIVERED_AT_CORRECTED). "
                    + "반려 이의(disputeCount)와 별개. 이의 접수만 하고 정정하지 않은 건은 기록이 없어 세지 않는다", example = "0")
            int deliveredAtDisputeCount
    ) {
    }

    @Schema(name = "AdminOrderPurchaseConfirm")
    public record PurchaseConfirm(
            boolean paused,
            @Schema(nullable = true) Long remainingDays,
            @Schema(description = "확정 예정 — 정지 중이면 null", nullable = true) LocalDateTime dueAt,
            @Schema(nullable = true) LocalDateTime confirmedAt,
            @Schema(description = "기준 — DELIVERED(배송완료 + 7일) · SHIPPED(배송완료 미확인 · 송장 등록 + 28일 · 2026-11-10)",
                    example = "DELIVERED") String basis
    ) {
    }

    @Schema(name = "AdminOrderCancel")
    public record Cancel(LocalDateTime cancelledAt, String cancelTypeLabel, @Schema(nullable = true) String reasonLabel,
                         @Schema(nullable = true) String reasonDetail) {
    }

    @Schema(name = "AdminOrderCancelRequest")
    public record CancelRequest(
            Long cancelRequestId,
            String reasonLabel,
            @Schema(nullable = true) String reasonDetail,
            LocalDateTime requestedAt,
            @Schema(description = "브랜드 응답 마감(요청 + 2영업일). 자동 승인은 없다 — 지나면 운영자가 브랜드 확인 후 승인한다(`actions.canApproveCancelRequest`)")
            LocalDateTime respondDueAt,
            @Schema(description = "응답 마감 경과 — 처리 지연 「취소 요청 미응답」") boolean respondOverdue,
            List<Long> orderProductIds
    ) {
    }

    @Schema(name = "AdminOrderItem")
    public record Item(Long orderProductId, String productName, @Schema(nullable = true) String optionName,
                       Integer quantity, Integer returnedQuantity, Integer price, String status,
                       @Schema(nullable = true) String cancelTypeLabel) {
    }

    @Schema(name = "AdminOrderRefund")
    public record Refund(Long refundTaskId, @Schema(description = "환불번호 — 환불 관리 검색어", example = "RFD-918") String refundNo,
                         RefundTaskSource source, RefundTaskOrigin origin, String originLabel,
                         Integer amount, RefundTaskStatus status, @Schema(nullable = true) String lastError,
                         @Schema(nullable = true) LocalDateTime executedAt, LocalDateTime createdAt) {
    }

    @Schema(name = "AdminOrderHistory")
    public record History(@Schema(description = "이행 이력 종류 — 받는 사람 정보를 연 기록은 `RECIPIENT_UNMASKED`(주문 단위라 하위주문마다 같은 줄이 나온다)")
                          String eventType, String label, String actorType,
                          @Schema(description = "운영자 이름 — 운영자가 한 일만", nullable = true) String actorName,
                          @Schema(nullable = true) String detail, LocalDateTime occurredAt) {
    }

    @Schema(name = "AdminOrderActions")
    public record Actions(
            @Schema(description = "B3 배송완료일 수정 — 배송완료") boolean canCorrectDeliveredAt,
            @Schema(description = "B4 대행 송장 등록 — 상품준비중 ∧ 발송 기한 지남 ∧ 자동 알림 N회 무응답(근거 대기 · 시안 3회)")
            boolean canRegisterShipment,
            @Schema(description = "B4 · B5 대행 운영자 취소 — 신규 · 상품준비중 ∧ (대행 조건 충족 ∨ 위해성 리콜)") boolean canCancel,
            @Schema(description = "B5 운영자 사유 환불 편입 — 배송중 · 배송완료 · 구매확정(반송 중은 자동 환불이라 제외)") boolean canEnqueueRefund,
            @Schema(description = "B6 구매확정 후 하자 반품 대신 열기 — 구매확정(또는 배송완료) ∧ 배송완료 3개월 안") boolean canOpenDefectClaim,
            @Schema(description = "취소 요청 운영자 승인 — 검토 중 취소 요청 ∧ 브랜드 응답 마감(요청 + 2영업일) 경과. 브랜드 확인 후 승인한다")
            boolean canApproveCancelRequest
    ) {
    }

    // ------------------------------------------------------------------ 조치

    @Schema(name = "AdminCorrectDeliveredAtRequest", description = "B3 — 소비자 수령일 이의 · 배송완료일 수정")
    public record CorrectDeliveredAtRequest(
            @NotNull @Schema(description = "실제 수령일시", example = "2026-09-18T15:00:00") LocalDateTime deliveredAt,
            @NotBlank @Size(max = 300) @Schema(description = "정정 사유 — 이력에 남는다", example = "소비자 수령일 이의 · 택배사 확인") String reason,
            @Schema(description = "고칠 송장 id(`shipments[].shipmentId`) — 송장이 여러 장이면 필수(AH-15)", example = "88") Long shipmentId
    ) {
        public CorrectDeliveredAtRequest(LocalDateTime deliveredAt, String reason) {
            this(deliveredAt, reason, null);
        }
    }

    @Schema(name = "AdminShipmentRequest", description = "B4 — 운영자 대행 송장 등록")
    public record ShipmentRequest(
            @NotNull DeliveryCarrier carrier,
            @NotBlank @Schema(example = "640012345678") String trackingNumber,
            @NotBlank @Size(max = 300) @Schema(description = "대행 사유(필수) — 이력에 남는다", example = "자동 알림 3회 무응답 · 소비자 문의") String note,
            @Schema(description = "보낼 상품의 항목 번호 — 비우면 아직 보내지 않은 항목 전부(AH-15)", example = "[1]") List<Integer> itemNos
    ) {
        public ShipmentRequest(DeliveryCarrier carrier, String trackingNumber, String note) {
            this(carrier, trackingNumber, note, null);
        }
    }

    @Schema(name = "AdminCancelRequest", description = "B4 · B5 — 운영자 취소(미발송분)")
    public record CancelCommand(
            @NotNull @Schema(example = "DEFECT") SellerCancelReason reasonCode,
            @NotBlank @Size(max = 300) @Schema(description = "소비자에게 그대로 전달되는 설명") String consumerMessage
    ) {
    }

    @Schema(name = "AdminCancelRequestApproveRequest", description = "취소 요청 운영자 승인 — 브랜드 응답 마감 경과 후, 브랜드에 확인한 내용")
    public record CancelRequestApproveCommand(
            @NotBlank @Size(max = 500) @Schema(description = "브랜드 확인 내용 — 이력에 남고 브랜드 알림에는 들어가지 않는다",
                    example = "11.12 브랜드 담당자 통화 — 미발송 확인, 취소 동의") String brandConfirmNote
    ) {
    }

    @Schema(name = "AdminGroupBuyShippingProgress", description = "공구별 발송 현황 한 줄(68 계획 · AH-19)")
    public record GroupBuyShippingProgress(
            @Schema(example = "88") Long groupBuyId,
            @Schema(description = "공구명(계약 제목)", example = "데일리 선크림 공구") String groupBuyTitle,
            @Schema(example = "글로우코스") String brandName,
            @Schema(description = "발송 기한 — 남은 하위주문 가운데 가장 이른 것", example = "2027-01-06T14:59:59Z") LocalDateTime shipDueAt,
            @Schema(description = "보낸 주문 — 배송중 · 반송 중 · 배송완료 · 구매확정 하위주문 수", example = "40") long shippedCount,
            @Schema(description = "남은 주문 — 신규 · 상품준비중 하위주문 수(취소 제외)", example = "12") long remainingCount
    ) {
    }

    @Schema(name = "AdminOperatorRefundRequest", description = "B5 — 운영자 사유 환불 편입(집행은 환불 관리에서)")
    public record OperatorRefundRequest(
            @NotNull @Schema(description = "RECALL · POST_CONFIRM_DEFECT · NOT_RECEIVED(상품 미수령 · AH-6) — 반려 이의 인용 · 검수 무응답은 06b",
                    example = "RECALL")
            OperatorRefundReason reason,
            @NotNull @Min(1) @Schema(example = "24900") Integer amount,
            @NotBlank @Size(max = 500) @Schema(description = "근거 — 이력 · 환불 관리에 남는다. 상품 미수령은 택배사 조회 결과를 적는다") String detail,
            @Size(max = 500) @Schema(description = "택배사 조회 결과(AH-6) — 상품 미수령이면 필수", example = "CJ대한통운 고객센터 12.20 통화 — 간선 하차 뒤 분실 확인",
                    nullable = true) String carrierCheckResult
    ) {
    }

    @Schema(name = "AdminDefectClaimRequest", description = "B6 — 구매확정 후 하자 · 반품 대신 열기")
    public record DefectClaimRequest(
            @NotEmpty List<@Valid DefectItem> items,
            @NotNull @Schema(description = "DAMAGED_OR_DEFECTIVE · WRONG_OR_LATE_DELIVERY 만", example = "DAMAGED_OR_DEFECTIVE")
            ClaimReason reasonCode,
            @NotBlank @Size(max = 1000) @Schema(description = "하자 내용 — 1:1 문의 요약") String detail,
            @NotEmpty @Schema(description = "증빙 사진 URL — 1장 이상(문의에 첨부된 사진)") List<String> evidenceImageUrls,
            @NotNull @Schema(description = "하자 인지일(필수 · 58 계획 5-11) — 법정 청약철회 기한 「인지 + 30일」의 기산점. 배송완료일 이후 · 오늘 이전. "
                    + "06b 상세 `legalDeadline` 에 나온다", example = "2026-09-17")
            LocalDate defectNoticedOn
    ) {
    }

    @Schema(name = "AdminDefectClaimItem")
    public record DefectItem(@NotNull Long orderProductId, @NotNull @Min(1) Integer quantity) {
    }

    @Schema(name = "AdminDefectClaimResponse")
    public record DefectClaimResponse(Long requestId, List<Long> claimIds) {
    }
}
