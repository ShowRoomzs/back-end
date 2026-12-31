package showroomz.api.admin.transaction.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.admin.transaction.dto.AdminTransactionDto;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimSort;
import showroomz.domain.order.type.ClaimTab;
import showroomz.domain.order.type.ClaimType;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.time.LocalDate;
import java.util.Set;

import static showroomz.api.admin.transaction.docs.AdminTransactionDocsExamples.*;

@Tag(name = "Admin - Claim", description = "관리자 반품·교환 관리 API")
public interface AdminClaimControllerDocs {

    @Operation(summary = "반품·교환 목록 (06b A1)", description = """
            전 브랜드 반품·교환을 클레임(항목) 단위로 봅니다. 행의 `claim`은 파트너 11 목록 행(`SellerClaimListItem`)과 **같은 값**이고,
            어드민 전용 열이 바깥에 붙습니다.

            **권한:** ADMIN

            **탭 `tab`** — 없으면 `ALL`. 탭 숫자는 `GET /v1/admin/claims/summary`.

            | 값 | 화면 | 클레임 상태 |
            |---|---|---|
            | `ALL` | 전체 | 결제 대기(접수 전) 제외 전부 |
            | `COLLECT_WAIT` | 회수 대기 | `REQUESTED` |
            | `COLLECTING` | 회수 중 | `COLLECTING` |
            | `INSPECTION` | 입고·검수 | `ARRIVED` · `RECEIVED` |
            | `RESHIP` | 재발송 대기 | `RESHIP_READY` |
            | `REJECT_HOLD` | 반려 보류 | `REJECT_HOLD` |
            | `DONE` | 완료 | `REFUND_PENDING` · `RESHIPPING` · `COMPLETED` |

            **조건** — 파트너 목록과 같은 조건에 어드민 전용 조건을 더합니다. 모두 AND.
            - `types` — 유형(반품 · 교환)은 탭이 아니라 이 값으로 거릅니다. 여러 개: `types=RETURN&types=EXCHANGE`(없으면 둘 다)
            - `reason` — 사유 코드 · `from` · `to` — **신청일** 기준(양 끝 포함)
            - `keyword` — 파트너 목록과 같은 검색(접수번호 · 주문번호 · 상품명 등)
            - `marketId` — 그 브랜드만 · `marketName` — 브랜드명 부분 일치 · `consumerName` — 소비자명 부분 일치 *(어드민 전용)*
            - `sort` — `DUE_ASC`(기한 가까운 순) · `REQUESTED_DESC`(신청 최신순) · `REQUESTED_ASC`(신청 오래된순) · `ELAPSED_ASC`(현재 단계 경과 오래된순).
              없으면 진행 중인 단계는 `DUE_ASC`(기한이 지난 것이 맨 위 · 기한 없는 것이 맨 아래), 전체 · 완료는 최신순 *(어드민 전용)*
            - **신청일은 전체 · 완료에만 걸립니다**(68 계획 · AH-28 ④). 진행 중인 단계는 `from` · `to` 를 보내도 무시하고 모두 내려갑니다
            - `q` — 한 칸 검색: 접수번호 · 주문번호 · 소비자 이름 · 연락처 뒤 4자리 · 회수와 재발송 송장번호(숫자 4자리부터). **값이 있으면 탭 · 기간 · 다른 조건을
              모두 무시**하고, 두 글자보다 짧으면 0건입니다 *(어드민 전용)*
            - `userId` — 주문한 소비자만(주문 목록 `userId`와 같은 축) *(어드민 전용)*. **`from` · `to`를 둘 다 비우면 기본 1개월을 걸지 않고 전체 기간**입니다
            - `openOnly` — `true`면 진행 중만(종결 `COMPLETED` 제외 · 기본 `false`) *(어드민 전용)*. 소비자 상세 「반품·교환」 칩은
              `tab=ALL&openOnly=true&userId=`로 들어오고, 그 `pageInfo.totalResults`가 칩 건수와 같습니다(`pendingChips[].links[].query` 그대로)

            **정렬 고정** — 전체 탭은 **검수 지연(입고 · 기한 경과)을 맨 위에 고정**합니다(페이지를 넘어서도).

            **페이징** — `page`(1부터) · `size`(기본 20 · **1~100**, 벗어나면 400)

            **어드민 전용 열**

            | 필드 | 내용 |
            |---|---|
            | `brandName` | 브랜드명(하위주문 스냅샷) |
            | `feeBearer` · `feeBearerLabel` | 귀책 — `SELLER` 「브랜드 귀책」 · `CONSUMER` 「소비자 귀책」. **항목 단위**라 일부 반려에서 갈린다 |
            | `faultChangedToSeller` | 검수에서 브랜드 귀책으로 인정됐다 |
            | `disputeOpen` · `disputedAt` | 보조줄 「소비자 이의 접수」 — 앱 「이의 제기」 1:1 문의가 **판정 전**(반려 보류 · 재발송 대기 · 사유 번복). `disputedAt`은 가장 최근 이의 시각(이의가 없었으면 null) |
            | `stageDueAt` · `stageOverdue` | 그 단계의 기한과 지났는지. 회수 중 · 완료 · 이의로 멈춘 건은 null |
            | `feePaid` | 재발송비를 냈는가. 기한이 지나면 어떻게 되는지는 `claim.stage` · `claim.type` 과 이 값으로 정한다 |
            | `lastMemo` | 마지막 운영자 메모 |

            회수 송장의 마지막 기록은 `claim.collection.lastTrackingLabel` · `lastTrackingAt`, 재발송비 상태는 `claim.reshipFee` 입니다.
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "클레임 목록과 페이지 정보",
                    content = @Content(schema = @Schema(implementation = PageResponse.class), examples = @ExampleObject(
                            name = "전체 탭", summary = "CLM-3021 검수 지연(상단 고정 · 브랜드 귀책) / CLM-3008 반려 보류 · 소비자 이의 접수",
                            value = CLAIM_LIST))),
            @ApiResponse(responseCode = "400", description = "페이지 크기 1~100 밖 · 없는 enum 값 · 날짜 형식 오류 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "페이지 크기", value = ERR_PAGE_SIZE),
                            @ExampleObject(name = "enum · 날짜 형식", value = ERR_INVALID_INPUT)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<PageResponse<AdminTransactionDto.ClaimListItem>> getClaims(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "브랜드(마켓) ID — 그 브랜드만", example = "17") Long marketId,
            @Parameter(description = "탭 — ALL(기본) · COLLECT_WAIT · COLLECTING · INSPECTION · RESHIP · REJECT_HOLD · DONE", example = "ALL")
            ClaimTab tab,
            @Parameter(description = "유형 — RETURN · EXCHANGE 중 여러 개(반복 파라미터). 없으면 둘 다",
                    array = @ArraySchema(schema = @Schema(implementation = ClaimType.class)), example = "RETURN")
            Set<ClaimType> types,
            @Parameter(description = "사유 — CHANGE_OF_MIND · ORDER_MISTAKE · SIZE_MISMATCH · DAMAGED_OR_DEFECTIVE · WRONG_OR_LATE_DELIVERY · OTHER",
                    example = "DAMAGED_OR_DEFECTIVE") ClaimReason reason,
            @Parameter(description = "신청일 시작(포함) — yyyy-MM-dd", example = "2026-09-01") LocalDate from,
            @Parameter(description = "신청일 끝(포함) — yyyy-MM-dd", example = "2026-10-10") LocalDate to,
            @Parameter(description = "검색어 — 파트너 목록과 같은 검색", example = "CLM-3021") String keyword,
            @Parameter(description = "[어드민] 브랜드명 부분 일치", example = "데일리") String marketName,
            @Parameter(description = "[어드민] 소비자명 부분 일치", example = "김민지") String consumerName,
            @Parameter(description = "[어드민] 정렬 — DUE_ASC · REQUESTED_DESC · REQUESTED_ASC · ELAPSED_ASC. 없으면 탭 기본 정렬", example = "DUE_ASC") ClaimSort sort,
            @Parameter(description = "[어드민] 주문한 소비자 ID — 소비자 상세에서 넘어온 진입. from · to 를 둘 다 비우면 기간 조건 없음", example = "88231")
            Long userId,
            @Parameter(description = "[어드민] 진행 중만(종결 COMPLETED 제외) — 기본 false", example = "true") boolean openOnly,
            @Parameter(description = "[어드민] 한 칸 검색 — 있으면 탭 · 기간 · 다른 조건을 모두 무시하고 전체에서 찾는다", example = "CLM-3021") String q,
            PagingRequest pagingRequest);

    @Operation(summary = "반품·교환 「처리할 일」(68 계획 · AH-28 ①)", description = """
            운영자만 할 수 있는 일입니다. 기본은 **기한 가까운 순**이고 정렬과 개수만 고를 수 있습니다.

            **권한:** ADMIN

            | `kind` | 들어오는 때 | 기한 |
            |---|---|---|
            | `REJECT_DISPUTE` 반려 이의 | 소비자가 반려에 이의를 냈고 판정 전 | 이의를 낸 날 + 3영업일 |
            | `FREIGHT_DISPUTE` 배송비 이의 | 사유 번복에 이의를 냈고 판정 전 | 이의를 낸 날 + 3영업일 |
            | `EXCHANGE_UNANSWERED` 교환 검수 무응답 | 검수 기한이 지났고 자동 알림 3회에 답이 없다(교환만) | 검수 기한(이미 지남) |
            | `WITHDRAWN_INSPECTION` 탈퇴 브랜드 검수 | 탈퇴한 브랜드로 상품이 돌아왔다 | 돌려받은 날 + 2영업일 |

            전체 건수 = 요약의 `todoCount` = 왼쪽 메뉴 「반품·교환」 숫자 = 홈의 반품·교환 할 일 건수입니다. 한 건은 한 줄로만 나옵니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공 — 없으면 빈 목록")
    ResponseEntity<PageResponse<AdminTransactionDto.ClaimTodo>> getTodos(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "정렬 — 없으면 기한 가까운 순 · REQUESTED_DESC 최근 신청한 순 · REQUESTED_ASC 오래된 순", example = "REQUESTED_DESC")
            ClaimSort sort,
            PagingRequest pagingRequest);

    @Operation(summary = "반품·교환 요약", description = """
            파트너 11 과 같은 KPI · 탭 · 유형 건수에 어드민 「반려 이의 N건」을 더합니다. 전 브랜드 기준이고, `marketId`를 주면 그 브랜드만 셉니다.

            **권한:** ADMIN

            `tabCounts` 는 유형 · 브랜드 · 사유 조건을 반영합니다. **진행 중인 단계는 신청일과 상관없이 모두**, 완료 · 전체는 고른 신청일(비우면 최근 1개월) 안에서
            셉니다(68 계획 · AH-28 ④). 나머지 값은 조건 · 기간과 무관합니다. 결제 대기(접수 전) 건은 어디에도 세지 않습니다.

            | 필드 | 내용 |
            |---|---|
            | `kpi.collectWait` | 회수 대기 |
            | `kpi.inspection` | 입고·검수 — 입고 확인 전 + 검수 대기 |
            | `kpi.reship` | 재발송 대기 |
            | `kpi.overdue` | 기한 초과 — 회수 대기 방치 + 검수 기한 경과. 0 이면 경고 톤을 뺀다 |
            | `tabCounts` | 탭 7종 — `ALL` · `DONE` 은 신청일 안의 건수라 진행 중인 단계의 합보다 작을 수 있다 |
            | `todoCount` | 처리할 일 건수 — 왼쪽 메뉴 숫자 |
            | `typeCounts` | `RETURN` · `EXCHANGE` |
            | `disputeCount` | **이의 미처리** — 판정 전 이의(단계와 상관없음 · AH-26). 인용하면 반려 보류를 벗어나고, 기각(문의 답변)하면 빠진다. 메뉴 숫자는 `todoCount` 를 쓴다 |
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "KPI · 탭 · 유형 건수 · 반려 이의 건수",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.ClaimSummary.class),
                            examples = @ExampleObject(value = CLAIM_SUMMARY))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<AdminTransactionDto.ClaimSummary> getSummary(
            @Parameter(description = "브랜드(마켓) ID — 없으면 전 브랜드", example = "17") Long marketId,
            @Parameter(description = "유형 — 목록과 같은 값", example = "RETURN") Set<ClaimType> types,
            @Parameter(description = "사유 — 목록과 같은 값", example = "DAMAGED_OR_DEFECTIVE") ClaimReason reason,
            @Parameter(description = "신청일 시작(포함) — 완료 · 전체 숫자에만", example = "2026-09-01") LocalDate from,
            @Parameter(description = "신청일 끝(포함) — 완료 · 전체 숫자에만", example = "2026-10-10") LocalDate to);

    @Operation(summary = "반품·교환 상세 (06b B1)", description = """
            클레임 상세 모달입니다. `claim`은 파트너 상세(`SellerClaimDetailResponse`)와 같은 값이고(반려 6항목 · 구매확정 타이머 「정지 · 남은 N일」 ·
            운영자 개설 표시 포함), 바깥에 브랜드 · 귀책과 **운영자 조치 판단값**이 붙습니다. 소비자 연락처는 마스킹돼 있습니다.

            **권한:** ADMIN

            **운영자 조치 — 둘 중 하나만 참일 수 있습니다**

            | 판단값 | 버튼 | 조건 | 금액 |
            |---|---|---|---|
            | `canAcceptDispute` | B2 이의 인용 | 반려(반품 · 교환)는 원래 상품을 보내기 전 · 사유 번복은 이의가 걸려 있을 때(배송비만 환불 · AH-4) | `disputeRefundAmount` |
            | `canRefundUnanswered` | 검수 무응답 환불 | 검수 대기 ∧ 기한 경과 ∧ 검수 기한 자동 알림 3회 | `unansweredRefundAmount` |

            - 금액은 **서버 계산 · 수정 불가**입니다. FE 는 비활성 입력으로 보이고, 조치 API 는 금액을 받지 않습니다. 조치를 할 수 없으면 금액은 null
            - `disputeRefundAmount` = 단가 × 수량 + 통과분 환불에서 차감했던 반려 재발송비(환원)
            - `unansweredRefundAmount` = 단가 × 수량(차감 없음)

            **레일 정보**
            - `dispute` — ④ 소비자 이의. 앱 「이의 제기」로 걸린 **가장 최근** 1:1 문의의 원문 · 사진 · 접수 시각 · 답변 여부. 이의가 없었으면 null.
              기각은 버튼이 아니라 **그 문의의 답변**입니다(`inquiryId`로 1:1 문의 상세)
            - `inspectNotice` — B1 「자동 알림 N회」. 검수 기한 경과 자동 알림 횟수 · 마지막 시각(영업일 10시 · 15시 중 하루 1회). 06d `noticeCount`와 같은 값
            - `inspectOverdueBusinessDays` — 「검수 기한 N영업일 초과」. 검수 대기이고 기한이 지났을 때만, 아니면 null
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "클레임 상세",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.ClaimDetail.class), examples = {
                            @ExampleObject(name = "반려 이의 접수 · 인용 가능", summary = "canAcceptDispute · 인용액 24,600원 · dispute 블록", value = CLAIM_DETAIL_DISPUTE),
                            @ExampleObject(name = "검수 무응답 · 환불 가능", summary = "기한 3영업일 초과 · 알림 3회 → canRefundUnanswered", value = CLAIM_DETAIL_UNANSWERED)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "없는 클레임 (`CLAIM_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_CLAIM_NOT_FOUND)))
    })
    ResponseEntity<AdminTransactionDto.ClaimDetail> getClaim(
            @Parameter(description = "클레임 ID", example = "3008", required = true) Long claimId);

    @Operation(summary = "검수 무응답 · 운영자 사유 환불 편입", description = """
            브랜드가 입고 뒤 검수를 끝내 하지 않아 **검수 기한 자동 알림이 대행 조건 횟수(기본 3회)에 닿은** 건의 출구입니다.
            운영자는 검수를 대신하지 않습니다 — 대신 소비자에게 돈을 돌려줍니다.

            **권한:** ADMIN

            **조건** — 상세 `canRefundUnanswered = true`(검수 대기 ∧ 기한 경과 ∧ 알림 3회). 06d 검수 지연 행의 「운영자 환불 가능」과 같은 판정입니다.

            **효과**(한 트랜잭션)
            - 클레임을 **환불로 종결** · 상품은 브랜드 창고에 있으므로 반품 수량에 반영
            - 환불액 = **서버 계산**(단가 × 수량 · 차감 없음). 요청에 금액이 없습니다
            - 교환이면 잡아 둔 새 옵션 재고를 되돌립니다
            - 귀책은 바꾸지 않습니다
            - 운영자 사유 환불(`reason = INSPECTION_UNANSWERED`)로 **편입** — 06c 집행 대기에 나타나고, 돈은 그 화면의 [집행]에서 나갑니다
            - **편입 철회 불가** — 클레임을 이미 종결했기 때문입니다(06c `voidable = false`)
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "편입 — 환불 큐 id · 환불번호 · 서버 계산 금액",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.DisputeAcceptResponse.class),
                            examples = @ExampleObject(value = CLAIM_REFUND_RESPONSE))),
            @ApiResponse(responseCode = "400", description = "근거(`detail`) 누락 · 공백 · 500자 초과 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_NOT_BLANK))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "없는 클레임 (`CLAIM_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_CLAIM_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "검수 대기가 아니거나 알림 횟수 미달 · 그 사이 상태 변경 (`CLAIM_STATE_CHANGED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "조건 미충족", value = ERR_UNANSWERED_NOT_REFUNDABLE),
                            @ExampleObject(name = "동시 변경", value = ERR_CLAIM_STATE_CHANGED)
                    }))
    })
    ResponseEntity<AdminTransactionDto.DisputeAcceptResponse> refundUnanswered(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3021", required = true) Long claimId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, description = "근거 — 이력 · 환불 관리에 남는다",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.ClaimRefundRequest.class),
                            examples = @ExampleObject(value = REQ_CLAIM_REFUND)))
            AdminTransactionDto.ClaimRefundRequest request);

    @Operation(summary = "B2 반려 이의 인용", description = """
            검수 반려에 대한 소비자 이의(앱 「이의 제기」 1:1 문의)를 **받아들입니다**. 반려를 환불로 뒤집는 운영자 조치입니다.

            **권한:** ADMIN

            **조건** — 상세 `canAcceptDispute = true`: 반려됨 ∧ 아직 반송 전(반려 보류 · 재발송 대기), 또는 **사유 번복** ∧ 이의가 걸림 — 뺀 배송비만 돌려주고 책임을 브랜드로 바꾼다(교환이면 결제 요청 취소 · 이미 냈으면 결제 취소라 `refundTaskId` 가 null). 재발송 송장이 나간 뒤 · 종결 뒤는 409.
            교환 반려 이의는 기획 확정 전이라 받지 않습니다. 이의 문의가 없어도(전화 등) 운영자 판단으로 인용할 수 있습니다.

            **효과**(한 번에)
            1. 반려를 **환불로 닫습니다**(재발송 없음) · 귀책을 브랜드로 돌립니다(`faultChangedToSeller = true`) · 반품 수량에 반영합니다
            2. 환불액 = **서버 계산** — 단가 × 수량 + 통과분 환불에서 차감했던 재발송비(환원). 요청에 금액이 없습니다(상세 `disputeRefundAmount`)
            3. 반려 재발송비 청구 — 같은 박스에 재발송 대상 반려가 **이 건뿐**이면:

               | 청구 상태 | 처리 |
               |---|---|
               | 결제 대기 | 요청 소멸 |
               | 결제됨 | **결제 자동 취소**(인용 커밋 뒤 포트원 취소 · 실패하면 정리 배치가 재시도) |
               | 환불액에서 차감됨 | 소멸하고 환불액에 가산 |

               같은 박스에 다른 반려가 남아 있으면 그 건의 청구라 건드리지 않습니다.
            4. 운영자 사유 환불(`reason = DISPUTE_ACCEPTED`)로 **편입** — 돈은 06c 재확인 다이얼로그에서만 나갑니다
            5. **편입 철회 불가** — 위 정리가 되돌릴 수 없어서입니다(06c `voidable = false`)

            **기각**은 버튼이 아니라 이의 문의의 **답변**입니다 — 반려는 그대로 유지되고 `disputeOpen`이 꺼집니다.
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "인용 — 편입된 환불 큐 id · 환불번호 · 서버 계산 금액",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.DisputeAcceptResponse.class),
                            examples = @ExampleObject(summary = "단가 × 수량 24,600 · 결제 대기였던 반려 재발송비 3,000 은 소멸", value = DISPUTE_ACCEPT_RESPONSE))),
            @ApiResponse(responseCode = "400", description = "근거(`detail`) 누락 · 공백 · 500자 초과 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_NOT_BLANK))),
            @ApiResponse(responseCode = "401", description = "인증 실패", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "없는 클레임 (`CLAIM_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_CLAIM_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "반려된 반품이 아님 · 이미 반송 중 · 종결 · 그 사이 상태 변경 (`CLAIM_STATE_CHANGED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "조건 미충족", value = ERR_DISPUTE_NOT_ACCEPTABLE),
                            @ExampleObject(name = "동시 변경", value = ERR_CLAIM_STATE_CHANGED)
                    }))
    })
    ResponseEntity<AdminTransactionDto.DisputeAcceptResponse> acceptDispute(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3008", required = true) Long claimId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, description = "인용 근거 — 이력 · 환불 관리에 남는다",
                    content = @Content(schema = @Schema(implementation = AdminTransactionDto.DisputeAcceptRequest.class),
                            examples = @ExampleObject(value = REQ_DISPUTE_ACCEPT)))
            AdminTransactionDto.DisputeAcceptRequest request);

    @Operation(summary = "탈퇴 브랜드 검수 통과(68 계획 · AH-8)", description = """
            **탈퇴한 브랜드의 건만** 운영자가 검수를 통과시킨다. 효과는 파트너센터 「검수 통과」와 같다(반품 환불 · 교환 새 상품 대기).
            `faultToSeller=true` 면 브랜드 귀책 인정(운임 환급). 이력은 운영자 이름으로 남는다. 정산 뒤 환불은 브랜드 반환 청구로 잡힌다.

            **권한:** ADMIN
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "판정 — 상세를 돌려준다"),
            @ApiResponse(responseCode = "409", description = "CLAIM_STATE_CHANGED — 탈퇴 브랜드가 아니거나 검수 대기가 아님")
    })
    ResponseEntity<AdminTransactionDto.ClaimDetail> passForWithdrawnBrand(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3008", required = true) Long claimId,
            @Parameter(description = "브랜드 귀책 인정", example = "false") boolean faultToSeller);

    @Operation(summary = "탈퇴 브랜드 검수 반려(68 계획 · AH-8)", description = """
            **탈퇴한 브랜드의 건만.** 본문은 파트너센터 `POST /v1/seller/claims/{id}/inspection/reject` 와 같다(사유 · 설명 · 반려 수량 ·
            소비자 안내 · 증빙 사진). 이력은 운영자 이름으로 남는다.

            **권한:** ADMIN
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "판정 — 상세를 돌려준다"),
            @ApiResponse(responseCode = "400", description = "입력 오류 — 파트너센터 반려와 같다"),
            @ApiResponse(responseCode = "409", description = "CLAIM_STATE_CHANGED — 탈퇴 브랜드가 아니거나 검수 대기가 아님")
    })
    ResponseEntity<AdminTransactionDto.ClaimDetail> rejectForWithdrawnBrand(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3008", required = true) Long claimId,
            showroomz.api.seller.claim.dto.SellerClaimRejectRequest request);

    @Operation(
            summary = "반려 이의 — 반려 유지(68 계획 · AH-25)",
            description = """
                    판정 전 이의에 「반려 유지」 판정. 판정 사유(500자)를 연결된 1:1 문의의 **답변으로 그대로 등록**하고 답변 완료로 바꾼다 —
                    소비자에게는 답변 등록 알림이 간다. 이의로 멈췄던 결제 · 고지 · 보관 기한은 남은 날부터 다시 흐른다.

                    받아들이기(`dispute-acceptance`)도 이제 `detail` 을 그대로 답변으로 등록한다(정해진 결과 글을 보내지 않는다).
                    두 사람이 동시에 판정하면 먼저 한 것만 받고 나머지는 409 `CLAIM_DISPUTE_CLOSED`.
                    이의가 붙은 1:1 문의는 일반 답변 API 로 답할 수 없다(409 `INQUIRY_ANSWER_VIA_DISPUTE` · AJ-24).

                    **권한:** ADMIN
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "판정"),
            @ApiResponse(responseCode = "404", description = "CLAIM_NOT_FOUND"),
            @ApiResponse(responseCode = "409", description = "CLAIM_STATE_CHANGED — 이의 없음 · CLAIM_DISPUTE_CLOSED — 이미 판정됨")
    })
    ResponseEntity<AdminTransactionDto.DisputeKeepResponse> keepDispute(
            @Parameter(hidden = true) UserPrincipal principal,
            @Parameter(description = "클레임 ID", example = "3008", required = true) Long claimId,
            AdminTransactionDto.DisputeKeepRequest request);
}
