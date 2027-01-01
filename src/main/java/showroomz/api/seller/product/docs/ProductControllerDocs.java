package showroomz.api.seller.product.docs;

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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;

import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.DTO.ValidationErrorResponse;
import showroomz.api.seller.product.DTO.ProductDto;
import showroomz.api.seller.product.DTO.SellerProductSearchCondition;
import showroomz.global.dto.PagingRequest;

@Tag(name = "Seller - Product", description = "파트너센터 상품 관리 API")
public interface ProductControllerDocs {

    @Operation(
            summary = "상품 등록",
            description = "백스테이지 관리자가 새로운 상품을 등록합니다. 카테고리, 가격, 옵션 조합(재고/판매가), 이미지, 상세 설명 및 공시 정보를 포함합니다.\n\n" +
                    "**필수 항목:**\n" +
                    "- categoryId: 카테고리 ID — 소분류만(옛 카테고리 · 대 · 중분류는 400 `CATEGORY_NOT_SELECTABLE`)\n" +
                    "- productNotice: 고시 칸. 양식의 필수 칸을 모두 적습니다(빠지면 400 `PRODUCT_NOTICE_REQUIRED` · 양식에 없는 칸은 400 `INVALID_INPUT`)\n" +
                    "- name: 상품명\n" +
                    "- regularPrice: 판매가 (정가). 할인가는 계약 단계에서 결정됩니다.\n\n" +
                    "**고시 양식 (1220 · AE):**\n" +
                    "- `noticeType` 을 생략하면 소분류 기본 양식입니다. [고시 양식 안내]에서 다른 양식을 골랐을 때만 보냅니다(22종 모두 가능 · 사유 없음 · 「직접 변경」 기록이 남음)\n" +
                    "- 양식별 칸 목록은 `GET /v1/seller/products/notice-forms`, 소분류의 기본 양식은 `GET /v1/seller/category` 의 `notice`\n" +
                    "- `openedWithdrawalRestricted` 를 생략하면 화장품 양식만 켜집니다\n\n" +
                    "**옵션 / 재고:**\n" +
                    "- 옵션 없는 상품: `optionGroups`·`variants` 생략(또는 빈 배열)하고 `stock`만 입력\n" +
                    "- 옵션 있는 상품: `optionGroups` + `variants`를 함께 전달 (`variants[].stock`에 조합별 재고)\n" +
                    "- `optionGroups`만 있고 `variants`가 없으면 400 오류\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "201",
                    description = "상품 등록 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.CreateProductResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"message\": \"상품이 성공적으로 등록되었습니다.\"\n" +
                                                    "}",
                                            description = "상품이 성공적으로 등록되었습니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 형식 오류",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "입력값 오류 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"입력값이 올바르지 않습니다.\",\n" +
                                                    "  \"errors\": [\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"name\",\n" +
                                                    "      \"reason\": \"상품명은 필수 입력값입니다.\"\n" +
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
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "카테고리 또는 마켓을 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "카테고리 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"CATEGORY_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 카테고리입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "권한 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "상품 등록 정보. 옵션 없는 상품은 stock만, 옵션 있는 상품은 optionGroups+variants를 사용합니다.",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ProductDto.CreateProductRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "옵션 없이 재고만 등록",
                                    summary = "optionGroups/variants 없이 stock만 입력",
                                    description = "단일 재고 상품. optionGroups·variants를 보내지 않고 stock으로 재고를 등록합니다.",
                                    value = "{\n" +
                                            "  \"categoryId\": 1,\n" +
                                            "  \"name\": \"프리미엄 린넨 셔츠\",\n" +
                                            "  \"sellerProductCode\": \"PROD-001\",\n" +
                                            "  \"regularPrice\": 59000,\n" +
                                            "  \"stock\": 999,\n" +
                                            "  \"representativeImageUrl\": \"https://example.com/image.jpg\",\n" +
                                            "  \"coverImageUrls\": [\n" +
                                            "    \"https://example.com/image1.jpg\",\n" +
                                            "    \"https://example.com/image2.jpg\"\n" +
                                            "  ],\n" +
                                            "  \"description\": \"<p>상품 상세 설명</p>\",\n" +
                                            "  \"productNotice\": {\n" +
                                            "    \"capacityWeight\": \"제품 상세 참고\",\n" +
                                            "    \"mainSpecs\": \"제품 상세 참고\",\n" +
                                            "    \"expirationPeriod\": \"제품 상세 참고\",\n" +
                                            "    \"usageMethod\": \"제품 상세 참고\",\n" +
                                            "    \"manufacturerSeller\": \"제품 상세 참고\",\n" +
                                            "    \"origin\": \"제품 상세 참고\",\n" +
                                            "    \"ingredients\": \"제품 상세 참고\",\n" +
                                            "    \"functionalCosmeticApproval\": \"제품 상세 참고\",\n" +
                                            "    \"precautions\": \"제품 상세 참고\",\n" +
                                            "    \"qualityAssurance\": \"제품 상세 참고\",\n" +
                                            "    \"customerServicePhone\": \"제품 상세 참고\"\n" +
                                            "  }\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "옵션(사이즈 Free) 포함 등록",
                                    summary = "optionGroups + variants로 재고 등록",
                                    description = "옵션 그룹과 조합(variant)을 함께 전달합니다. 재고는 variants[].stock에 넣습니다.",
                                    value = "{\n" +
                                            "  \"categoryId\": 1,\n" +
                                            "  \"name\": \"프리미엄 린넨 셔츠\",\n" +
                                            "  \"sellerProductCode\": \"PROD-001\",\n" +
                                            "  \"regularPrice\": 59000,\n" +
                                            "  \"representativeImageUrl\": \"https://example.com/image.jpg\",\n" +
                                            "  \"coverImageUrls\": [\n" +
                                            "    \"https://example.com/image1.jpg\",\n" +
                                            "    \"https://example.com/image2.jpg\"\n" +
                                            "  ],\n" +
                                            "  \"description\": \"<p>상품 상세 설명</p>\",\n" +
                                            "  \"productNotice\": {\n" +
                                            "    \"capacityWeight\": \"제품 상세 참고\",\n" +
                                            "    \"mainSpecs\": \"제품 상세 참고\",\n" +
                                            "    \"expirationPeriod\": \"제품 상세 참고\",\n" +
                                            "    \"usageMethod\": \"제품 상세 참고\",\n" +
                                            "    \"manufacturerSeller\": \"제품 상세 참고\",\n" +
                                            "    \"origin\": \"제품 상세 참고\",\n" +
                                            "    \"ingredients\": \"제품 상세 참고\",\n" +
                                            "    \"functionalCosmeticApproval\": \"제품 상세 참고\",\n" +
                                            "    \"precautions\": \"제품 상세 참고\",\n" +
                                            "    \"qualityAssurance\": \"제품 상세 참고\",\n" +
                                            "    \"customerServicePhone\": \"제품 상세 참고\"\n" +
                                            "  },\n" +
                                            "  \"optionGroups\": [\n" +
                                            "    {\n" +
                                            "      \"name\": \"사이즈\",\n" +
                                            "      \"options\": [\n" +
                                            "        {\n" +
                                            "          \"name\": \"Free\",\n" +
                                            "          \"price\": 0\n" +
                                            "        }\n" +
                                            "      ]\n" +
                                            "    }\n" +
                                            "  ],\n" +
                                            "  \"variants\": [\n" +
                                            "    {\n" +
                                            "      \"optionNames\": [\"Free\"],\n" +
                                            "      \"regularPrice\": 59000,\n" +
                                            "      \"stock\": 999,\n" +
                                            "      \"isRepresentative\": true\n" +
                                            "    }\n" +
                                            "  ]\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<ProductDto.CreateProductResponse> createProduct(
            @RequestBody ProductDto.CreateProductRequest request
    );

    @Operation(
            summary = "상품 개별 조회",
            description = "백스테이지에서 판매자가 특정 상품의 상세 정보를 조회합니다. 상품의 모든 정보와 처리 이력(`processingHistory`)을 포함합니다.\n\n" +
                    "- `displayStatus=HIDDEN` · `HIDE_REQUEST`인 경우 `latestHideInfo`에 가장 최근 미진열 사유·상세사유·일시·운영자명이 포함됩니다.\n" +
                    "- `groupBuyStatus`: PREPARING(준비 중), READY(준비 완료), IN_PROGRESS(판매 중), NOT_CONNECTED(연결없음, 등록 시 기본값)\n\n" +
                    "**processingHistory.historyType (상품 처리 이력):**\n" +
                    "- `PRODUCT_CREATED` → 상품 등록\n" +
                    "- `PRODUCT_INFO_UPDATED` → 브랜드가 상품 정보 수정\n" +
                    "- `STOCK_UPDATED` → 재고 수량 수정\n" +
                    "- `HIDDEN` → 미진열 처리\n" +
                    "- `REDISPLAYED` → 다시 진열\n" +
                    "- `HIDE_REQUESTED` → 미진열 요청\n" +
                    "- `PENDING_REVIEW` → 재검토 대기\n\n" +
                    "**권한:** SELLER\n" +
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
                    description = "권한 없음 또는 본인의 상품이 아님",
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
            @Parameter(
                    description = "조회할 상품 ID",
                    required = true,
                    example = "1"
            )
            @PathVariable Long productId
    );

    @Operation(
            summary = "상품 목록 조회 (페이징, 필터링, 검색)",
            description = "백스테이지에서 판매자가 자신의 상품 목록을 조회합니다. 페이징, 진열상태, 공구상태 필터 및 검색 기능을 지원합니다.\n\n" +
                    "**응답:** 글로벌 `PageResponse`(`content` + `pageInfo`) + 진열/공구 상태별 건수\n" +
                    "- `displayStatusCounts`: 검색어·공구상태 반영, 진열상태 필터 미반영\n" +
                    "- `groupBuyStatusCounts`: 검색어·진열상태 반영, 공구상태 필터 미반영\n\n" +
                    "**응답 필드:**\n" +
                    "- regularPrice: 판매가\n" +
                    "- createdAt: 등록일\n" +
                    "- modifiedAt: 수정일\n" +
                    "- stock: 재고 수량 (옵션 재고 합계)\n" +
                    "- groupBuyStatus: 공구 상태\n" +
                    "  - PREPARING: 준비 중\n" +
                    "  - READY: 준비 완료\n" +
                    "  - IN_PROGRESS: 판매 중\n" +
                    "  - NOT_CONNECTED: 연결없음 (등록 시 기본값)\n\n" +
                    "**검색 조건 (Query):**\n" +
                    "- displayStatus: 진열 상태 (DISPLAY, HIDDEN, PENDING_REVIEW, HIDE_REQUEST, 미입력 시 전체)\n" +
                    "- groupBuyStatus: 공구 상태 (PREPARING, READY, IN_PROGRESS, NOT_CONNECTED, 미입력 시 전체)\n" +
                    "- keyword: 검색어 (상품명 또는 브랜드 상품코드)\n" +
                    "- sortType: 정렬 (CREATED_AT, MODIFIED_AT, STOCK_ASC, 미입력 시 CREATED_AT)\n" +
                    "- page / size: 페이징\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "상품 목록 조회 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.ProductListResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"content\": [\n" +
                                                    "    {\n" +
                                                    "      \"productId\": 1,\n" +
                                                    "      \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "      \"sellerProductCode\": \"PROD-ABC-001\",\n" +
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
                    description = "권한 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            )
    })
    ResponseEntity<ProductDto.ProductListResponse> getProductList(
            @ParameterObject @ModelAttribute SellerProductSearchCondition condition,
            @ParameterObject @ModelAttribute PagingRequest pagingRequest
    );

    @Operation(
            summary = "상품 수정",
            description = "백스테이지 판매자가 기존 상품의 정보를 수정합니다. 수정하고 싶은 필드만 제공하면 해당 필드만 업데이트됩니다.\n\n" +
                    "**진열·공구 상태별 수정 규칙:**\n" +
                    "- 진열 + 공구 진행 아님: 전부 수정 가능\n" +
                    "- 진열 + 공구 진행 중: 옵션·재고만 수정 가능 (상품 정보 수정 시 `PRODUCT_EDIT_RESTRICTED`)\n" +
                    "- 미진열(운영자 사유) + 공구 무관: 전부 수정 가능 → 저장 시 `PENDING_REVIEW`(재검토 대기)로 전환 → 운영자 검토 후 진열\n" +
                    "- 미진열(브랜드 요청) + 공구 무관: 전부 수정 가능 → 재검토 대기 전환 없음(미진열 유지) → 운영자 검토 후 진열\n" +
                    "- 재고 수량: 모든 상태에서 수정 가능 (`variants`만 전달하면 재고만 갱신)\n" +
                    "- 옵션 구조 변경(`optionGroups` + `variants`): 진행 중인 계약·공구(체결 전 전 구간 · 공구 미종료)에 포함된 상품이면 400 `PRODUCT_OPTION_LOCKED_BY_CONTRACT` — 계약의 옵션별 최소 물량과 공구 판매가가 옵션에 매달려 있다. 재고만 수정은 허용\n\n" +
                    "**수정 가능한 항목:**\n" +
                    "- categoryId: 카테고리 ID\n" +
                    "- name: 상품명\n" +
                    "- sellerProductCode: 판매자 상품 코드\n" +
                    "- displayStatus: 진열 상태 (DISPLAY, HIDDEN, PENDING_REVIEW, HIDE_REQUEST)\n" +
                    "- regularPrice: 판매가 (정가). 할인가는 계약 단계에서 결정됩니다.\n" +
                    "- representativeImageUrl: 대표 이미지 URL\n" +
                    "- coverImageUrls: 커버 이미지 URL 목록\n" +
                    "- description: 상세 설명\n" +
                    "- categoryId · noticeType: 공구에 연결된 상품(`groupBuyStatus` ≠ NOT_CONNECTED)이면 진열 여부와 관계없이 바꿀 수 없습니다 — 409 `PRODUCT_CATEGORY_LOCKED`(같은 값을 보내는 것은 괜찮습니다)\n" +
                    "- productNotice: 상품정보제공고시 — 보내면 전체를 덮어쓰고 필수 칸을 검사합니다. 양식이 달라지면 함께 보내야 합니다(400 `PRODUCT_NOTICE_REQUIRED`)\n" +
                    "- openedWithdrawalRestricted: 반품 제한 체크 — 진열 중 공구 진행 상품은 바꿀 수 없습니다\n" +
                    "- optionGroups: 옵션 그룹 목록 (variants와 함께 제공해야 함)\n" +
                    "- variants: 옵션 목록 (optionGroups와 함께 제공 시 옵션 전체 교체, variants만 제공 시 재고만 갱신)\n\n" +
                    "**주의사항:**\n" +
                    "- 옵션 구조를 변경할 때는 optionGroups와 variants를 함께 제공해야 합니다.\n" +
                    "- 재고만 변경할 때는 variants만 제공하고, 기존 옵션명(`optionNames`)과 일치해야 합니다.\n" +
                    "- 이미지를 수정하는 경우, representativeImageUrl 또는 coverImageUrls를 제공하면 기존 이미지가 모두 삭제되고 새로운 이미지로 교체됩니다.\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "상품 수정 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.UpdateProductResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"productNumber\": \"SRZ-20251228-001\",\n" +
                                                    "  \"message\": \"상품이 성공적으로 수정되었습니다.\"\n" +
                                                    "}",
                                            description = "상품이 성공적으로 수정되었습니다."
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "400",
                    description = "입력값 형식 오류 또는 수정 제한",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ValidationErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "입력값 오류 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"INVALID_INPUT\",\n" +
                                                    "  \"message\": \"입력값이 올바르지 않습니다.\",\n" +
                                                    "  \"errors\": [\n" +
                                                    "    {\n" +
                                                    "      \"field\": \"regularPrice\",\n" +
                                                    "      \"reason\": \"판매가는 0 이상이어야 합니다.\"\n" +
                                                    "    }\n" +
                                                    "  ]\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "진열+공구 진행 중 상품 정보 수정 제한",
                                            value = "{\n" +
                                                    "  \"code\": \"PRODUCT_EDIT_RESTRICTED\",\n" +
                                                    "  \"message\": \"진열 중이며 공구 진행 중인 상품은 옵션·재고만 수정할 수 있습니다.\"\n" +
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
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "인증 실패 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"UNAUTHORIZED\",\n" +
                                                    "  \"message\": \"인증 정보가 유효하지 않습니다. 다시 로그인해주세요.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "403",
                    description = "권한 없음 또는 본인의 상품이 아님",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "상품 또는 카테고리를 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "상품 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"PRODUCT_NOT_FOUND\",\n" +
                                                    "  \"message\": \"존재하지 않는 상품입니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "상품 수정 정보 (수정하고 싶은 필드만 제공)",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ProductDto.UpdateProductRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시 (일부 필드만 수정)",
                                    value = "{\n" +
                                            "  \"name\": \"수정된 상품명\",\n" +
                                            "  \"regularPrice\": 69000,\n" +
                                            "  \"gender\": \"UNISEX\",\n" +
                                            "  \"displayStatus\": \"DISPLAY\"\n" +
                                            "}",
                                    description = "일부 필드만 수정하는 예시"
                            ),
                            @ExampleObject(
                                    name = "요청 예시 (재고만 수정)",
                                    value = "{\n" +
                                            "  \"variants\": [\n" +
                                            "    {\n" +
                                            "      \"optionNames\": [\"Free\"],\n" +
                                            "      \"regularPrice\": 59000,\n" +
                                            "      \"stock\": 50,\n" +
                                            "      \"isRepresentative\": true\n" +
                                            "    }\n" +
                                            "  ]\n" +
                                            "}",
                                    description = "optionGroups 없이 variants만 전달하면 기존 옵션의 재고만 갱신합니다."
                            ),
                            @ExampleObject(
                                    name = "요청 예시 (전체 필드 수정)",
                                    value = "{\n" +
                                            "  \"categoryId\": 1,\n" +
                                            "  \"name\": \"프리미엄 린넨 셔츠\",\n" +
                                            "  \"sellerProductCode\": \"PROD-001\",\n" +
                                            "  \"regularPrice\": 59000,\n" +
                                            "  \"gender\": \"UNISEX\",\n" +
                                            "  \"representativeImageUrl\": \"https://example.com/image.jpg\",\n" +
                                            "  \"coverImageUrls\": [\n" +
                                            "    \"https://example.com/image1.jpg\",\n" +
                                            "    \"https://example.com/image2.jpg\"\n" +
                                            "  ],\n" +
                                            "  \"description\": \"<p>상품 상세 설명</p>\",\n" +
                                            "  \"productNotice\": {\n" +
                                            "    \"capacityWeight\": \"제품 상세 참고\",\n" +
                                            "    \"mainSpecs\": \"제품 상세 참고\",\n" +
                                            "    \"expirationPeriod\": \"제품 상세 참고\",\n" +
                                            "    \"usageMethod\": \"제품 상세 참고\",\n" +
                                            "    \"manufacturerSeller\": \"제품 상세 참고\",\n" +
                                            "    \"origin\": \"제품 상세 참고\",\n" +
                                            "    \"ingredients\": \"제품 상세 참고\",\n" +
                                            "    \"functionalCosmeticApproval\": \"제품 상세 참고\",\n" +
                                            "    \"precautions\": \"제품 상세 참고\",\n" +
                                            "    \"qualityAssurance\": \"제품 상세 참고\",\n" +
                                            "    \"customerServicePhone\": \"제품 상세 참고\"\n" +
                                            "  },\n" +
                                            "  \"optionGroups\": [\n" +
                                            "    {\n" +
                                            "      \"name\": \"사이즈\",\n" +
                                            "      \"options\": [\n" +
                                            "        {\n" +
                                            "          \"name\": \"Free\",\n" +
                                            "          \"price\": 0\n" +
                                            "        }\n" +
                                            "      ]\n" +
                                            "    }\n" +
                                            "  ],\n" +
                                            "  \"variants\": [\n" +
                                            "    {\n" +
                                            "      \"optionNames\": [\"Free\"],\n" +
                                            "      \"regularPrice\": 59000,\n" +
                                            "      \"stock\": 999,\n" +
                                            "      \"isRepresentative\": true\n" +
                                            "    }\n" +
                                            "  ]\n" +
                                            "}",
                                    description = "전체 필드를 수정하는 예시"
                            )
                    }
            )
    )
    ResponseEntity<ProductDto.UpdateProductResponse> updateProduct(
            @Parameter(
                    description = "수정할 상품 ID",
                    required = true,
                    example = "1"
            )
            @PathVariable Long productId,
            @RequestBody ProductDto.UpdateProductRequest request
    );

    @Operation(
            summary = "상품 개별 삭제",
            description = "백스테이지에서 판매자가 본인 마켓의 상품 1건을 삭제합니다.\n\n" +
                    "- 삭제하면 브랜드 상품 목록과 소비자 화면에서 숨겨집니다. 되돌릴 수 없습니다. 주문 · 계약 · 정산 기록에는 그대로 남습니다.\n" +
                    "- 공구에 연결된 상품과, 운영팀 검토 · 서명 · 공구 생성 대기 중인 계약에 담긴 상품은 409 `PRODUCT_DELETE_NOT_ALLOWED` 입니다.\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "상품 삭제 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.DeleteProductResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productId\": 1,\n" +
                                                    "  \"message\": \"상품이 성공적으로 삭제되었습니다.\"\n" +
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
                    description = "권한 없음 (본인의 상품이 아님)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"FORBIDDEN\",\n" +
                                                    "  \"message\": \"접근 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "상품을 찾을 수 없음",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "상품 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"PRODUCT_NOT_FOUND\",\n" +
                                                    "  \"message\": \"상품을 찾을 수 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
                    )
            )
    })
    ResponseEntity<ProductDto.DeleteProductResponse> deleteProduct(
            @Parameter(
                    description = "삭제할 상품 ID",
                    required = true,
                    example = "1"
            )
            @PathVariable Long productId
    );

    @Operation(
            summary = "상품 일괄 삭제",
            description = "선택된 여러 상품을 일괄적으로 삭제합니다. 삭제의 뜻과 막는 조건은 개별 삭제와 같습니다.\n\n" +
                    "- 막힌 상품이 하나라도 섞이면 전체를 거절합니다(409 `PRODUCT_DELETE_NOT_ALLOWED` · 메시지에 막힌 productId).\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "일괄 삭제 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.BatchDeleteResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"message\": \"3개의 상품이 성공적으로 삭제되었습니다.\"\n" +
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
                    description = "권한 없음 (본인의 상품이 아님)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "권한 없음 예시",
                                            value = "{\n" +
                                                    "  \"code\": \"FORBIDDEN\",\n" +
                                                    "  \"message\": \"productId: 1, 3에 대한 권한이 없습니다.\"\n" +
                                                    "}"
                                    )
                            }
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
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "삭제할 상품 ID 목록",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ProductDto.BatchDeleteRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "요청 예시",
                                    value = "{\n" +
                                            "  \"productIds\": [1, 2, 3]\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<ProductDto.BatchDeleteResponse> batchDeleteProducts(
            @RequestBody ProductDto.BatchDeleteRequest request
    );

    @Operation(
            summary = "상품 일괄 품절/품절 해제 처리",
            description = "선택된 여러 상품의 품절 상태를 지정한 값으로 일괄 변경합니다.\n\n" +
                    "**동작 방식:**\n" +
                    "- `isOutOfStocked: true` → 품절 처리\n" +
                    "- `isOutOfStocked: false` → 품절 해제\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "일괄 품절/품절 해제 처리 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.BatchUpdateResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시 (품절 처리)",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"message\": \"3개의 상품이 성공적으로 품절 처리되었습니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "성공 예시 (품절 해제)",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"message\": \"3개의 상품이 성공적으로 품절 해제되었습니다.\"\n" +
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
                    description = "권한 없음 (본인의 상품이 아님)",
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
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "품절 상태를 변경할 상품 ID 목록 및 품절 상태",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ProductDto.BatchStockStatusRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "품절 처리 요청 예시",
                                    value = "{\n" +
                                            "  \"productIds\": [1, 2, 3],\n" +
                                            "  \"isOutOfStocked\": true\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "품절 해제 요청 예시",
                                    value = "{\n" +
                                            "  \"productIds\": [1, 2, 3],\n" +
                                            "  \"isOutOfStocked\": false\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<ProductDto.BatchUpdateResponse> batchUpdateStockStatus(
            @RequestBody ProductDto.BatchStockStatusRequest request
    );

    @Operation(
            summary = "상품 일괄 진열 상태 변경",
            description = "선택된 여러 상품의 진열 상태를 지정한 값으로 일괄 변경합니다.\n\n" +
                    "**진열 상태 값:**\n" +
                    "- `DISPLAY` → 진열\n" +
                    "- `HIDDEN` → 미진열\n" +
                    "- `PENDING_REVIEW` → 재검토 대기\n" +
                    "- `HIDE_REQUEST` → 미진열 요청\n\n" +
                    "**권한:** SELLER\n" +
                    "**요청 헤더:** Authorization: Bearer {accessToken}"
    )
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "일괄 진열 상태 변경 성공",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ProductDto.BatchUpdateResponse.class),
                            examples = {
                                    @ExampleObject(
                                            name = "성공 예시 (미진열 처리)",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"message\": \"3개의 상품이 성공적으로 미진열 처리되었습니다.\"\n" +
                                                    "}"
                                    ),
                                    @ExampleObject(
                                            name = "성공 예시 (진열 처리)",
                                            value = "{\n" +
                                                    "  \"productIds\": [1, 2, 3],\n" +
                                                    "  \"count\": 3,\n" +
                                                    "  \"message\": \"3개의 상품이 성공적으로 진열 처리되었습니다.\"\n" +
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
                    description = "권한 없음 (본인의 상품이 아님)",
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = ErrorResponse.class)
                    )
            ),
            @ApiResponse(
                    responseCode = "409",
                    description = "`PRODUCT_DISPLAY_LOCKED` 운영팀이 미진열했거나(HIDDEN) 다시 검토 중(PENDING_REVIEW)인 상품 · "
                            + "`BRAND_SUSPENDED` 이용 정지 중 다시 진열. 한 건이라도 걸리면 전체를 바꾸지 않는다(AG-1). 상품 수정에 진열 상태를 실어 보낼 때도 같다",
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
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "진열 상태를 변경할 상품 ID 목록 및 진열 상태",
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ProductDto.BatchDisplayStatusRequest.class),
                    examples = {
                            @ExampleObject(
                                    name = "진열 처리 요청 예시",
                                    value = "{\n" +
                                            "  \"productIds\": [1, 2, 3],\n" +
                                            "  \"displayStatus\": \"DISPLAY\"\n" +
                                            "}"
                            ),
                            @ExampleObject(
                                    name = "미진열 요청 처리 예시",
                                    value = "{\n" +
                                            "  \"productIds\": [1, 2, 3],\n" +
                                            "  \"displayStatus\": \"HIDE_REQUEST\"\n" +
                                            "}"
                            )
                    }
            )
    )
    ResponseEntity<ProductDto.BatchUpdateResponse> batchUpdateDisplayStatus(
            @RequestBody ProductDto.BatchDisplayStatusRequest request
    );

    @Operation(
            summary = "고시 양식 목록 (22종)",
            description = """
                    상품 정보 제공 고시 양식별 칸 목록입니다. 상품 등록 · 수정 화면이 소분류에 맞는 칸을 그릴 때 씁니다. 내용이 바뀌지 않으므로 한 번 받아 두고 씁니다.

                    **권한:** SELLER

                    - 소분류의 기본 양식 · 바뀔 수 있는 양식은 `GET /v1/seller/category` 의 `notice` 에 있습니다.
                    - 소분류에 `notice.extraRule` 이 있고 고른 양식의 `ruleFields` 에 같은 규칙이 있으면 `fields` 대신 그 칸을 그립니다(아동복 KC 인증 · 의약외품 허가번호 · 사료 표시).
                    - 칸은 모두 글 입력입니다. `multiline` 이면 여러 줄 입력입니다.
                    - 양식을 바꿀 때 `key` 가 같은 칸은 적은 내용을 남기고, 나머지는 지웁니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "양식 22종"),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<java.util.List<showroomz.api.common.product.dto.ProductNoticeDto.Form>> getNoticeForms();
}
