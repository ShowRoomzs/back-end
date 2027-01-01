package showroomz.api.app.claim.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.app.claim.dto.UserClaimDto;
import showroomz.api.app.order.dto.OrderDto;
import showroomz.api.app.order.dto.UserOrderDto;
import showroomz.domain.order.type.ClaimType;

@Tag(name = "User - Claim", description = "사용자 반품·교환 API")
public interface UserClaimControllerDocs {

    @Operation(
            summary = "반품·교환 요청 폼 (C10-3 진입)",
            description = """
                    요청 화면을 그리는 데이터. 진입한 항목이 든 **하위 주문의 신청 가능 항목 전부**를 내린다 — 진입 항목은
                    `preselected` 로 체크된 채 그린다. 사유 · 택배사 · 금액은 여기서 받은 값만 쓴다(앱에 목록을 박지 않는다).

                    - `items[].exchangeOptions`(교환 폼만) — 같은 상품 · **같은 가격**의 옵션이다. 품절은 빼지 않고
                      `soldOut` 으로 내린다. `current`(받은 옵션)는 불량 · 오배송일 때만 고를 수 있다
                    - `reshipTo`(교환 폼만) — 교환받을 배송지의 기본값(원 주문 배송지 · 원문). 다른 배송지를 고르면
                      요청의 `reshipAddressId` 로 보낸다
                    - `items[].claimableQuantity` — 신청할 수 있는 수량(주문 수량 − 이미 반품된 수량 − 진행 중 · 반려된 수량).
                      2 이상이면 수량 선택을 그리고, 고른 값을 요청의 `items[].quantity` 로 보낸다(일부 수량만 반품·교환 가능).
                      금액은 `unitPrice × 수량` 이다 — 배송비는 수량과 무관하다
                    - `reasons[]` — `feeBearer` 가 `CONSUMER` 면 배송비가 발생하고 `SELLER` 면 0원. 회수는 둘 다 착불이다.
                      `detailRequired` 면 상세 내용 필수, `photoAllowed` 면 사진 블록을 연다.
                      반품 폼에만 `OTHER`(기타 · 직접 입력)가 있다 — 소비자 책임(배송비 차감)이고 상세 내용이 필수다.
                      검수에서 브랜드 책임으로 인정되면 차감액이 환불에 돌아온다
                    - `fees.consumerFault` — 고객 책임일 때의 배송비 합계. **반품**은 환불액에서 빼는 반품 배송비(`fees.returnFee` · 3,000원
                      고정)와 최초 배송비(무료배송으로 받은 주문만 · `fees.deductionRule`), **교환**은 요청할 때 결제하는 교환 배송비(6,000원
                      고정 · 왕복)다. 제주 · 도서산간은 추가비가 반품 1회 · 교환 2회 더해진다. 결제할 때 주문에 저장한 금액이라 그 뒤 바뀌지 않는다
                    - `fees.fullReturnShippingRefund` — 배송비를 내고 받은 주문의 상품을 전부 반품하면 함께 돌려주는 최초 배송비
                    - **고정 금액 도입 전에 결제한 주문은 종전 규칙 그대로 내려간다** — `returnFee` 0 · 교환은 재발송 편도 · 고객 책임 선불.
                      앱은 값과 `courierPayment` 만 보고 그리면 된다
                    - `paymentMethods`(교환 폼만) — 지금 열려 있는 결제수단. 주문서(C9)와 같은 목록이다. 고객 책임 교환의
                      교환 배송비를 결제할 때 여기서 고른 값을 요청의 `payment` 로 보낸다. 반품 폼은 null
                    - `returnTo` — 브랜드 반품 수취 주소(원문). 송장에 적는 값이다
                    - 회수는 사유와 상관없이 **받았던 택배사로 착불 발송**이다 — `receivedCarrier`(받았던 택배사) · `courierPayment`(안내용).
                      선불 · 택배사 선택 화면은 없다. 다른 택배사 송장도 받아 준다

                    **권한:** USER (본인 주문만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "INVALID_INPUT — 파라미터 누락 · 정의되지 않은 type",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "ORDER_PRODUCT_NOT_FOUND — 없는 항목이거나 남의 주문",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_NOT_ELIGIBLE — 배송완료가 아니거나(구매확정 뒤 포함) "
                    + "신청할 수량이 남지 않음(진행 중 · 이미 반려됨)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.FormResponse> getForm(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "진입한 주문 항목 ID", example = "1501") @RequestParam("orderProductId") Long orderProductId,
            @Parameter(description = "RETURN | EXCHANGE", example = "RETURN") @RequestParam("type") ClaimType type);

    @Operation(
            summary = "반품·교환 요청 (C10-3 [요청하기])",
            description = """
                    같은 하위 주문의 항목 여러 개를 **한 번에(한 박스로)** 요청한다. 사유 · 회수 송장은 요청에 하나다.
                    접수되면 브랜드 수락 없이 바로 진행된다 — 응답의 `claimIds` 중 하나로 상세를 열어 접수 화면을 그린다.

                    **교환(`type=EXCHANGE`)**
                    - 항목마다 `exchangeVariantId`(폼의 `exchangeOptions` 중 하나)가 필수다. 고객 책임 사유인데 받은 옵션과
                      같은 옵션을 고르면 400 `CLAIM_EXCHANGE_SAME_OPTION`
                    - 교환할 옵션의 재고는 **요청하는 순간 잡는다** — 없으면 409 `CLAIM_EXCHANGE_OUT_OF_STOCK`
                    - **고객 책임 교환은 교환 배송비를 결제해야 접수된다.** `payment`(결제 수단)가 필수이고, 응답의
                      `status` 가 `PAYMENT_PENDING`, `payment` 에 결제창 파라미터가 온다. 결제창을 닫으면
                      `POST /payments/{paymentId}/complete` 를 부른다. 30분 안에 결제되지 않은 요청은 지워진다
                    - 결제에 실패해 내용을 고쳐 다시 요청하면(새 `idempotencyKey`) 이전 미결제 요청은 지워진다.
                      같은 `idempotencyKey` 로 다시 보내면 요청은 그대로 두고 결제 시도만 새로 만든다(수단 변경)
                    - 브랜드 책임 교환은 결제 없이 바로 접수된다(`payment` null)
                    - `reshipAddressId` — 교환받을 배송지. 생략하면 원 주문 배송지

                    **공통**
                    - `invoice` 를 같이 내면 회수 중(`COLLECTING`)으로 시작한다. `null` 이면 「나중에 입력하기」 —
                      회수 대기(`REQUESTED`)로 접수되고 **7일 안에** 송장을 넣지 않으면 요청이 자동 취소된다
                    - `reasonDetail` — `detailRequired` 사유면 필수, 250자까지
                    - `imageUrls` — 이미지 업로드 API 가 준 URL. **`photoAllowed` 사유(브랜드 책임 · 기타)에서만** 받고 그 밖에는 무시한다. 10장까지
                    - `expectedFee` — 폼의 `fees` 에서 고른 값. 서버 계산과 다르면 409 `CLAIM_AMOUNT_CHANGED`(폼을 다시 받는다)
                    - `idempotencyKey` — 같은 키의 재요청은 새로 만들지 않고 기존 요청을 돌려준다
                    - 구매확정은 이 요청이 끝날 때까지 멈춘다(같은 하위 주문의 다른 항목 포함)

                    **권한:** USER (본인 주문만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "접수"),
            @ApiResponse(responseCode = "400", description = "INVALID_INPUT — 항목 없음 · 고를 수 없는 사유·택배사 · 글자 수·사진 수 초과 · "
                    + "결제가 필요한데 결제 수단 없음 / CLAIM_REASON_DETAIL_REQUIRED — 상세 내용 누락 / "
                    + "INVOICE_FORMAT_INVALID — 송장번호 형식 / CLAIM_EXCHANGE_OPTION_INVALID — 교환할 수 없는 옵션 · 옵션 누락 / "
                    + "CLAIM_EXCHANGE_SAME_OPTION — 고객 책임인데 받은 옵션과 같은 옵션",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "ORDER_GROUP_NOT_FOUND — 없는 주문이거나 남의 주문 / "
                    + "ORDER_PRODUCT_NOT_FOUND — 그 하위 주문의 항목이 아님(취소·전량 반품된 항목 포함) / "
                    + "ADDRESS_NOT_FOUND — 없는 배송지이거나 남의 배송지",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_NOT_ELIGIBLE — 배송완료가 아님 / CLAIM_QUANTITY_EXCEEDED — "
                    + "신청할 수량이 남지 않음 / CLAIM_AMOUNT_CHANGED — 배송비가 폼과 다름 / "
                    + "CLAIM_EXCHANGE_OUT_OF_STOCK — 교환할 옵션 재고 없음 / PAYMENT_METHOD_UNAVAILABLE — 닫힌 결제 수단",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "PAYMENT_GATEWAY_ERROR — 결제 준비 실패. 요청은 결제 대기로 남아 있다 — "
                    + "같은 `idempotencyKey` 로 다시 보내면 결제 시도만 새로 만든다",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.CreateResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                                       @Valid @RequestBody UserClaimDto.CreateRequest request);

    @Operation(
            summary = "반품·교환 상세 (C10-5 · 접수 화면)",
            description = """
                    요청(박스) 한 건의 상세. 경로의 `claimId` 는 진입한 항목이고, 응답의 `items` 에는 **같은 요청의 항목 전부**가
                    실린다(철회·자동 취소된 항목은 빠진다 — 진입한 항목은 취소됐어도 실린다).

                    - `items[].statusLabel` · `statusSub` · `actions` 는 서버가 내린다. `statusSubTone = ACTIVE`(로즈)는 고객이
                      할 일이 있을 때만이다 — 회수 송장 미등록 · 재발송 배송비 결제 필요
                    - `items[].rejection` — 검수에서 반려된 항목만. 브랜드가 적은 설명과 증빙 사진을 그대로 내린다
                    - `guide.visible` — 아직 보내기 전이거나 회수 중인 항목이 있을 때 「유의해 주세요」 박스를 그린다
                    - `info.collectionInvoice` 가 null 이면 `invoiceDueDate` 까지 등록해야 한다
                    - `info.pickupFrom` 은 마스킹, `info.returnTo`(브랜드 반품센터)는 원문이다
                    - `exchangePayment`(교환) — 요청 때 결제한 교환 배송비. 브랜드 책임이면 0원 · 「결제 없음」
                    - `info.reshipTo`(교환) — 교환받을 배송지(마스킹). `info.reshipAddressChangeable` 이 참이면 바꿀 수 있다
                    - `refund`(반품) — 요청 단위. `confirmed` 가 거짓이면 「환불 예정 금액」, 참이면 「환불 금액」.
                      `rejectedAmount` 는 반려돼 환불에서 빠진 상품 금액이다(없으면 null) · 전체 반려면 `amount = 0`.
                      반려 이의가 받아들여진 상품은 `rejectedAmount` 에서 빠지고 `disputeRefundAmount` 로 따로 내려간다 — 총 환불액은 `amount + disputeRefundAmount`.
                      빼는 줄은 `returnFeeDeduction`(반품 배송비) · `returnDeduction`(최초 배송비) · `reshipDeduction` ·
                      `collectFreightDeduction`, 더하는 줄은 `paidFeeRefund`(전부 반품이라 돌려준 최초 결제 배송비)다
                    - 검수 반려는 왕복 배송비를 고객이 낸다 — 전체 반려면 `reshipFee.amount` = 재발송 편도 + 착불 회수 운임(6,000원)
                    - `reshipFee` — 반려된 항목이 있거나 교환 사유가 번복됐을 때만. `WAITING` 이면 같은 박스의 나머지 검수가 끝나지 않아 결제 여부가
                      아직 정해지지 않은 것이다(블록을 열지 않는다). `overdue` 가 참이면 결제 기한(`dueDate`)이 지났다 —
                      「…까지 결제해 주세요」 대신 기한 지남 문구를 그린다(결제는 여전히 된다 · 보관 기한은 `storage`).
                      [결제] 는 `PAYABLE` 일 때만 연다 — `WAIVED`(브랜드 부담 · 0원) · `CANCELLED`(결제 취소 · 소멸)는 결제가 없다
                    - **교환 사유 번복 청구는 두 곳에 같은 값으로 내려간다** — `reshipFee`(합계 · 재발송 배송비 · 착불 운임 · 상태)와
                      `inspection.payment`. 결제 블록은 `inspection.payment` 기준으로 그리고, `reshipFee` 는 목록 · 할 일 줄과 맞춘다(58 계획 6-7)
                    - 반품 사유 `reasonLabel` 은 앱 문구다(「상품 파손 · 불량」 · 「오배송」) — 파트너 화면 라벨과 다를 수 있다
                    - 지금 내려가는 버튼은 `WITHDRAW` · `REGISTER_COLLECTION_INVOICE` · `INQUIRY` 다. 회수 조회 · 배송 조회 버튼은
                      그 API 가 생기는 배포에서 켠다

                    **권한:** USER (본인 요청만 — 남의 요청은 404)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND — 없는 요청이거나 남의 요청",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.DetailResponse> getDetail(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId);

    @Operation(
            summary = "회수 송장 등록 · 수정 (C10-5)",
            description = """
                    요청(박스) 단위로 적용된다 — 같은 요청의 항목 전부가 같은 송장을 쓴다. 응답은 갱신된 상세다.

                    - **회수 대기** 항목이면 **등록** — 요청의 항목 전부가 회수 중으로 넘어간다. 등록 기한(접수 + 7일)이 지났으면
                      요청이 이미 자동 취소됐다 → 409 `CLAIM_STATE_CHANGED`
                    - **회수 중** 항목이면 **수정** — **택배사 조회에 아직 잡히지 않았고** 등록 기한 전일 때만. 이미 스캔된 송장은
                      맞는 송장이라 고칠 수 없다 → 409 `CLAIM_INVOICE_NOT_EDITABLE`
                    - 송장번호의 하이픈·공백은 서버가 지운다. 택배사는 폼의 `carriers` 중 하나여야 한다

                    **권한:** USER (본인 요청만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "등록·수정 성공 — 갱신된 상세"),
            @ApiResponse(responseCode = "400", description = "INVALID_INPUT — 고를 수 없는 택배사 / INVOICE_FORMAT_INVALID — 송장번호 형식",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_STATE_CHANGED — 회수 대기·회수 중이 아님 · 등록 기한 지남 / "
                    + "CLAIM_INVOICE_NOT_EDITABLE — 이미 조회되는 송장 · 수정 기한 지남",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.DetailResponse> putCollectionInvoice(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId,
            @Valid @RequestBody UserClaimDto.InvoiceRequest request);

    @Operation(
            summary = "요청 철회 (C10-5 [요청 철회])",
            description = """
                    **회수 송장을 넣기 전(회수 대기)까지만** 철회할 수 있다. 항목 단위다 — 한 요청의 두 항목 중 하나만 철회할 수 있다.
                    철회하면 그 항목은 배송완료로 돌아가고 다시 요청할 수 있다. 앱은 주문 상세로 돌아간다.
                    교환 요청의 항목이 전부 철회되면 **결제한 재발송 배송비가 결제 취소된다**.

                    **권한:** USER (본인 요청만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "철회 성공"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_WITHDRAW_NOT_ALLOWED — 이미 회수가 시작됐거나 끝난 요청",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.WithdrawResponse> withdraw(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId);

    @Operation(
            summary = "재발송 배송비 결제 완료 (결제창 복귀)",
            description = """
                    결제창이 닫히면 부른다. 앱이 받은 결제창 결과는 보내지 않는다 — 서버가 포트원에 직접 조회해 확정한다.
                    **멱등이다** — 여러 번 불러도 결과가 같다.

                    - `paymentStatus = PAID` 이고 `claimStatus` 가 `REQUESTED` · `COLLECTING` 이면 요청이 접수된 것이다 →
                      `claimIds` 로 상세를 열어 접수 화면을 그린다
                    - `claimStatus` 가 `PAYMENT_PENDING` 그대로면 결제되지 않았다(취소 · 실패) → 요청 화면으로 돌아간다.
                      입력한 내용은 그대로 두고 다시 요청하면 된다
                    - 금액이 맞지 않거나, 요청이 이미 지워졌거나(30분 지남), 이미 다른 시도로 결제된 요청의 결제는
                      **자동 취소**된다
                    - 앱이 이 API 를 부르지 못해도(앱 종료 등) 웹훅과 정리 배치가 같은 확정을 한다

                    **권한:** USER (본인 결제만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "현재 상태"),
            @ApiResponse(responseCode = "404", description = "PAYMENT_NOT_FOUND — 없는 결제이거나 남의 결제",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "PAYMENT_GATEWAY_ERROR — 조회 실패. 상태는 바뀌지 않았다 — 다시 부른다",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.PaymentCompleteResponse> completePayment(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "결제 ID — 요청 응답의 payment.paymentId", example = "clm-41-1")
            @PathVariable("paymentId") String paymentId);

    @Operation(
            summary = "교환받을 배송지 변경 (C10-5 · C13-2)",
            description = """
                    교환 새 상품을 받을 곳을 내 배송지 중 하나로 바꾼다. 값을 요청에 복사해 든다 — 그 뒤 배송지를 수정·삭제해도
                    요청은 그대로다. 응답은 갱신된 상세다.

                    - **교환 요청이고 검수가 끝나기 전**(회수 대기 · 회수 중 · 검수 중)까지만 된다. 검수를 통과해 브랜드가
                      발송을 준비하기 시작하면 409 — 상세의 `info.reshipAddressChangeable` 이 참일 때만 버튼을 그린다
                    - 반품의 반려 상품 재발송지는 바꿀 수 없다(원 주문 배송지)
                    - 새 주소는 `POST /v1/user/delivery-addresses` 로 먼저 만들고 응답의 `id` 를 넘긴다
                    - 요청 화면(C10-3)에서 고른 배송지는 이 API 가 아니라 요청의 `reshipAddressId` 로 보낸다

                    **권한:** USER (본인 요청 · 본인 배송지만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "변경 성공 — 갱신된 상세"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND / ADDRESS_NOT_FOUND — 없는 배송지이거나 남의 배송지",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_ADDRESS_NOT_CHANGEABLE — 반품이거나 검수가 끝난 요청",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.DetailResponse> changeReshipAddress(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId,
            @Valid @RequestBody UserClaimDto.ReshipAddressRequest request);

    @Operation(
            summary = "반려 상품 재발송 배송비 결제 (C10-5 [결제하고 다시 받기])",
            description = """
                    검수에서 반려된 상품을 돌려받기 위한 재발송 배송비의 결제를 시작한다. 응답은 결제창 파라미터다 —
                    결제창을 띄우고, 돌아오면 `POST /v1/user/claims/payments/{paymentId}/complete` 를 부른다.

                    - 상세의 `reshipFee.state = PAYABLE` 일 때만 된다. 함께 보낸 상품의 검수가 아직 안 끝났거나(`WAITING`),
                      환불액에서 차감됐거나(`DEDUCTED`), 요청 때 낸 배송비로 충당됐거나(`COVERED`), 이미 결제됐으면 409
                    - **결제 기한(`reshipFee.dueDate`)이 지나도 결제할 수 있다** — 보관 중인 상품이 폐기되기 전까지
                    - 결제가 확정되면 그 요청의 반려 상품이 「발송 준비 중」으로 넘어간다
                    - 결제 수단은 주문서의 수단 목록과 같다. 수단을 바꿔 다시 부르면 새 결제가 만들어진다
                    - `expectedAmount` — 화면에 보인 금액. 서버 금액과 다르면 409 (상세를 다시 불러 그린다)

                    **권한:** USER (본인 요청만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "결제창 파라미터"),
            @ApiResponse(responseCode = "400", description = "INVALID_INPUT — 결제수단 · 카드사 · 간편결제 누락 / "
                    + "PAYMENT_METHOD_UNAVAILABLE — 지금 쓸 수 없는 수단",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_PAYMENT_NOT_REQUIRED — 낼 배송비가 없음 / "
                    + "CLAIM_AMOUNT_CHANGED — 금액이 화면과 다름",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "PAYMENT_GATEWAY_ERROR — 결제 준비 실패. 다시 부른다",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<OrderDto.PaymentWindow> payReshipFee(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID — 반려된 항목", example = "3021") @PathVariable("claimId") Long claimId,
            @Valid @RequestBody UserClaimDto.ReshipFeePaymentRequest request);

    @Operation(
            summary = "회수 조회 (C10-4)",
            description = """
                    보낸 상품이 브랜드에 도착해 검수가 끝날 때까지의 진행. 상세의 `TRACK_COLLECTION` 버튼이 연다.

                    - `stageIndex` — 5칸 바(`stages`)의 현재 칸: 0 접수 · 1 이동 중 · 2 도착 · 3 검수 · 4 환불/새 상품.
                      **-1** 이면 송장은 등록됐지만 택배사에 아직 잡히지 않았다(`trackable = false` — 「아직 조회되지 않아요」 화면)
                    - 검수에서 **반려**되면 3 에서 멈추고 `headline` 이 반려를 알린다 — 사유는 상세에서 본다
                    - `events[]` — 최신순. `source = COURIER` 는 택배 스캔, `BRAND` 는 브랜드의 입고 · 검수 처리다
                    - 요청에 상품이 여럿이어도 `item` 은 진입한 클레임 하나다 — 택배 구간은 박스 공통, 검수 구간은 그 상품의 것
                    - `invoiceEditable` 이면 [송장 수정]을 그린다 — `PUT /{claimId}/collection-invoice`
                    - 택배 이력은 서버가 주기적으로 받아 둔 값이다(실시간이 아니다)

                    **권한:** USER (본인 요청만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserClaimDto.CollectionTrackingResponse> trackCollection(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId);

    @Operation(
            summary = "재발송 배송 조회 (C10-2)",
            description = """
                    브랜드가 다시 보낸 상품의 배송 조회 — 교환한 새 상품, 또는 검수에서 반려되어 돌려보낸 상품.
                    응답 모양은 주문 배송 조회(`GET /v1/user/orders/{orderId}/items/{orderProductId}/tracking`)와 같다.

                    - `context` — `EXCHANGE_RESHIP`(교환 상품 발송) · `REJECT_RESHIP`(반려 상품 재발송).
                      `contextLabel` · `contextNote` 를 화면 상단에 그대로 그린다
                    - `item` 은 **실제로 오는 물건**이다 — 교환이면 새 옵션, 반려면 원래 옵션
                    - `state = NOT_SHIPPED` — 브랜드가 아직 송장을 등록하지 않았다(발송 준비 중)
                    - `shipDueAt` · `groupBuyEndAt` 은 내리지 않는다(주문 출고 전용)

                    **권한:** USER (본인 요청만)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "CLAIM_STATE_CHANGED — 재발송 단계가 아닌 요청"
                    + "(검수 전 · 환불로 끝난 반품 · 보관 기간이 끝난 반려)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<UserOrderDto.TrackingResponse> trackReship(
            @AuthenticationPrincipal UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021") @PathVariable("claimId") Long claimId);
}
