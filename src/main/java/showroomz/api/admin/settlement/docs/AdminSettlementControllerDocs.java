package showroomz.api.admin.settlement.docs;

import java.time.LocalDate;
import java.time.YearMonth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import showroomz.api.admin.settlement.dto.AdminSettlementBoardDto;
import showroomz.api.admin.settlement.dto.AdminSettlementDto;
import showroomz.api.admin.settlement.service.AdminSettlementTodoReader;
import showroomz.api.admin.settlement.type.AdminSettlementSort;
import showroomz.api.admin.settlement.type.AdminSettlementTab;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.app.auth.entity.UserPrincipal;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import static showroomz.api.admin.settlement.docs.AdminSettlementDocsExamples.*;

@Tag(name = "Admin - Settlement", description = "관리자 정산 관리 API")
public interface AdminSettlementControllerDocs {

    String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Operation(summary = "정산 목록 (07a)",
            description = """
                    탭별 정산 목록 · 합계 행 · 탭 툴바를 한 번에 내립니다. 탭 숫자 · GNB 배지는 `GET /v1/admin/settlements/summary`.

                    **권한:** ADMIN

                    **탭 `tab`** (기본 `ALL`) — **증빙 · 현금영수증 미제출 · 차감 탭은 행의 모양이 다릅니다**(`content` 원소 타입이 갈린다).

                    | 탭 | 행(`content[]`) | 정렬 | 툴바(`toolbar`) |
                    |---|---|---|---|
                    | `ALL` | 정산(`AdminSettlementListItem`) | `sort` — `SCHEDULE_DESC`(일정 최신순 · 기본) · `SALES_DESC`(확정 거래액순) | 없음 — 대신 합계 행 `footer` |
                    | `REVIEWING` | 정산 | 확인 마감 이른순(고정) | 없음 |
                    | `ADJUSTING` | 정산 | 합의 기한 이른순(고정) | `heldAmount`(보류 합계 = 확정 거래액 합) · `earliestDeadlineAt` |
                    | `PAYOUT_FAILED` | 정산 | 실패 경과 오래된순(고정) | `undeliveredAmount` · `failedPayeeLabel`(「인플루언서 2 · 브랜드 1」) · `elapsedDays`(최장) |
                    | `EVIDENCE` | 증빙 문서 1건(`AdminSettlementEvidenceItem`) — 정산 1건에 2건일 수 있다 | 기한 이른순(기한 없는 행은 뒤) | `count` · `operatorActionCount`(확인 대기 + 발행 대기) · `payoutBlockedCount` |
                    | `CASH_RECEIPT_OVERDUE` | 현금영수증 미제출 1건(`AdminSettlementCashReceiptOverdueItem`) | 오래 지난 순(제출 기한 이른순 · 고정) | `count` |
                    | `CLAWBACK` | 차감 번호 1건(`AdminSettlementClawbackItem`) — 측별 행을 한 줄로 | 발생일 최신순 | `count` · `unrecoverableCount` · `unrecoverableAmount` |

                    `toolbar` 는 **값이 있는 칸만** 내려갑니다(탭마다 칸이 다르다). 툴바가 없는 탭은 `toolbar = null`, 전체 탭이 아니면 `footer = null`.

                    **정산 행**
                    - **어드민은 지급 실패(`PAYOUT_FAILED`)를 접지 않습니다**(파트너 · 스튜디오는 지급 완료로 접는다).
                    - `scheduleAt` · `scheduleKind` — 「일정」 열. 상태별로 다음 날짜 하나:

                    | `scheduleKind` | 상태 | 값 |
                    |---|---|---|
                    | `REVIEW_DUE` | 정산 확인 중 | 확인 마감(23:59:59) |
                    | `AGREEMENT_DUE` | 조정 협의 | 합의 기한(23:59:59) |
                    | `PAYOUT_DUE` | 지급 예정 | 지급 예정일 00:00 |
                    | `PAID_AT` | 지급 완료 | 지급 완료 시각 |
                    | `FAILED_AT` | 지급 실패 | 가장 최근 실패 시각 |

                    **증빙 행** — 처리 끝(확인 · 발행 · 생성 완료)은 빠집니다. 비사업자 **주민번호 미등록**은 문서가 아니라 보류 사유지만
                    `type = RESIDENT_NUMBER_MISSING` · `documentId = null` · `status = WAITING_CREATOR` 가상 행으로 함께 내립니다.
                    `payoutImpact = BLOCKING` 이면 인플루언서 몫 지급을 막는 행입니다.

                    인플루언서 현금영수증(`CREATOR_CASH_RECEIPT`)의 `dueAt` 은 **제출 기한**이고, 지나도록 한 번도 올리지 않았으면 `submitOverdue = true` · `statusLabel` 「미제출」
                    입니다(`status` 는 `PENDING_INPUT` 그대로). 지급은 이미 끝났으므로 `payoutImpact = NONE` 입니다.

                    **현금영수증 미제출 행** — 간이과세(세금계산서 발급 불가) 인플루언서가 입금 다음 날부터 5일(주말 · 공휴일 포함) 안에 **한 번도 올리지 않은** 건입니다.
                    `overdueDays` 는 기한 다음 날이 1 입니다. 늦게라도 올리면 빠지고, 반려된 건은 기한이 지나도 들어오지 않습니다(증빙 탭에 「반려」로 보인다).

                    **차감 행** — 측별 상태(`brandStatus` · `creatorStatus`)는 `PENDING`(차감 예정 · 이월 중 포함) · `APPLIED`(차감 반영) · `UNRECOVERABLE`(미회수).
                    `appliedSettlementNumber` 는 마지막으로 반영된 정산입니다.

                    **검색 `keyword`**
                    - 정산 탭 · 현금영수증 미제출 탭 — `STL-`로 시작하면 정산번호 **전방 일치**(대소문자 무시), 아니면 공구명 · 브랜드명 · 쇼룸명 부분 일치
                    - 차감 탭 — `CLW-` 번호 · 원 정산번호 · 주문번호 · 브랜드명 · 쇼룸명 부분 일치
                    - 증빙 탭은 검색을 받지 않습니다

                    **합계 행 `footer`(ALL 탭)** — 지급 예정 · 지급 완료 · 지급 실패만 합산합니다. 정산 확인 중 · 조정 협의는 금액이 확정 전이라 뺍니다.
                    검색어가 있으면 같은 조건으로 합산합니다(페이지와 무관하게 조건 전체).

                    기간 필터는 없습니다(07a 「기간 프리셋 삭제」). 페이징 `page`(1부터) · `size`(기본 20 · **1~100**, 벗어나면 400).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "목록 · 페이지 정보 · 합계 행 · 툴바",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.ListResponse.class), examples = {
                            @ExampleObject(name = "전체", summary = "tab=ALL&size=5 — 일정 최신순 · 합계 행", value = LIST_ALL),
                            @ExampleObject(name = "조정 협의", summary = "tab=ADJUSTING — 보류 합계 · 가장 이른 합의 기한", value = LIST_ADJUSTING),
                            @ExampleObject(name = "지급 실패", summary = "tab=PAYOUT_FAILED — 미지급 합계 · 실패 수취자 · 경과일", value = LIST_PAYOUT_FAILED),
                            @ExampleObject(name = "증빙", summary = "tab=EVIDENCE — 문서 1건 = 1행 · 주민번호 미등록 가상 행", value = LIST_EVIDENCE),
                            @ExampleObject(name = "현금영수증 미제출", summary = "tab=CASH_RECEIPT_OVERDUE — 10.19 기한을 하루 넘긴 건", value = LIST_CASH_RECEIPT_OVERDUE),
                            @ExampleObject(name = "차감", summary = "tab=CLAWBACK — 차감 번호 1건 = 1행 · 인플루언서 측 미회수", value = LIST_CLAWBACK)
                    })),
            @ApiResponse(responseCode = "400", description = "없는 tab · sort 값 · size 1~100 밖 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "페이지 크기", value = ERR_PAGE_SIZE),
                            @ExampleObject(name = "enum", value = ERR_INVALID_INPUT)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    AdminSettlementDto.ListResponse<?> list(
            @Parameter(description = "탭 — ALL(기본) · REVIEWING · ADJUSTING · PAYOUT_FAILED · EVIDENCE · CASH_RECEIPT_OVERDUE · CLAWBACK", example = "ALL")
            AdminSettlementTab tab,
            @Parameter(description = "STL- 정산번호 전방 일치 · 공구명 · 브랜드명 · 쇼룸명. [차감 탭] CLW- · 주문번호도", example = "STL-2609")
            String keyword,
            @Parameter(description = "브랜드(마켓) ID — 브랜드 상세에서 넘어온 진입(선택 · 58 계획 5-31). 모든 탭에 걸린다",
                    example = "39")
            Long marketId,
            @Parameter(description = "인플루언서 ID — 인플루언서 상세에서 넘어온 진입(선택). 차감 탭에는 걸리지 않는다",
                    example = "12")
            Long creatorId,
            @Parameter(description = "[ALL 탭] SCHEDULE_DESC(기본) · SALES_DESC — 다른 탭은 고정 정렬이라 무시", example = "SCHEDULE_DESC")
            AdminSettlementSort sort,
            PagingRequest paging);

    @Operation(summary = "탭 숫자 · GNB 배지 (07a)",
            description = """
                    첫 화면 글자 줄의 숫자(`viewCounts`) · 옛 탭 숫자(`tabCounts`) · 사이드바 「정산 관리」 배지를 내립니다. 검색어를 받지 않습니다.

                    **권한:** ADMIN

                    | 필드 | 내용 |
                    |---|---|
                    | `tabCounts` | 탭별 건수 — `ALL` · `REVIEWING` · `ADJUSTING` · `PAYOUT_FAILED` · `EVIDENCE`(열린 증빙 + 주민번호 미등록) · `CASH_RECEIPT_OVERDUE`(현금영수증 미제출) · `CLAWBACK`(차감 번호 수) |
                    | `viewCounts` | 첫 화면 숫자 — `TODO` 처리할 일 · `UPCOMING` 지급할 정산 · `PAID` 지급 내역 · `CLAWBACK` 지급 뒤 환불. `marketId` 로 좁힌다 |
                    | `gnbBadge` | 전체 「처리할 일」 건수 — `GET /v1/admin/settlements/todo` 와 같은 집합 |

                    조정 협의 · 주민번호 미등록은 다음 차례가 당사자라 배지에 세지 않습니다. 현금영수증 미제출은 운영자가 아직 요청하지 않은 건만 셉니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "탭 숫자 · 배지",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Summary.class),
                            examples = @ExampleObject(summary = "배지 5 = 지급 실패 1 + 증빙 조치 3 + 미회수 1", value = SUMMARY))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    AdminSettlementDto.Summary summary(
            @Parameter(description = "브랜드(마켓) ID — viewCounts 만 좁힌다(tabCounts · gnbBadge 는 전체)", example = "39") Long marketId);

    @Operation(summary = "정산 관리 「처리할 일」(68 계획 · AI-24 ① · AI-26)", description = """
            운영자가 할 일입니다. **할 일마다 한 줄**이라 같은 정산이 두 번 나올 수 있습니다. 순서 = 지급 실패 → 기한이 지난 것 → 기한이 가까운 것.

            **권한:** ADMIN

            | `kind` | 들어오는 때 | 기한 |
            |---|---|---|
            | `PAYOUT_RESEND` 다시 보내기 | 지급에 실패했고 다시 보낼 수 있다 | 실패한 날(그 뒤 계좌가 바뀌면 바뀐 날) + 3영업일 |
            | `PAYOUT_MANUAL` 지급 완료 처리 | 다시 보내기 3번이 모두 실패했다 | 위와 같음 |
            | `TAX_INVOICE_VERIFY` 세금계산서 확인 | 인플루언서가 파일을 제출했다 | 제출한 날 + 3영업일 |
            | `CLAWBACK_CLAIM` 반환 청구 | 탈퇴한 브랜드라 다음 정산에서 뺄 수 없다 | 환불한 날(그 뒤 탈퇴했으면 탈퇴한 날) + 3영업일 |
            | `CLAWBACK_DEPOSIT` 입금 확인 | 청구한 날부터 14일이 지나도 입금 완료가 아니다 | 청구한 날 + 14일 |
            | `CASH_RECEIPT_REQUEST` 현금영수증 요청 | 제출 기한이 지났는데 한 번도 올리지 않았다. 요청하면 빠지고 14일 뒤에도 없으면 다시 나온다 | 인플루언서의 제출 기한 |
            | `FEE_INVOICE_ISSUE` 수수료 세금계산서 등록 | 정산이 확정됐다 | 확정한 다음 달 10일 |
            | `CREDIT_INVOICE_ISSUE` 수정세금계산서 등록 | 지급한 뒤 환불된 주문마다 한 장 | 환불한 다음 달 10일 |

            - 조건 없이 부른 전체 건수 = 요약의 `gnbBadge` = 왼쪽 메뉴 「정산 관리」 숫자 = 홈 할 일의 정산 합계입니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공 — 없으면 빈 목록")
    PageResponse<AdminSettlementBoardDto.Todo> todos(
            @Parameter(description = "할 일 종류 — 없으면 전체", example = "PAYOUT_RESEND") AdminSettlementTodoReader.Kind kind,
            @Parameter(description = "브랜드(마켓) ID", example = "39") Long marketId, PagingRequest paging,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "정산 관리 「지급할 정산」(68 계획 · AI-24 ②)", description = """
            한쪽이라도 지급하지 않은 정산을 지급일별로 묶고 그날 보낼 금액의 합을 함께 내립니다. 페이지는 없습니다.

            **권한:** ADMIN

            - 양쪽 지급일이 다르면 두 묶음에 모두 나오고, `totalAmount` 에는 그날 보낼 쪽만 더합니다. `settlementCount` 는 한 번만 셉니다.
            - 정산 확인 중 · 조정 협의는 조정이나 환불이 없을 때의 예정일입니다(확인 마감 · 합의 기한 다음 날 확정 + 3영업일). 금액과 날짜가 바뀔 수 있습니다.
            - `payDate = null` 묶음(맨 뒤) = 지급 실패 · 세금계산서 확인 전 · 지급 멈춤. `blockReason` 이 사유입니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    AdminSettlementBoardDto.Upcoming upcoming(@Parameter(description = "브랜드(마켓) ID", example = "39") Long marketId);

    @Operation(summary = "정산 관리 「지급 내역」(68 계획 · AI-24 ③)", description = """
            브랜드와 인플루언서 모두 지급한 정산입니다. 최근에 지급한 순이고, `totals` 는 쪽이 아니라 **조건 전체**의 합입니다.

            **권한:** ADMIN
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    AdminSettlementBoardDto.PaidResponse paid(
            @Parameter(description = "지급한 달 yyyy-MM(나중에 지급한 쪽 기준) — 없으면 전체", example = "2026-09") YearMonth month,
            @Parameter(description = "브랜드(마켓) ID", example = "39") Long marketId,
            @Parameter(description = "인플루언서 ID", example = "12") Long creatorId, PagingRequest paging);

    @Operation(summary = "정산 한 칸 검색(68 계획 · AI-24 ④)", description = """
            정산번호 · 공구 · 브랜드 · 인플루언서(쇼룸명) · 주문번호 · 차감번호의 일부로 모든 상태 · 전체 기간에서 찾습니다. 두 글자보다 짧으면 0건입니다.

            **권한:** ADMIN
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    PageResponse<AdminSettlementDto.ListItem> search(@Parameter(description = "검색어 — 두 글자부터", example = "CLW-0002", required = true) String q,
                                                     PagingRequest paging);

    @Operation(summary = "현금영수증 요청(68 계획 · AI-27 ① · AI-7)", description = """
            제출 기한이 지났는데 올리지 않은 간이과세 인플루언서에게 운영자가 고친 글을 **운영팀 채널**로 보내고 알림을 보냅니다. 처리 이력에 남습니다.

            **권한:** ADMIN

            요청하면 「처리할 일」에서 빠지고, 14일이 지나도 파일이 없으면 다시 나옵니다. 지급은 멈추지 않습니다.
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "보냄 — 갱신된 상세",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Detail.class))),
            @ApiResponse(responseCode = "400", description = "글이 비었거나 500자를 넘음 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "없는 정산 · 다른 정산의 문서 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "기한이 지나지 않음 · 이미 올림 · 현금영수증이 아님 (`SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_TAX_DOCUMENT_STATE_CHANGED)))
    })
    AdminSettlementDto.Detail requestCashReceipt(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
            @Parameter(description = "문서 id — taxDocuments[].documentId", example = "64", required = true) Long documentId,
            AdminSettlementBoardDto.CashReceiptRequest request, @Parameter(hidden = true) UserPrincipal principal);


    @Operation(summary = "이슈 스레드의 정산 영향 (20b 이슈 패널)",
            description = """
                    20b 이슈 스레드 우측 패널의 「정산 영향 · 진행 단계」 보강 — 상세(07b)의 `rail` + `adjustment` 와 **같은 모양**입니다.
                    상세로 가는 링크는 `settlementId`.

                    **권한:** ADMIN

                    정산 조정 스레드가 아니면(일반 이슈 스레드 · 없는 스레드) 404 `SETTLEMENT_ADJUSTMENT_NOT_FOUND`.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 레일 · 조정 내역",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.ByThread.class),
                            examples = @ExampleObject(summary = "조정 협의 중 · 인플루언서 다른 금액 제안 응답 대기", value = BY_THREAD))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "정산 조정 스레드가 아님 (`SETTLEMENT_ADJUSTMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_ADJUSTMENT_NOT_FOUND)))
    })
    AdminSettlementDto.ByThread byThread(@Parameter(description = "이슈 스레드 id", example = "812", required = true) Long threadId);

    @Operation(summary = "정산 상세 (07b)",
            description = """
                    07b 한 화면이 이 응답 하나를 씁니다. 블록은 상태에 따라 `null` · `[]` 입니다 — FE 는 비어 있는 블록을 그리지 않습니다.

                    **권한:** ADMIN

                    | 블록 | 필드 | 규칙 |
                    |---|---|---|
                    | 개요 · 단계 줄 | `overview` · `stage` | `stage.current` — `REVIEW` · `ADJUSTMENT` · `CONFIRMED`(지급 예정 · 지급 실패) · `PAID`. `adjustmentSkipped` = 조정 없이 확정 |
                    | 금액 분해 | `breakdown.brand` · `breakdown.creator` · `platformShareAmount` | 요율은 정산 행의 스냅샷. `originalRewardAmount ≠ rewardAmount` 면 합의로 바뀐 것. 사업자는 `creator.withholding = null` · `creator.vatAmount` 가 있다 |
                    | 차감 반영 | `clawbacksApplied` | 이 정산에서 회수한 이전 회차 환불 — 번호별 브랜드 · 인플루언서 측 금액. 분해의 `brand.clawbackAmount` · `creator.clawbackAmount` 와 합이 같다 |
                    | 조정 내역 | `adjustment` | 없으면 null. 제안마다 `preview`(그 금액으로 확정했다면의 실지급 · 브랜드 수취액). `threadId` 로 20b 이슈 스레드를 연다 |
                    | 3자 분배 | `payouts` | 확정 전(`REVIEWING` · `ADJUSTING`) null(「확정 후 표시」). 아래 「분배 행」 |
                    | 증빙 | `taxDocuments` | 확정 시 생긴다 — 아래 「증빙」 |
                    | 고정 지급비 | `fixedFee` | 계약 읽기 전용 · 정산 대상 아님. 계약에 없으면 `amount` · `trigger` 가 null |
                    | 명세 | `items` | 최근 5건(주문번호 내림차순) + 합계(`itemRewardTotal` vs 정산 `rewardAmount`) — 전체는 `GET …/items` |
                    | 우 레일 | `rail` · `actions` | `blockReasons` — 인플루언서 행 보류 사유(`TAX_INVOICE_UNVERIFIED` · `RESIDENT_NUMBER_MISSING`). `failedPayout` — 지급 실패일 때 첫 실패 행 · 재지급 횟수/상한 |
                    | 처리 이력 | `history` | 최신순 · `actorLabel` = 시스템 · PG · 운영자 이름 · 브랜드명 · 쇼룸명 |

                    **분배 행 `payouts.rows[]`** — 브랜드 · 인플루언서 · 플랫폼 순.
                    - 계좌는 **전체 노출**(기본정보 정책). `accountSource` — `SNAPSHOT`(지급 지시 때 찍은 값) · `CURRENT_PROFILE`(지시 전 — 회원 정보의 현재 계좌) · `NONE`(플랫폼 · 계좌 없음)
                    - `status` — `SCHEDULED`(지급 예정) · `REQUESTED`(지급 처리 중) · `PAID` · `FAILED`(지급 실패) · `BLOCKED`(증빙 · 주민번호 보류) · `NOT_APPLICABLE`(0원 행 「—」)
                    - 재지급 뒤에도 지난 실패 기록(`failedAt` · `failCode` · `failReason`)은 남고 `attempt` 가 늘어납니다
                    - `check` — tfoot 검산: 수취자 합 + PG 수수료 + 원천징수(`total`) = 확정 거래액 + 재발송비 + 소비자 배송비 + 반품 시 차감한 배송비 ± 운임 정산(`inflowAmount`) → `balanced`

                    **증빙 `taxDocuments[]`** — 수수료 세금계산서(기한 = 확정 다음 달 10일) · 사업자면 인플루언서 세금계산서 · 지급 완료 뒤 원천징수영수증(비사업자) · 인플루언서 현금영수증(간이과세 · 발급 불가 — `dueDate` = 제출 기한 · `submitOverdue` 면 「미제출」).
                    승인번호는 앞 8 · 뒤 4 만 보입니다. 문서별 `actions.canVerify`(M4) · `canRegister`(M5)가 버튼입니다.

                    **버튼 `actions`**

                    | 필드 | 조건 |
                    |---|---|
                    | `canRedistribute` | 지급 실패 ∧ 실패 행 재지급 횟수 < 상한 |
                    | `canVerifyInvoice` | 인플루언서 세금계산서 확인 대기(`SUBMITTED`) |
                    | `canRegisterBrandInvoice` | 수수료 세금계산서(수정 포함) 발행 대기(`PENDING_ISSUE`) |
                    | `canDownloadStatement` | 확정 후(정산 확인 중 · 조정 협의 아님) |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 상세",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Detail.class), examples = {
                            @ExampleObject(name = "지급 예정 · 비사업자", summary = "자동 확정 → 10.12 지급 예정 · 수수료 세금계산서 발행 대기", value = DETAIL_SCHEDULED),
                            @ExampleObject(name = "조정 협의 · 사업자", summary = "브랜드 요청 270,000 → 인플루언서 282,000 응답 대기 · 분배 null", value = DETAIL_ADJUSTING),
                            @ExampleObject(name = "지급 실패", summary = "브랜드 행 예금주 불일치 · 재지급 가능 · 원천징수영수증 생성", value = DETAIL_PAYOUT_FAILED),
                            @ExampleObject(name = "세금계산서 확인 대기 · 사업자", summary = "인플루언서 몫 지급 보류 · 대조(M4) 가능", value = DETAIL_INVOICE_SUBMITTED)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    AdminSettlementDto.Detail detail(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
                                     @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "계좌번호 마스킹 해제 (07b · AF-2)",
            description = """
                    `payouts.rows[].accountNumber` · `currentProfileAccount.accountNumber` 는 평소 **뒤 4자리만** 내려간다. 사유를 고르면 이 정산 1건을
                    이 운영자에게 10분 동안 전체 값으로 내린다(연장 없음 · 다른 운영자 화면은 그대로).

                    `reason` — `CS_RESPONSE`(CS 응대) · `SETTLEMENT_WITHHOLDING_CHECK`(정산 · 원천징수 확인) · `CONTRACT_DISPUTE`(계약 · 분쟁 대응) ·
                    `INVESTIGATION_COOPERATION`(수사기관 협조)

                    - 응답은 해제된 상세 전체(`unmask.unmasked = true` · `expiresAt` · `remainingSeconds`)
                    - 이미 해제 중이면 새로 기록하지 않는다

                    **권한:** ADMIN
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "해제된 상세"),
            @ApiResponse(responseCode = "400", description = "사유 없음 (`INVALID_INPUT`)", content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "없는 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    AdminSettlementDto.Detail unmask(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
                                     AdminSettlementDto.UnmaskRequest request, @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "계좌번호 다시 가리기 — [지금 잠금] (07b · AF-2)",
            description = "이 운영자의 해제를 바로 끝낸다. 해제 중이 아니어도 성공한다. **권한:** ADMIN")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "잠금"),
            @ApiResponse(responseCode = "404", description = "없는 정산 (`SETTLEMENT_NOT_FOUND`)", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<Void> lock(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
                              @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "정산 명세 (07b)",
            description = """
                    명세 행(주문 항목 1행) 전부 — 주문번호 내림차순 · **상태 무관**하게 열립니다(확정 전에도). 소비자 이름은 마스킹입니다.

                    **권한:** ADMIN

                    - `status` — `CONFIRMED`(구매확정) · `PARTIAL_RETURNED`(부분 반품 — `returnedQuantity` · `settledQuantity` 병기) · `RETURNED` · `CANCELLED` · `DELIVERY_EXCEPTION`(반송 · 분실 · 정산 전 운영자 사유 환불)
                    - `settledAmount` = 단가 × 반영 수량 · `rewardAmount` = 1개당 리워드(1원 절사) × 반영 수량 · `rewardRate` 는 % 값(10.0 = 10%)
                    - 페이징 `page`(1부터) · `size`(기본 20 · 1~100)
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "명세 페이지",
                    content = @Content(schema = @Schema(implementation = PageResponse.class),
                            examples = @ExampleObject(summary = "size=5 — 부분 반품 · 취소 행 포함", value = ITEMS))),
            @ApiResponse(responseCode = "400", description = "size 1~100 밖 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_PAGE_SIZE))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    PageResponse<AdminSettlementDto.Item> items(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
                                                PagingRequest paging);

    @Operation(summary = "증빙 파일 다운로드 (07b 증빙 [보기])",
            description = """
                    정산 상세 `taxDocuments[]` 한 건의 파일 스트림(어-23) — 유형 무관(인플루언서 세금계산서 · 수수료 세금계산서 · 원천징수영수증).
                    파일명은 등록 파일명, 없으면 `{유형}_{settlementNumber}.pdf`(`Content-Disposition: attachment`).

                    **권한:** ADMIN

                    다른 정산의 문서는 404 `SETTLEMENT_NOT_FOUND` · 파일이 없으면 409 `SETTLEMENT_TAX_INVOICE_NOT_ISSUED`.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 · 다른 정산의 문서 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "파일 없음 (`SETTLEMENT_TAX_INVOICE_NOT_ISSUED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<byte[]> downloadTaxDocument(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
            @Parameter(description = "증빙 문서 id(taxDocuments[].documentId)", example = "301", required = true) Long documentId);

    @Operation(summary = "정산 명세 엑셀 (07b)",
            description = """
                    명세 행 + 분해 요약 시트. 파일명 `정산명세_{settlementNumber}.xlsx`(`Content-Disposition: attachment; filename*=UTF-8''…`).

                    **권한:** ADMIN

                    **확정 후만** — 정산 확인 중 · 조정 협의면 409 `SETTLEMENT_STATEMENT_NOT_READY`.
                    레일 버튼(`actions.canDownloadStatement`) 비활성과 같은 조건이고 세 서피스가 같습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx", content = @Content(mediaType = XLSX)),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "확정 전 (`SETTLEMENT_STATEMENT_NOT_READY`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_STATEMENT_NOT_READY)))
    })
    ResponseEntity<byte[]> statement(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId);

    @Operation(summary = "지급 완료 처리(68 계획 · AI-4)", description = """
            지급 실패 행(`FAILED`)을 운영자가 지급 완료로 닫는다 — 재지급 상한에 닿았거나 PG 관리자 화면 · 담당자를 통해 따로 보낸 경우.
            보낸 날(오늘이나 그 전) · 참조번호(100자)를 적는다. 처리 이력에 「지급 완료 처리」로 남고, 인플루언서 몫이면 비사업자
            원천징수영수증을 만든다(자동 지급 완료와 같다). 실패 행이 아니면 409 `SETTLEMENT_STATE_CHANGED`.

            **권한:** ADMIN
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "처리 — 정산 상세"),
            @ApiResponse(responseCode = "400", description = "보낸 날이 미래 · 참조번호 없음"),
            @ApiResponse(responseCode = "409", description = "SETTLEMENT_STATE_CHANGED — 실패 행이 아님")
    })
    AdminSettlementDto.Detail completePayoutManually(
            @Parameter(description = "정산 id", example = "24", required = true) Long settlementId,
            @Parameter(description = "수취자 행 id", example = "70", required = true) Long payoutId,
            AdminSettlementDto.ManualPayoutRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "반환 청구 — 청구 완료 처리(68 계획 · AI-5)", description = """
            차감할 다음 정산이 없는 반환 청구(브랜드 측 `UNRECOVERABLE` 「청구 전」)에 청구한 날 · 방법을 남기면 `CLAIMED` 「입금 대기」.
            인플루언서에게는 청구하지 않는다(인플루언서 측은 「청구 전」에 머문다). 상태가 다르면 409 `SETTLEMENT_STATE_CHANGED`.

            **권한:** ADMIN
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "처리"),
            @ApiResponse(responseCode = "409", description = "SETTLEMENT_STATE_CHANGED")
    })
    ResponseEntity<Void> claimClawback(
            @Parameter(description = "차감 번호", example = "CLW-0003", required = true) String clawbackNumber,
            AdminSettlementDto.ClawbackClaimRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "반환 청구 — 입금 완료 처리(68 계획 · AI-5)", description = """
            `CLAIMED` 「입금 대기」에 입금된 날을 남기면 `RECOVERED` 「입금 완료」.

            **권한:** ADMIN
            """)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "처리"),
            @ApiResponse(responseCode = "409", description = "SETTLEMENT_STATE_CHANGED")
    })
    ResponseEntity<Void> recoverClawback(
            @Parameter(description = "차감 번호", example = "CLW-0003", required = true) String clawbackNumber,
            AdminSettlementDto.ClawbackRecoveredRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "재지급 (07b M3)",
            description = """
                    지급 실패 행을 **같은 금액**으로 다시 지시합니다. 운영자는 계좌를 입력하지 않고 출처만 고릅니다.

                    **권한:** ADMIN

                    **요청 `accountSource`**
                    - `CURRENT_PROFILE` — 회원 정보(브랜드 · 인플루언서)의 **현재 계좌로 다시 스냅샷**. 회원이 계좌를 고친 뒤 · 예금주 불일치
                    - `PREVIOUS` — 지난 지시 계좌 그대로. PG 일시 장애 등 계좌와 무관한 실패

                    **처리** — 행을 오늘 예정으로 되돌리고(`attempt + 1`) 정산은 지급 예정으로 재파생되며, 지시는 **커밋 뒤 바로** 나갑니다(배치를 기다리지 않는다).
                    응답은 그 뒤의 상세라 보통 그 행이 `REQUESTED`(지급 처리 중)로 보입니다. 다시 실패하면 정산은 지급 실패로 돌아갑니다.
                    지난 실패 기록(`failedAt` · `failCode`)은 지우지 않습니다. 이력 `PAYOUT_RETRIED`(「브랜드 · 1회차 · 회원 정보 현재 계좌 · 확정 금액 그대로」).

                    | 검사 | 실패 |
                    |---|---|
                    | 없는 정산 · 다른 정산의 행 | 404 `SETTLEMENT_NOT_FOUND` |
                    | 정산이 지급 실패가 아님 · 행이 `FAILED` 가 아님(그 사이 처리됨) | 409 `SETTLEMENT_STATE_CHANGED` |
                    | 재지급 상한(`settlement.payout-retry-limit` · 기본 3회) 도달 | 409 `SETTLEMENT_PAYOUT_RETRY_EXCEEDED` — 수동 이체 절차로 |
                    | `CURRENT_PROFILE` 인데 회원 정보에 계좌 없음 · `PREVIOUS` 인데 지난 지시 계좌 없음 | 400 `SETTLEMENT_ACCOUNT_MISSING` |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "재지급 지시 — 갱신된 상세",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Detail.class),
                            examples = @ExampleObject(summary = "브랜드 행 REQUESTED · attempt 1 · 정산 지급 예정 · 이력 PAYOUT_RETRIED", value = DETAIL_REDISTRIBUTED))),
            @ApiResponse(responseCode = "400", description = "계좌 없음 (`SETTLEMENT_ACCOUNT_MISSING`) · accountSource 누락 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "계좌 없음", value = ERR_ACCOUNT_MISSING),
                            @ExampleObject(name = "accountSource 누락", value = ERR_NOT_NULL)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 · 다른 정산의 행 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "지급 실패 행이 아님 (`SETTLEMENT_STATE_CHANGED`) · 상한 도달 (`SETTLEMENT_PAYOUT_RETRY_EXCEEDED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "상태 변경", value = ERR_STATE_CHANGED),
                            @ExampleObject(name = "상한 도달", value = ERR_PAYOUT_RETRY_EXCEEDED)
                    }))
    })
    AdminSettlementDto.Detail redistribute(
            @Parameter(description = "정산 id", example = "24", required = true) Long settlementId,
            @Parameter(description = "수취자 행 id — 상세 payouts.rows[].payoutId · rail.failedPayout.payoutId", example = "70", required = true)
            Long payoutId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, description = "계좌 출처 — 운영자는 계좌를 입력하지 않는다",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.RedistributeRequest.class), examples = {
                            @ExampleObject(name = "회원 정보 현재 계좌", summary = "회원이 계좌를 고친 뒤 · 예금주 불일치", value = REQ_REDISTRIBUTE_CURRENT),
                            @ExampleObject(name = "지난 지시 계좌", summary = "PG 일시 장애", value = REQ_REDISTRIBUTE_PREVIOUS)
                    }))
            AdminSettlementDto.RedistributeRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "인플루언서 세금계산서 확인 — 승인 / 반려 (07b M4)",
            description = """
                    사업자 인플루언서가 올린 세금계산서 파일(`GET .../tax-documents/{documentId}/download`)을 홈택스 **「제3자 전자(세금)계산서 조회」**로
                    발급 사실을 확인한 뒤 승인 · 반려합니다(2026-12-09 — 승인번호 입력 · 3종 대조 결과 폐기). 공급받는자는 공구 브랜드입니다(`recipient`).

                    **권한:** ADMIN

                    | `result` | 결과 |
                    |---|---|
                    | `APPROVE` | 승인(`VERIFIED`) · 인플루언서 몫 **보류 해제** — 지급 예정일 = 승인일 + 3영업일 · 인플루언서 알림 · 확인자 · 시각 기록. `approvalNumber`(파일에서 읽은 승인번호)는 선택 — 형식이 틀리면 400 `SETTLEMENT_TAX_INVOICE_NUMBER_INVALID` |
                    | `REJECT` | 반려(`REJECTED`) — `rejectReason` 텍스트 **필수**(1 ~ 500자 · 없으면 400 `INVALID_INPUT`) |

                    반려는 사유 텍스트가 스튜디오 세금계산서 카드에 그대로 뜨고, 인플루언서가 **같은 행**에 새 파일을 올립니다(보류 유지 · 이전 파일은 제출 이력으로 남는다).
                    인플루언서 세금계산서가 아니거나 확인 대기(`SUBMITTED`)가 아니면 409. 응답은 갱신된 상세입니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "대조 결과 반영 — 갱신된 상세",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Detail.class), examples = {
                            @ExampleObject(name = "승인", summary = "APPROVE — VERIFIED · 인플루언서 행 SCHEDULED(10.14) · 보류 사유 없음", value = DETAIL_INVOICE_VERIFIED),
                            @ExampleObject(name = "반려", summary = "REJECT — REJECTED · 보류 유지", value = DETAIL_INVOICE_REJECTED)
                    })),
            @ApiResponse(responseCode = "400", description = "result 누락 · 없는 값 · 반려 사유 누락 (`INVALID_INPUT`) · 승인번호 형식 (`SETTLEMENT_TAX_INVOICE_NUMBER_INVALID`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "누락", value = ERR_NOT_NULL),
                            @ExampleObject(name = "없는 값", value = ERR_INVALID_INPUT)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 · 다른 정산의 문서 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "확인 대기가 아님 — 이미 처리 · 인플루언서 세금계산서 아님 (`SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_TAX_DOCUMENT_STATE_CHANGED)))
    })
    AdminSettlementDto.Detail verifyTaxInvoice(
            @Parameter(description = "정산 id", example = "25", required = true) Long settlementId,
            @Parameter(description = "문서 id — taxDocuments[].documentId", example = "63", required = true) Long documentId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, description = "확인 결과",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.VerifyRequest.class), examples = {
                            @ExampleObject(name = "승인", value = REQ_VERIFY_MATCH),
                            @ExampleObject(name = "반려", value = REQ_VERIFY_AMOUNT_MISMATCH)
                    }))
            AdminSettlementDto.VerifyRequest request,
            @Parameter(hidden = true) UserPrincipal principal);

    @Operation(summary = "수수료 세금계산서 발행본 등록 (07b M5)",
            description = """
                    운영팀이 홈택스에서 발행한 수수료 세금계산서(수정 포함)의 발행본을 등록합니다. 등록하면 파트너센터 `[다운로드]`가 열립니다.

                    **권한:** ADMIN

                    **multipart/form-data**

                    | 파트 | 규칙 |
                    |---|---|
                    | `file` | PDF · 10MB — 필수 |
                    | `approvalNumber` | 국세청 승인번호 `YYYYMMDD-NNNNNNNN-NNNNNNNN`(24자리) |
                    | `issuedDate` | 발행일 `YYYY-MM-DD` — 필수 |

                    문서가 발행 대기(`PENDING_ISSUE`)일 때만 — **정상 등록 뒤 버튼이 사라지고 다시 호출되지 않습니다**(덮어쓰기 방지).
                    정정은 수정세금계산서(새 행)로 합니다. 이력 `BRAND_INVOICE_ISSUED`. 응답은 갱신된 상세입니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "등록 — 갱신된 상세",
                    content = @Content(schema = @Schema(implementation = AdminSettlementDto.Detail.class),
                            examples = @ExampleObject(summary = "문서 ISSUED · 승인번호 마스킹 · 등록 버튼 사라짐", value = DETAIL_BRAND_INVOICE_ISSUED))),
            @ApiResponse(responseCode = "400", description = "승인번호 형식 (`SETTLEMENT_TAX_INVOICE_NUMBER_INVALID`) · 파일 · 발행일 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "승인번호", value = ERR_TAX_INVOICE_NUMBER_INVALID),
                            @ExampleObject(name = "파일 · 발행일 누락", value = ERR_ISSUE_FILE_REQUIRED),
                            @ExampleObject(name = "PDF 아님", value = ERR_PDF_ONLY),
                            @ExampleObject(name = "10MB 초과", value = ERR_PDF_SIZE)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "관리자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없는 정산 · 다른 정산의 문서 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "발행 대기가 아님 — 이미 등록 · 수수료 세금계산서 아님 (`SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_TAX_DOCUMENT_STATE_CHANGED)))
    })
    AdminSettlementDto.Detail issueBrandInvoice(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
            @Parameter(description = "문서 id — taxDocuments[].documentId", example = "64", required = true) Long documentId,
            @Parameter(description = "발행본 PDF(10MB)") MultipartFile file,
            @Parameter(description = "국세청 승인번호 24자리", example = "20261010-41000012-38475920") String approvalNumber,
            @Parameter(description = "발행일 YYYY-MM-DD", example = "2026-10-10") LocalDate issuedDate,
            @Parameter(hidden = true) UserPrincipal principal);
}
