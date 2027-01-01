package showroomz.api.admin.product.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import showroomz.api.admin.product.DTO.AdminProductDto;
import showroomz.api.admin.product.DTO.AdminProductSearchCondition;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.DTO.ValidationErrorResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.api.seller.product.DTO.ProductDto;
import showroomz.global.dto.PagingRequest;

@Tag(name = "Admin - Product", description = "관리자 상품 관리 API")
public interface AdminProductControllerDocs {

    @Operation(
            summary = "관리자 상품 목록 조회 (페이징, 필터링, 검색)",
            description = "관리자가 모든 브랜드의 상품 목록을 조회합니다. 셀러 상품 목록과 동일한 구성이며, 응답에 마켓명을 포함합니다.\n\n" +
                    "**응답:** 글로벌 `PageResponse`(`content` + `pageInfo`) + 진열/공구 상태별 건수\n" +
                    "- `displayStatusCounts`: 검색어·공구상태 반영, 진열상태 필터 미반영\n" +
                    "- `groupBuyStatusCounts`: 검색어·진열상태 반영, 공구상태 필터 미반영\n\n" +
                    "**응답 필드:**\n" +
                    "- marketName: 마켓(브랜드)명\n" +
                    "- regularPrice: 판매가\n" +
                    "- createdAt: 등록일\n" +
                    "- modifiedAt: 수정일\n" +
                    "- stock: 재고 수량 (옵션 재고 합계)\n" +
                    "- reviewDueAt / reviewOverdue: 재검토 기한(브랜드가 마지막으로 고친 날 + 7일)과 초과 여부 — 재검토 대기만\n" +
                    "- groupBuyStatus: 공구 상태\n" +
                    "  - PREPARING: 준비 중\n" +
                    "  - READY: 준비 완료\n" +
                    "  - IN_PROGRESS: 판매 중\n" +
                    "  - NOT_CONNECTED: 연결없음 (등록 시 기본값)\n\n" +
                    "**검색 조건 (Query):**\n" +
                    "- displayStatus: 진열 상태 (DISPLAY, HIDDEN, PENDING_REVIEW, HIDE_REQUEST, 미입력 시 전체)\n" +
                    "- groupBuyStatus: 공구 상태 (PREPARING, READY, IN_PROGRESS, NOT_CONNECTED, 미입력 시 전체)\n" +
                    "- keyword: 검색어 (상품명, 상품번호, 브랜드상품코드, 브랜드명)\n" +
                    "- sortType: 정렬 (REVIEW_FIRST: 처리할 일 먼저, CREATED_AT, MODIFIED_AT, STOCK_ASC, 미입력 시 CREATED_AT)\n" +
                    "- page / size: 페이징\n\n" +
                    "**권한:** ADMIN\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "상품 목록 조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AdminProductDto.ProductListResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"content\": [\n" +
                                                    "    {\n" +
                                                    "      \"productId\": 1,\n" +
                                                    "      \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "      \"sellerProductCode\": \"PROD-ABC-001\",\n" +
                                                    "      \"marketName\": \"프리미엄 쇼핑몰\",\n" +
                                                    "      \"thumbnailUrl\": \"https://example.com/thumbnail.jpg\",\n" +
                                                    "      \"name\": \"프리미엄 린넨 셔츠\",\n" +
                                                    "      \"regularPrice\": 59000,\n" +
                                                    "      \"createdAt\": \"2025-12-28T14:30:00Z\",\n" +
                                                    "      \"modifiedAt\": \"2026-01-05T10:00:00Z\",\n" +
                                                    "      \"displayStatus\": \"DISPLAY\",\n" +
                                                    "      \"groupBuyStatus\": \"NOT_CONNECTED\",\n" +
                                                    "      \"stock\": 100\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"pageInfo\": {\n" +
                                                    "    \"currentPage\": 1,\n" +
                                                    "    \"totalPages\": 10,\n" +
                                                    "    \"totalResults\": 195,\n" +
                                                    "    \"limit\": 20,\n" +
                                                    "    \"hasNext\": true\n" +
                                                    "  },\n" +
                                                    "  \"displayStatusCounts\": {\n" +
                                                    "    \"all\": 195,\n" +
                                                    "    \"display\": 120,\n" +
                                                    "    \"hidden\": 40,\n" +
                                                    "    \"pendingReview\": 20,\n" +
                                                    "    \"hideRequest\": 15\n" +
                                                    "  },\n" +
                                                    "  \"groupBuyStatusCounts\": {\n" +
                                                    "    \"all\": 195,\n" +
                                                    "    \"preparing\": 0,\n" +
                                                    "    \"ready\": 0,\n" +
                                                    "    \"inProgress\": 0,\n" +
                                                    "    \"notConnected\": 195\n" +
                                                    "  }\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "권한 없음 (ADMIN 권한 필요)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    ResponseEntity<AdminProductDto.ProductListResponse> getProductList(
            @ParameterObject @ModelAttribute AdminProductSearchCondition condition,
            @ParameterObject @ModelAttribute PagingRequest pagingRequest
    );

    @Operation(
            summary = "관리자 상품 개별 조회",
            description = "관리자가 특정 상품의 상세 정보를 조회합니다. 브랜드 개별 상품 조회와 동일한 응답이며, 마켓 소유권 제한 없이 조회합니다.\n\n" +
                    "- `displayStatus=HIDDEN` · `HIDE_REQUEST` · `PENDING_REVIEW`인 경우 `latestHideInfo`에 가장 최근 미진열 사유·상세사유·일시·운영자명이 포함됩니다.\n" +
                    "- `groupBuyStatus`: PREPARING(준비 중), READY(준비 완료), IN_PROGRESS(판매 중), NOT_CONNECTED(연결없음, 등록 시 기본값)\n\n" +
                    "- `displayStatus=PENDING_REVIEW`면 `reviewDueAt` · `reviewOverdue`와 `changes`(미진열한 때와 달라진 칸)가 있습니다. 이 기능 전에 미진열한 상품은 `changes`가 null이라 비교를 그리지 않습니다.\n" +
                    "- `changes`의 상품 설명은 HTML 원문입니다. 화면에서 꼭 걸러서 보여 주세요.\n\n" +
                    "**processingHistory.historyType (상품 처리 이력):**\n" +
                    "- `PRODUCT_CREATED` → 상품 등록\n" +
                    "- `PRODUCT_INFO_UPDATED` → 브랜드가 상품 정보 수정\n" +
                    "- `STOCK_UPDATED` → 재고 수량 수정\n" +
                    "- `HIDDEN` → 미진열 처리\n" +
                    "- `HIDE_KEPT` → 미진열 유지\n" +
                    "- `REDISPLAYED` → 다시 진열\n" +
                    "- `HIDE_REQUESTED` → 미진열 요청\n" +
                    "- `PENDING_REVIEW` → 재검토 대기\n\n" +
                    "**권한:** ADMIN\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "상품 개별 조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.ProductDetailResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"marketId\": 1,\n" +
                                                    "  \"marketName\": \"프리미엄 쇼핑몰\",\n" +
                                                    "  \"categoryId\": 1,\n" +
                                                    "  \"categoryName\": \"의류\",\n" +
                                                    "  \"name\": \"프리미엄 린넨 셔츠\",\n" +
                                                    "  \"sellerProductCode\": \"PROD-ABC-001\",\n" +
                                                    "  \"representativeImageUrl\": \"https://example.com/image.jpg\",\n" +
                                                    "  \"coverImageUrls\": [\"https://example.com/image1.jpg\", \"https://example.com/image2.jpg\"],\n" +
                                                    "  \"regularPrice\": 59000,\n" +
                                                    "  \"displayStatus\": \"HIDDEN\",\n" +
                                                    "  \"groupBuyStatus\": \"NOT_CONNECTED\",\n" +
                                                    "  \"latestHideInfo\": {\n" +
                                                    "    \"hideReasonType\": \"PRODUCT_NOTICE_ERROR\",\n" +
                                                    "    \"hideReasonDescription\": \"상품 정보 제공 고시 오류\",\n" +
                                                    "    \"hideDetail\": \"성분 표기 누락\",\n" +
                                                    "    \"hiddenAt\": \"2026-06-20T11:20:00Z\",\n" +
                                                    "    \"processorName\": \"admin@showroomz.com\"\n" +
                                                    "  },\n" +
                                                    "  \"isRecommended\": false,\n" +
                                                    "  \"productNotice\": \"{\\\"origin\\\":\\\"대한민국\\\",\\\"ingredients\\\":\\\"제품 상세 참고\\\"}\",\n" +
                                                    "  \"description\": \"<p>상품 상세 설명</p>\",\n" +
                                                    "  \"createdAt\": \"2025-12-28T14:30:00Z\",\n" +
                                                    "  \"optionGroups\": [\n" +
                                                    "    {\n" +
                                                    "      \"optionGroupId\": 1,\n" +
                                                    "      \"name\": \"사이즈\",\n" +
                                                    "      \"options\": [\n" +
                                                    "        {\n" +
                                                    "          \"optionId\": 1,\n" +
                                                    "          \"name\": \"S\",\n" +
                                                    "          \"price\": 0\n" +
                                                    "        },\n" +
                                                    "        {\n" +
                                                    "          \"optionId\": 2,\n" +
                                                    "          \"name\": \"M\",\n" +
                                                    "          \"price\": 0\n" +
                                                    "        }\n" +
                                                    "      ]\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"variants\": [\n" +
                                                    "    {\n" +
                                                    "      \"variantId\": 1,\n" +
                                                    "      \"name\": \"S / Black\",\n" +
                                                    "      \"regularPrice\": 50000,\n" +
                                                    "      \"stock\": 100,\n" +
                                                    "      \"isRepresentative\": true,\n" +
                                                    "      \"optionIds\": [1, 2]\n" +
                                                    "    }\n" +
                                                    "  ],\n" +
                                                    "  \"processingHistory\": [\n" +
                                                    "    {\n" +
                                                    "      \"historyId\": 2,\n" +
                                                    "      \"historyType\": \"HIDDEN\",\n" +
                                                    "      \"title\": \"미진열 처리\",\n" +
                                                    "      \"previousDisplayStatus\": \"DISPLAY\",\n" +
                                                    "      \"newDisplayStatus\": \"HIDDEN\",\n" +
                                                    "      \"hideReason\": {\n" +
                                                    "        \"reasonType\": \"PRODUCT_NOTICE_ERROR\",\n" +
                                                    "        \"reasonDescription\": \"상품 정보 제공 고시 오류\",\n" +
                                                    "        \"detail\": \"성분 표기 누락\"\n" +
                                                    "      },\n" +
                                                    "      \"stockQuantity\": null,\n" +
                                                    "      \"processorName\": \"admin@showroomz.com\",\n" +
                                                    "      \"createdAt\": \"2026-06-20T11:20:00Z\"\n" +
                                                    "    },\n" +
                                                    "    {\n" +
                                                    "      \"historyId\": 1,\n" +
                                                    "      \"historyType\": \"PRODUCT_CREATED\",\n" +
                                                    "      \"title\": \"상품 등록\",\n" +
                                                    "      \"previousDisplayStatus\": null,\n" +
                                                    "      \"newDisplayStatus\": \"DISPLAY\",\n" +
                                                    "      \"hideReason\": null,\n" +
                                                    "      \"stockQuantity\": null,\n" +
                                                    "      \"processorName\": null,\n" +
                                                    "      \"createdAt\": \"2026-06-12T10:05:00Z\"\n" +
                                                    "    }\n" +
                                                    "  ]\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "권한 없음 (ADMIN 권한 필요)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "상품을 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    ResponseEntity<ProductDto.ProductDetailResponse> getProductById(
            @Parameter(description = "조회할 상품 ID", required = true, example = "1")
            @PathVariable Long productId
    );

    @Operation(
            summary = "관리자 상품 추천 상태 변경",
            description = "관리자가 특정 상품의 추천 상태를 변경합니다.\n\n" +
                    "**기능:**\n" +
                    "- 상품의 isRecommended 필드를 요청된 값으로 변경\n" +
                    "- 추천 상태가 변경된 상품 정보와 성공 메시지를 반환\n\n" +
                    "**권한:** ADMIN\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "추천 상태 변경 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AdminProductDto.UpdateRecommendationResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"isRecommended\": true,\n" +
                                                    "  \"message\": \"상품 추천 상태가 성공적으로 변경되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 형식 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "401",
                    description = "인증 실패",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "권한 없음 (ADMIN 권한 필요)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "상품을 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    ResponseEntity<AdminProductDto.UpdateRecommendationResponse> updateRecommendation(
            @Parameter(description = "추천 상태를 변경할 상품 ID", required = true, example = "1")
            @PathVariable Long productId,
            @RequestBody AdminProductDto.UpdateRecommendationRequest request
    );

    @Operation(
            summary = "관리자 상품 미진열 / 다시 진열 처리",
            description = "관리자가 상품을 미진열 처리하거나 다시 진열합니다.\n\n" +
                    "**미진열 처리 (HIDDEN):**\n" +
                    "- hideReasonType 필수\n" +
                    "- 사유: PRODUCT_NOTICE_ERROR(상품 정보 제공 고시 오류), AD_DISPLAY_VIOLATION(표시/광고 위반 의심), " +
                    "BRAND_REQUEST(브랜드 요청), OTHER(기타)\n" +
                    "- hideDetail(상세 사유)은 선택\n" +
                    "- 처리 이력에 미진열 사유+상세사유가 묶여 기록됨\n" +
                    "- 사유가 BRAND_REQUEST 면 브랜드가 직접 내린 것과 같은 **HIDE_REQUEST(미진열 요청)** 로 저장된다(AG-3) — 응답의 `displayStatus` 로 확인\n" +
                    "- 브랜드 알림에 사유와 상세 사유가 실린다(AG-5)\n" +
                    "- 이미 같은 상태면 이력 · 알림 없이 성공 응답만 반환\n\n" +
                    "**다시 진열 (DISPLAY):**\n" +
                    "- 미진열 사유 필드 초기\n" +
                    "- 처리 이력에 '다시 진열' 기록\n" +
                    "- **정지 중인 브랜드의 상품은 409 `BRAND_SUSPENDED`** — 정지를 먼저 해제한다(AG-1)\n" +
                    "- 이미 진열(DISPLAY) 상태면 이력 · 알림 없이 성공 응답만 반환\n\n" +
                    "**권한:** ADMIN"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "진열 상태 변경 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AdminProductDto.UpdateDisplayStatusResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "미진열 처리",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"displayStatus\": \"HIDDEN\",\n" +
                                                    "  \"hideReasonType\": \"PRODUCT_NOTICE_ERROR\",\n" +
                                                    "  \"hideDetail\": \"성분 표기 누락\",\n" +
                                                    "  \"message\": \"상품이 미진열 처리되었습니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "다시 진열",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"displayStatus\": \"DISPLAY\",\n" +
                                                    "  \"hideReasonType\": null,\n" +
                                                    "  \"hideDetail\": null,\n" +
                                                    "  \"message\": \"상품이 다시 진열되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(responseCode = "400", description = "입력값 오류",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "권한 없음",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "상품 없음",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = AdminProductDto.UpdateDisplayStatusRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "미진열 처리",
                                    value = "{\n" +
                                            "  \"displayStatus\": \"HIDDEN\",\n" +
                                            "  \"hideReasonType\": \"PRODUCT_NOTICE_ERROR\",\n" +
                                            "  \"hideDetail\": \"성분 표기 누락\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "다시 진열",
                                    value = "{\n" +
                                            "  \"displayStatus\": \"DISPLAY\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<AdminProductDto.UpdateDisplayStatusResponse> updateDisplayStatus(
            @Parameter(description = "상품 ID", required = true, example = "1")
            @PathVariable Long productId,
            @RequestBody AdminProductDto.UpdateDisplayStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    );

    @Operation(
            summary = "재검토 뒤 미진열 유지",
            description = """
                    브랜드가 고친 상품을 확인했지만 문제가 남았을 때 미진열을 이어 갑니다. 상태가 `HIDDEN` 으로 돌아가고, 브랜드에게 「상품 노출 중지가 이어져요」를 사유와 함께 보냅니다.
                    그때의 상품 정보를 새로 저장하므로 브랜드가 또 고치면 지금과 견준 `changes` 가 나옵니다.

                    **권한:** ADMIN · **조건:** `PENDING_REVIEW`(재검토 대기)"""
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "미진열 유지"),
            @ApiResponse(responseCode = "400", description = "사유 누락 · 기타인데 상세 사유 없음 · 브랜드 요청 사유"),
            @ApiResponse(responseCode = "404", description = "`PRODUCT_NOT_FOUND`"),
            @ApiResponse(responseCode = "409", description = "`PRODUCT_NOT_PENDING_REVIEW` 재검토 대기가 아님 · `PRODUCT_ALREADY_DELETED`")
    })
    ResponseEntity<AdminProductDto.UpdateDisplayStatusResponse> keepHidden(
            @Parameter(description = "상품 ID", example = "1") Long productId,
            AdminProductDto.KeepHiddenRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(
            summary = "관리자 상품 미진열 / 다시 진열 일괄 처리",
            description = "여러 상품을 일괄 미진열 처리하거나 다시 진열합니다.\n\n" +
                    "이미 동일 진열 상태인 상품은 이력 저장 없이 성공으로 포함됩니다.\n\n**권한:** ADMIN"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "일괄 처리 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = AdminProductDto.BulkUpdateDisplayStatusResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "일괄 미진열",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"displayStatus\": \"HIDDEN\",\n" +
                                                    "  \"message\": \"3개 상품이 미진열 처리되었습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(responseCode = "400", description = "입력값 오류",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "상품 없음",
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<AdminProductDto.BulkUpdateDisplayStatusResponse> bulkUpdateDisplayStatus(
            @RequestBody AdminProductDto.BulkUpdateDisplayStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    );
}
