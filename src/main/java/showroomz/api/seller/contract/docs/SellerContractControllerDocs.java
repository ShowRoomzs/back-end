package showroomz.api.seller.contract.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.seller.contract.dto.ContractClausesResponse;
import showroomz.api.seller.contract.dto.ContractCreateRequest;
import showroomz.api.seller.contract.dto.ContractCreateResponse;
import showroomz.api.seller.contract.dto.ContractDetailResponse;
import showroomz.api.seller.contract.dto.ContractDocumentDownloadResponse;
import showroomz.api.seller.contract.dto.ContractDuplicateResponse;
import showroomz.api.seller.contract.dto.ContractDraftApprovalRequest;
import showroomz.api.seller.contract.dto.ContractTerminationRequestRequest;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.api.seller.contract.dto.ContractListItem;
import showroomz.api.seller.contract.dto.ContractResendRequestResponse;
import showroomz.api.seller.contract.dto.ContractReviewRequestRequest;
import showroomz.api.seller.contract.dto.ContractSummaryResponse;
import showroomz.api.seller.contract.dto.ContractUpdateRequest;
import showroomz.api.seller.contract.dto.ContractValidationResponse;
import showroomz.domain.contract.type.ContractDocumentType;
import showroomz.domain.contract.type.ContractSortType;
import showroomz.domain.contract.type.ContractTab;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.time.LocalDate;

@Tag(name = "Seller - Contract", description = "파트너센터 계약 관리 API")
public interface SellerContractControllerDocs {

    @Operation(
            summary = "계약 목록",
            description = """
                    상태 탭 · 검색 · 공구 기간 · 정렬로 계약을 조회한다(§26-1).

                    **권한:** SELLER

                    - `tab`: `ALL`(기본) · `DRAFT` · `REVIEW`(검토 대기+반려) · `SIGNING`(서명 진행중+공구 생성 대기) · `CONCLUDED` · `CLOSED`(거절+만료+취소).
                      탭은 필터일 뿐이며 응답의 `status`는 항상 9종 중 하나로 내려간다.
                    - `page`는 1부터 시작하고 `size` 기본값은 20이다. 응답은 `content`와 `pageInfo`를 갖는다.
                    - `entryMode`로 행 클릭 시 진입 모드(EDIT/VIEW)를 서버가 판정해 내려준다. FE가 상태표를 다시 들 필요가 없다.
                    - `title`이 비어 있는 작성중 계약은 `null`로 내려간다 — 서버는 `(공구명 미입력)` 같은 표시 문구를 지어내지 않는다.
                    - `startDate`/`endDate`는 **공구 기간이 그 구간에 걸치는** 계약을 찾는다. 기간이 아직 비어 있는 작성중 계약은 이 조건을 걸면 빠진다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "계약 목록과 페이징 정보",
                    content = @Content(schema = @Schema(implementation = PageResponse.class),
                            examples = @ExampleObject(value = """
                                    {"content":[{"contractId":128,"contractNumber":"CTR-20260813-001",
                                      "title":"가을 앰플 신제품 공구","counterpartyName":"글로우 지민",
                                      "itemCount":2,"startAt":"2026-09-01T10:00:00","endAt":"2026-09-17T23:59:00",
                                      "createdAt":"2026-08-13T10:00:00","status":"REVIEW_PENDING",
                                      "statusLabel":"검토 대기","statusTone":"INFO","entryMode":"VIEW"}],
                                     "pageInfo":{"currentPage":1,"totalPages":1,"totalResults":1,"limit":20,"hasNext":false}}
                                    """))),
            @ApiResponse(responseCode = "404", description = "브랜드(마켓) 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<PageResponse<ContractListItem>> getContracts(
            @Parameter(description = "상태 탭. ALL/DRAFT/REVIEW/SIGNING/CONCLUDED/CLOSED; 생략 시 ALL", example = "REVIEW") @RequestParam(required = false) ContractTab tab,
            @Parameter(description = "공구명 · 상대 쇼룸명 부분 검색", example = "앰플") @RequestParam(required = false) String keyword,
            @Parameter(description = "공구 기간 조회 시작일(yyyy-MM-dd). 종료일과 함께 지정하면 기간이 겹치는 계약 조회", example = "2026-09-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "공구 기간 조회 종료일(yyyy-MM-dd)", example = "2026-09-30")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "정렬 — CREATED_DESC(기본) / START_AT_ASC", example = "CREATED_DESC")
            @RequestParam(required = false) ContractSortType sort,
            @ModelAttribute PagingRequest pagingRequest);

    @Operation(
            summary = "탭 카운트 · GNB 배지",
            description = """
                    탭별 건수와 「지금 조치해야 하는」 건수를 돌려준다(설계서 4-4).

                    **권한:** SELLER

                    목록 API와 분리돼 있다 — GNB 배지는 계약 화면이 아닌 곳에서도 폴링되는데,
                    목록에 카운트를 얹으면 배지 하나 때문에 매번 20건을 조회하게 된다.

                    `actionRequiredCount`에 들어가는 것은 둘뿐이다.
                    - `REVIEW_REJECTED` — 브랜드 조치로만 풀리는 유일한 진행 상태
                    - `SIGNING` 이면서 상대만 서명을 마친 상태(B4c)

                    검토 대기·공구 생성 대기는 공이 상대에게 있는 정상 대기라 넣지 않는다 —
                    브랜드가 할 수 없는 일로 배지가 켜지면 안 된다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "6개 탭 건수와 조치 필요 건수",
                    content = @Content(schema = @Schema(implementation = ContractSummaryResponse.class),
                            examples = @ExampleObject(value = """
                                    {"tabCounts":{"ALL":14,"DRAFT":2,"REVIEW":2,"SIGNING":2,"CONCLUDED":5,"CLOSED":3},
                                     "actionRequiredCount":1}
                                    """))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "SELLER · CREATOR 가 아님 (`FORBIDDEN`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "판매자 · 브랜드(마켓) 없음 (`SELLER_NOT_FOUND` · `MARKET_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractSummaryResponse> getSummary();

    @Operation(
            summary = "작성 폼 선택지",
            description = """
                    계약 작성 폼의 드롭다운 선택지 — **연결됨 상대 전량 + 진열 상품 전량**(설계서 4-1).

                    **권한:** SELLER

                    기존 `/v1/seller/connections`·`/v1/seller/products`를 쓰지 않는 이유는 둘이 목록용이라
                    페이징·필터가 계약 폼과 다르기 때문이다. 상품에는 **현재 정가**를 동봉해,
                    공구가를 입력하는 즉시 할인율과 H1(공구가 > 정가)을 화면이 먼저 비출 수 있게 한다.

                    상품마다 **옵션 전량**(`options[]`)을 동봉한다 — 상품을 고르면 이 목록이 그대로 옵션 행이 되고,
                    옵션 행에는 **최소 물량만** 입력한다. 공구가·리워드율은 상품 단위다. `stock`은 참고값이며
                    서버는 최소 물량 ≤ 재고를 판정하지 않는다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "연결된 상대와 진열 상품 전체",
                    content = @Content(schema = @Schema(implementation = ContractFormSourcesResponse.class),
                            examples = @ExampleObject(value = """
                                    {"counterparties":[{"creatorId":31,"showroomName":"글로우 지민",
                                      "connectionId":54,"profileImageUrl":null}],
                                     "products":[{"productId":87,"productName":"수분진정 세럼 30ml",
                                      "regularPrice":32000,"thumbnailUrl":null,
                                      "options":[{"variantId":301,"variantName":"단품","regularPrice":32000,"stock":420,"isRepresentative":true},
                                                 {"variantId":302,"variantName":"2개 세트","regularPrice":60000,"stock":180,"isRepresentative":false}]}]}
                                    """))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "SELLER · CREATOR 가 아님 (`FORBIDDEN`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "판매자 · 브랜드(마켓) 없음 (`SELLER_NOT_FOUND` · `MARKET_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractFormSourcesResponse> getFormSources();

    @Operation(summary = "제안서에서 가져오기 미리보기(B1 · 61 설계서 9-1)",
            description = "수락한 제안(보낸 건)의 사본을 계약 칸 값(`values`)으로 바꿔 준다 — 화면은 이 값으로 칸을 덮어쓰고 `proposalSendId` 를 실어 PUT 한다.\n\n"
                    + "- 공구 기간: 제안서가 일수만이면 비움(`periodClearedReason=DAYS_ONLY`), 시작일이 오늘 + 7일보다 앞이면 비움(`LEAD_TIME`). 아니면 시작일 10:00 · 종료일 23:59(KST)\n"
                    + "- 옵션 행은 상품의 지금 옵션 전량 · 최소 물량 · 지급 시점 · 고지 확인은 비움(직접 입력)\n"
                    + "- 가져오지 않음: 배송 · 진행 일정 · 강조할 점 · 피할 표현 · 가격 공개 · 비고 · 소비자 혜택 · 수정 횟수\n"
                    + "- `violations`: 지금 상품 상태로 돌린 하드 검증(빈 칸 제외) — 진열에서 내려간 상품 · 정가 < 공구가\n\n"
                    + "내 건 · 수락 · 그 인플루언서와 지금 연결됨이 아니면 409 `PROPOSAL_IMPORT_NOT_ALLOWED`. 원본 제안서를 지웠어도 가져올 수 있다.\n\n**권한:** SELLER")
    @ApiResponses({@ApiResponse(responseCode = "200", description = "미리보기"),
            @ApiResponse(responseCode = "409", description = "PROPOSAL_IMPORT_NOT_ALLOWED")})
    ResponseEntity<showroomz.api.seller.contract.dto.ContractProposalImportResponse> proposalImport(
            @Parameter(description = "수락한 보낸 건 ID") Long proposalSendId);

    @Operation(
            summary = "표준 조항",
            description = """
                    작성 화면의 표준 조항 카드와 전문 모달(C5)이 함께 쓰는 응답이다.

                    **권한:** SELLER

                    요약과 전문을 같은 행에서 파생시킨다(설계서 4-6) — 두 목록을 따로 관리하면
                    현재 시안의 요약 11개 ↔ 전문 9조 같은 어긋남이 또 생긴다.

                    문안이 법률 검토 대기인 조항(단독 판매·샘플 제공)은 `fullTitle`·`fullBody`가 `null`이다.
                    전문 모달은 이 두 값이 있는 조항만 그린다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "현행 조항 버전과 요약·전문",
                    content = @Content(schema = @Schema(implementation = ContractClausesResponse.class),
                            examples = @ExampleObject(value = """
                                    {"clauseVersionId":1,"versionNumber":"1.0","effectiveDate":"2026-01-01",
                                     "clauses":[{"code":"PRICE_POLICY","summaryTitle":"가격 정책",
                                       "summaryDescription":"공구 기간 중 타 채널 최저가 준수",
                                       "fullTitle":"제3조 최저가 정책",
                                       "fullBody":"브랜드는 공구 기간 중 동일 상품을 공구가보다 낮은 가격으로 타 채널에 판매하지 않는다. 불가피한 사유가 있으면 사전에 인플루언서에게 알리고 협의한다."}]}
                                    """))),
            @ApiResponse(responseCode = "404", description = "시행중인 표준 조항 버전 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractClausesResponse> getClauses();

    @Operation(
            summary = "계약 상세",
            description = """
                    상세 화면 13종(B2a·B3c·B3d·B4·B4a·B4b·B4c·B5·B5a·B5b·B6·B7·B8)이 **이 응답 하나**를 쓴다.
                    화면 분기는 FE가 값으로 고른다(설계서 4-5).

                    **권한:** SELLER (본인 브랜드 계약만)

                    - `permissions` — 버튼 노출 판정을 서버가 내려준다. FE가 상태 × 서명 조합 × 지급 여부 판정을
                      복제하면 서버 허용 집합과 어긋나는 버튼이 생긴다.
                    - `signature.asOf` — 서명 값은 어드민이 모두싸인에서 손으로 옮겨 적은 것이므로 「언제 기준」인지를 함께 내린다.
                    - `settlement.pgFeeRate` — 자문 회신 전이라 **항상 null**이다. 0으로 내리면 화면이 「0%」로 읽어
                      수수료가 없다는 뜻이 되어버린다.
                    - `fixedFee.obligationAlive` — 종결 3종이면 false. 화면이 「지급 의무 소멸」로 바뀌는 근거다.
                    - `version` — 임시저장(PUT)에 그대로 되돌려 보낸다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "계약 조건·서명·문서·버튼 권한·이력",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "403", description = "해당 브랜드의 계약이 아님",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "존재하지 않는 계약",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> getContract(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Parameter(description = "목록 조건 — 상태 탭. 목록 조건을 하나라도 보내면 같은 조건 · 정렬로 navigation(이전 · 다음 계약 id)을 채운다(통합 요청 D3)",
                    example = "REVIEW") @RequestParam(required = false) ContractTab tab,
            @Parameter(description = "목록 조건 — 공구명 · 상대 쇼룸명 부분 검색") @RequestParam(required = false) String keyword,
            @Parameter(description = "목록 조건 — 공구 기간 조회 시작일(yyyy-MM-dd)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "목록 조건 — 공구 기간 조회 종료일(yyyy-MM-dd)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "목록 조건 — 정렬 CREATED_DESC(기본) / START_AT_ASC")
            @RequestParam(required = false) ContractSortType sort);

    @Operation(
            summary = "계약 문서 다운로드",
            description = """
                    계약 문서의 다운로드 URL을 돌려준다. 상태에 따라 받을 수 있는 종류가 다르다.

                    **권한:** SELLER (본인 브랜드 계약만)

                    | 상태 | 받을 수 있는 문서 |
                    |---|---|
                    | `REVIEW_PENDING` · `SIGNING` · `CONCLUSION_PENDING` | `GENERATED_DRAFT` 계약서 생성본 — 운영자가 내려받는 것과 같은 파일 |
                    | `CONCLUDED` | `SIGNED_PDF` 서명 완료 계약서 · `AUDIT_TRAIL` 감사 추적 인증서 |
                    | 그 외 | 없음 |

                    생성본은 검토 요청 시점에 만들어진다. 그때 생성이 실패했으면(인프라 장애) 운영자가 처음 내려받을 때
                    만들어지고, 그 전이면 404다.
                    요청 취소 후 재제출한 경우 이전 제출본의 생성본은 내려가지 않는다.

                    체결 문서는 어드민이 모두싸인에서 받아 업로드한다. 교체·삭제 경로는 만들지 않는다 —
                    서명 원본이 바뀌면 계약의 증거가 사라진다(§28-6).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "다운로드 URL과 파일 메타데이터",
                    content = @Content(schema = @Schema(implementation = ContractDocumentDownloadResponse.class),
                            examples = @ExampleObject(value = """
                                    {"documentType":"SIGNED_PDF","documentTypeLabel":"서명 완료 계약서",
                                     "downloadUrl":"https://example.com/contracts/128/signed.pdf",
                                     "originalName":"signed-contract.pdf","sizeBytes":126384,
                                     "contentType":"application/pdf","uploadedAt":"2026-08-20T15:00:00"}
                                    """))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 또는 지금 상태에서 문서 종류를 받을 수 없거나 아직 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDocumentDownloadResponse> getDocument(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Parameter(description = "문서 종류: GENERATED_DRAFT / SIGNED_PDF / AUDIT_TRAIL", example = "SIGNED_PDF")
            @PathVariable ContractDocumentType type);

    @Operation(
            summary = "계약 초안 생성",
            description = """
                    **빈 초안**을 만든다(B1). 계약 조건은 여기서 받지 않고 임시저장(PUT)으로 채운다.

                    **권한:** SELLER

                    스레드 경유 진입이면 `creatorId`를 함께 보낸다 — 상대가 **고정**되고 이후 PUT에서
                    상대 변경이 거부된다(§25-5-1 "자동 지정 · 변경 불가").

                    계약번호는 여기서 부여하지 않는다. 초안마다 번호를 태우면 **버려진 초안이 번호를 먹어**
                    일련번호에 구멍이 생긴다 — 번호는 검토 요청 시점에 붙는다(설계서 1-7).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "빈 초안 생성 성공. contractId와 첫 저장용 version 반환",
                    content = @Content(schema = @Schema(implementation = ContractCreateResponse.class),
                            examples = @ExampleObject(value = """
                                    {"contractId":128,"version":0}
                                    """))),
            @ApiResponse(responseCode = "400", description = "연결됨 상태가 아닌 상대 (`CONTRACT_COUNTERPARTY_NOT_CONNECTED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractCreateResponse> createContract(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "일반 진입은 빈 객체({})로 생성한다. 스레드 진입은 creatorId를 보낸다.",
                    required = true,
                    content = @Content(schema = @Schema(implementation = ContractCreateRequest.class),
                            examples = {
                                    @ExampleObject(name = "일반 진입", value = "{}"),
                                    @ExampleObject(name = "스레드 진입", value = "{\"creatorId\":31,\"connectionId\":54}")
                            }))
            @Valid @RequestBody ContractCreateRequest request);

    @Operation(
            summary = "임시저장",
            description = """
                    계약 조건을 저장한다 — **전체 교체(PUT 시맨틱)**다(설계서 4-2).

                    **권한:** SELLER · **허용 상태:** `DRAFT` · `REVIEW_REJECTED`

                    - 항목 배열은 통째로 교체되고 `sortOrder`는 배열 index로 채워진다. 빈 배열이면 전부 삭제다.
                    - **형식만** 본다 — 길이·숫자 범위·enum·10원 단위. 필수 미입력은 막지 않는다.
                      그러지 않으면 "검토 요청 전까지 임시저장할 수 있습니다"가 거짓이 된다(설계서 0-3).
                    - **상품을 바꾼 행은 공구가·리워드율·옵션별 최소 물량이 초기화된다**(§25-5-3). 서버도 집행하므로
                      기존 행은 `contractItemId`를 그대로 돌려보내야 한다 — 식별자가 없으면 중간 행 삭제로
                      밀려 올라온 행을 상품 변경으로 오인한다.
                    - **옵션 행은 서버가 만든다** — 상품의 현재 옵션 전량이 행이 되고, `items[].options[]`는 옵션별
                      최소 물량만 싣는다. 보내지 않은 옵션은 수량 null로 저장된다. 상품 단위 최소 물량은 받지 않는다
                      (옵션 합계의 파생값). 상품의 옵션이 아닌 `variantId`는 400 `CONTRACT_ITEM_OPTION_NOT_OF_PRODUCT`,
                      같은 옵션 두 번은 400 `CONTRACT_ITEM_OPTION_DUPLICATED`.
                    - 검토 요청 이후에는 409(`CONTRACT_EDIT_LOCKED`)다. 편집 잠금은 화면 상태가 아니라 서버 권한이다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공 — 갱신된 version과 서버가 보정한 항목을 포함한 상세",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "400", description = "형식 위반(10원 단위 등) · 연결되지 않은 상대 · 남의 상품 · 상품의 옵션이 아님 · 옵션 중복",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "편집 잠금 (`CONTRACT_EDIT_LOCKED`) · 다른 곳에서 먼저 저장됨 (`CONTRACT_MODIFIED_ELSEWHERE`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class),
                            examples = @ExampleObject(value = """
                                    {"code":"CONTRACT_MODIFIED_ELSEWHERE","message":"다른 곳에서 먼저 저장되었습니다."}""")))
    })
    ResponseEntity<ContractDetailResponse> updateContract(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "폼 전체를 교체한다. 미입력 필드는 null, 상품이 없으면 items는 빈 배열로 보낸다.",
                    required = true,
                    content = @Content(schema = @Schema(implementation = ContractUpdateRequest.class),
                            examples = @ExampleObject(value = """
                                    {"version":3,"creatorId":31,"title":"가을 앰플 신제품 공구",
                                     "groupBuyStartAt":"2026-09-01T10:00:00","groupBuyEndAt":"2026-09-17T23:59:00",
                                     "fixedFeeAmount":100000,"fixedFeeTrigger":"POST_REGISTERED",
                                     "fixedFeeNoticeAgreed":true,"contentFeedCount":1,"contentReelsCount":1,
                                     "contentStoryCount":0,"contentDueDate":"2026-09-03",
                                     "secondaryUseAllowed":true,"secondaryUsePeriodType":"FIXED",
                                     "secondaryUseMonths":3,"brandPreReview":true,"note":"제품 특징을 소개해 주세요.",
                                     "items":[{"contractItemId":42,"productId":87,"groupBuyPrice":22000,
                                               "rewardRate":15.0,
                                               "options":[{"variantId":301,"minQuantity":200},
                                                          {"variantId":302,"minQuantity":100}]}]}
                                    """)))
            @Valid @RequestBody ContractUpdateRequest request);

    @Operation(
            summary = "계약 삭제",
            description = """
                    **작성중 · 검토 반려** 계약을 지운다. 상세의 `permissions.canDelete`와 같은 판정이다.

                    **권한:** SELLER · **허용 상태:** `DRAFT` · `REVIEW_REJECTED`

                    검토 대기 이후의 계약은 지울 수 없다 — 되돌림은 취소이지 삭제가 아니다(설계서 4-2).
                    검토 대기는 먼저 [요청 취소]로 작성중으로 되돌린 뒤 지운다.

                    행은 남기고 삭제 표시만 한다 — 검토 반려 계약은 계약번호·어드민 반려 이력·제출본 PDF를 이미 가지고 있다.
                    삭제된 계약은 목록·탭 카운트·상세 어디에도 나오지 않고(상세는 404), 어드민 화면에서도 사라진다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "삭제할 수 없는 상태(`CONTRACT_EDIT_LOCKED`) · "
                    + "다른 탭의 검토 요청과 경합(`CONTRACT_STATUS_CONFLICT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<Void> deleteContract(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(
            summary = "검증 (상태 불변)",
            description = """
                    상태를 바꾸지 않고 하드 H1~H8 · 경고 W1~W6 판정만 돌려준다(설계서 2-4).

                    옵션 판정 3종 — `ITEM_OPTIONS_MISMATCH`(저장 뒤 상품의 옵션 구성이 바뀜 · 다시 저장하면 풀린다,
                    `items[i].options`) · `ITEM_OPTION_MIN_QUANTITY_REQUIRED`(`items[i].options[j].minQuantity`) ·
                    `ITEM_OPTION_SALE_PRICE_NEGATIVE`(공구가 + 옵션가 < 0).

                    **권한:** SELLER

                    쓰는 곳 둘 — ① 검토 요청 확인 모달(C3)이 열거할 경고를 받는다 ② 재작성 직후 위반 행을 표시한다.

                    `hardViolations[].kind`를 반드시 구분해 쓸 것:
                    - `REQUIRED`(미입력) → **에러 문구 없이** [검토 요청] 버튼만 비활성
                    - `RULE`(규칙 위반) → 해당 필드에 에러 문구

                    이 구분 없이 메시지를 전부 뿌리면 빈 폼에 빨간 문구가 8개 뜬다(§25-6 · 설계서 2-5).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "상태를 바꾸지 않은 검증 결과",
                    content = @Content(schema = @Schema(implementation = ContractValidationResponse.class),
                            examples = @ExampleObject(value = """
                                    {"canSubmit":false,
                                     "hardViolations":[{"code":"H1","kind":"RULE","field":"items[0].groupBuyPrice",
                                       "message":"공구가는 정가 이하여야 합니다."}],
                                     "warnings":[{"code":"W2","message":"리워드율이 40%를 넘습니다."}]}
                                    """))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractValidationResponse> validateContract(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(
            summary = "검토 요청",
            description = """
                    `DRAFT`·`REVIEW_REJECTED` → `REVIEW_PENDING`.

                    **권한:** SELLER

                    한 트랜잭션이 하는 일: 상태 판정 → 스냅샷 정가 갱신 → 하드 전량 재검증 → 경고 판정·대조 →
                    **계약번호 부여** → 조항 버전 고정 → 상태 전이 → 이력 append → 어드민 통지.

                    - 하드 위반이 있으면 400이며 바디에 `hardViolations[]`가 함께 실린다.
                    - `acknowledgedWarnings`가 서버 판정 경고 집합과 **다르면** 409(`CONTRACT_WARNING_MISMATCH`)다.
                      FE가 보낸 목록을 그대로 믿지 않는다 — 모달을 본 뒤 다른 탭에서 값을 고쳤을 수 있다.
                    - 이 요청 이후 편집이 잠긴다. 되돌리려면 `/review-request/cancel`(요청 취소)을 쓴다.
                    - **계약서 생성본(제출본 PDF)**은 커밋 이후 서버가 백그라운드에서 만든다(10초 안팎).
                      그래서 이 응답의 `documents`에는 `GENERATED_DRAFT`가 **아직 없다** — 상세를 다시 조회하면 실린다.
                      생성이 실패해도 요청은 성공한다 — 실패 원인은 입력이 아니라 인프라다.
                      그 경우 생성본은 운영자가 처음 내려받을 때 만들어진다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "검토 대기로 변경된 계약 상세. 제출본 PDF는 비동기 생성",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "400", description = "하드 검증 실패 — hardViolations[] 포함",
                    content = @Content(examples = @ExampleObject(value = """
                            {"code":"CONTRACT_VALIDATION_FAILED",
                             "message":"계약 내용을 다시 확인해 주세요.",
                             "hardViolations":[
                               {"code":"H1","kind":"RULE","field":"items[0].groupBuyPrice",
                                "message":"공구가는 정가 이하여야 합니다."}]}"""))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 또는 현행 조항 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "편집 잠금 · 상태 경합 · 경고 확인 불일치",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> requestReview(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "validate 응답의 warnings[].code 전부를 보낸다. 경고가 없으면 본문 생략 또는 빈 배열 가능.",
                    required = false,
                    content = @Content(schema = @Schema(implementation = ContractReviewRequestRequest.class),
                            examples = {
                                    @ExampleObject(name = "경고 확인", value = "{\"acknowledgedWarnings\":[\"W2\",\"W3\"]}"),
                                    @ExampleObject(name = "경고 없음", value = "{\"acknowledgedWarnings\":[]}")
                            }))
            @RequestBody(required = false) ContractReviewRequestRequest request);

    @Operation(
            summary = "검토 요청 취소",
            description = """
                    `REVIEW_PENDING` → `DRAFT`.

                    **권한:** SELLER · **허용 상태:** `REVIEW_PENDING` **만**

                    **종결이 아니다.** 사유를 받지 않고 상대에게 통지하지 않는다 — 상대에게는 아직 아무것도 가지 않았다.
                    어드민에는 통지한다(이미 검토를 시작했을 수 있다).

                    브랜드에게 **계약 취소(종결)는 없다** — 발송 전의 되돌림은 이 API뿐이고,
                    서명 요청이 나간 뒤의 취소는 운영자만 한다(어드민 `/cancel`). 서명 요청이 나간 뒤로는 이 API가 409다.

                    계약번호는 반납하지 않는다 — 이미 어드민 큐·통지에 나간 번호를 재사용하면
                    같은 번호가 서로 다른 계약을 가리키게 된다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "작성중으로 돌아간 계약 상세",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "검토 대기 상태가 아님 (`CONTRACT_STATUS_CONFLICT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> cancelReviewRequest(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(
            summary = "서명 안내 다시 받기",
            description = """
                    내 **운영팀 채널에 요청 카드가 자동 등록**된다(연결·소통의 SHOWROOMZ 운영팀 스레드). **상태는 변하지 않는다.**

                    **권한:** SELLER · **허용 상태:** `SIGNING`

                    요청은 발송이 아니다 — 실제 재발송은 어드민이 모두싸인에서 하고, 끝나면 같은 채널로 안내 메시지가 온다.

                    횟수 제한은 정책 미정(§28-8 D #7)이라 만들지 않되 연타는 막는다 —
                    **내가 낸** 미처리 요청이 이미 있으면 새 카드 대신 그 요청을 `alreadyRequested: true`로 돌려준다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "요청 접수 또는 기존 미처리 요청 반환",
                    content = @Content(schema = @Schema(implementation = ContractResendRequestResponse.class))),
            @ApiResponse(responseCode = "409", description = "서명 진행중이 아님",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractResendRequestResponse> requestResend(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(
            summary = "고정 지급비 지급 완료 기록",
            description = """
                    브랜드가 인플루언서에게 직접 지급한 사실을 기록한다(B5a). **상태는 변하지 않는다.**

                    **권한:** SELLER · **허용 조건:** `CONCLUDED` + 고정 지급비 > 0 + 아직 미기록

                    되돌리는 API를 만들지 않는다 — 시안에 취소 버튼이 없고 정정 경로가 미결이다(설계서 미결 #4).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "지급 완료 시각이 반영된 계약 상세",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "체결완료가 아니거나 이미 기록됨 (`CONTRACT_STATUS_CONFLICT` · `CONTRACT_FIXED_FEE_ALREADY_PAID`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> recordFixedFeePayment(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(
            summary = "이 조건으로 새 계약 작성 (재작성)",
            description = """
                    같은 조건의 **새 초안**을 만든다(§26-5). 복사가 아니라 새 행 생성이라
                    원 계약은 그대로 종결 상태로 남는다.

                    **권한:** SELLER · **허용 상태:** `CONCLUDED`·`DECLINED`·`EXPIRED`·`CANCELED`

                    | 구분 | 처리 |
                    |---|---|
                    | 복사 | 계약 상대 · 공구명 · 상품 항목 4열 · 고정 지급비 · 콘텐츠 의무 · 비고 |
                    | 비운다 | 공구 시작·종료 일시 · 게시 완료 기한 |
                    | 다시 받는다 | 고정 지급비 고지 확인 |
                    | 승계 안 함 | 서명 이력 · 기한 · 계약번호 · 상태 · 경고 · 문서 |

                    응답에 **복사 직후 재검증 결과**가 함께 실린다 — 상품이 미진열로 바뀌었거나 정가가 내려갔을 수 있다.
                    이때 스냅샷을 현재 상품 값으로 갱신하고 위반을 알린다. 옛 정가를 들고 있으면 H1이 통과해버린다.

                    진행 중 계약의 복제는 409다 — 같은 조건의 계약 2건이 동시에 검토 큐에 올라가는 상황을
                    기획이 다룬 적 없다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "새 초안 ID, 출처 ID, 복사 직후 검증 결과",
                    content = @Content(schema = @Schema(implementation = ContractDuplicateResponse.class),
                            examples = @ExampleObject(value = """
                                    {"contractId":131,"sourceContractId":128,
                                     "validation":{"canSubmit":false,
                                       "hardViolations":[{"code":"H1","kind":"RULE",
                                         "field":"items[0].groupBuyPrice",
                                         "message":"공구가는 정가 이하여야 합니다."}],"warnings":[]}}
                                    """))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약 (`CONTRACT_NOT_OWNED_BY_SELLER`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 (`CONTRACT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "복제할 수 없는 상태 (`CONTRACT_NOT_DUPLICABLE`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDuplicateResponse> duplicateContract(
            @Parameter(description = "복사할 원본 계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(summary = "해지 요청(B5 · C9)", description = """
            1021 결정 노트 기-05 【잠정】 — 계약 성립 뒤(공구 생성 대기 · 체결완료) **공구가 오픈되기 전**에만 해지를 요청합니다.

            - 요청만으로 계약은 바뀌지 않습니다(체결완료 유지). 운영자가 상대 의사를 운영팀 채널에서 확인해 해지 처리하면 종결됩니다
            - 인플루언서 운영팀 채널에 「계약 해지 동의 확인」 카드가 붙습니다(메모가 그대로 보입니다)
            - 공구가 오픈되면 요청은 닫힙니다 — 그 뒤는 공구 관리의 중단 요청입니다
            - 사유는 공구 중단 요청과 같은 4종 · ETC 면 memo 필수
            - 계정 이용 정지 중에도 요청할 수 있습니다""")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "요청 완료 — 상세(terminationRequest.status = PENDING)",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "400", description = "ETC 메모 누락(GROUP_BUY_REASON_MEMO_REQUIRED)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "해지 불가 구간(CONTRACT_TERMINATION_NOT_ALLOWED) · 이미 요청 중(CONTRACT_TERMINATION_ALREADY_PENDING) · "
                    + "공구 변경 요청 검토 중(GROUP_BUY_REQUEST_ALREADY_PENDING)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> requestTermination(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Valid @RequestBody ContractTerminationRequestRequest request);

    @Operation(summary = "해지 요청 철회", description = "[기획 제외 · 2026-12-03 Y-8] Swagger 숨김. 보낸 해지 요청은 취소할 수 없다 — 항상 409 "
            + "`CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED`.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "409", description = "해지 요청 취소 불가(CONTRACT_TERMINATION_WITHDRAW_NOT_ALLOWED)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> withdrawTermination(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId);

    @Operation(summary = "초안 승인 기록 추가", description = """
            1021 결정 노트 기-30 — 인플루언서 콘텐츠 초안을 브랜드가 승인한 사실을 기록합니다(체결완료 상세의 「초안 승인 기록」 카드).
            기록 전용입니다 — 계약 · 공구 상태를 바꾸지 않습니다. 계약 성립(양측 서명 완료) 이후에만.

            **사전 검수 회신(B-13 · 계약서 제8조)** — `submissionId` 를 넣으면 그 초안 제출(`draftSubmissions[]`)이 「승인」으로 닫힙니다.
            제출(= 수령) + 3영업일 안에 승인 · 수정 요청이 없으면 시스템이 **승인 간주**를 기록합니다(`sourceLabel` 「초안 수령 후 3영업일 무회신 · 승인 간주」).
            이미 회신했거나 승인 간주된 제출이면 409.""")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "기록 완료 — 상세(draftApprovals)",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "409", description = "계약 성립 전(CONTRACT_STATUS_CONFLICT)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> recordDraftApproval(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Valid @RequestBody ContractDraftApprovalRequest request);

    @Operation(summary = "사전 검수 초안 수정 요청(B-13)", description = """
            인플루언서가 제출한 초안(`draftSubmissions[]`)에 수정을 요청합니다 — 회신 기한(수령 + 3영업일) 안에 보내면 승인 간주되지 않습니다.
            인플루언서에게 알림이 가고, 고친 초안은 새 제출로 다시 들어옵니다. 회신 대기가 아니면 409.""")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "수정 요청 — 상세(draftSubmissions)",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "400", description = "내용 누락(INVALID_INPUT)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "이 계약의 제출이 아님(CONTRACT_NOT_FOUND)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "이미 회신 · 승인 간주(CONTRACT_STATUS_CONFLICT)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> requestDraftRevision(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Parameter(description = "초안 제출 ID", example = "5") @PathVariable Long submissionId,
            @Valid @RequestBody showroomz.api.seller.contract.dto.ContractDraftRevisionRequest request);

    @Operation(summary = "초안 승인 기록 삭제", description = "잘못 적은 기록을 지웁니다(행은 남습니다). **파트너센터 화면에서는 쓰지 않습니다** — 시안에 삭제 버튼이 없습니다.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "삭제 완료 — 상세(draftApprovals)",
                    content = @Content(schema = @Schema(implementation = ContractDetailResponse.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "다른 브랜드의 계약(CONTRACT_NOT_OWNED_BY_SELLER) · SELLER · CREATOR 가 아님(FORBIDDEN)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "계약 없음 · 이 계약의 기록이 아니거나 이미 삭제됨(CONTRACT_NOT_FOUND) · "
                    + "판매자 · 브랜드 없음(SELLER_NOT_FOUND · MARKET_NOT_FOUND)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<ContractDetailResponse> deleteDraftApproval(
            @Parameter(description = "계약 ID", example = "128") @PathVariable Long contractId,
            @Parameter(description = "기록 ID", example = "3") @PathVariable Long approvalId);
}
