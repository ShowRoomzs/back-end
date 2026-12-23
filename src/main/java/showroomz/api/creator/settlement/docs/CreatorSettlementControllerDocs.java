package showroomz.api.creator.settlement.docs;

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
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.creator.settlement.dto.CreatorSettlementDto;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.util.Set;

import static showroomz.api.creator.settlement.docs.CreatorSettlementDocsExamples.*;

@Tag(name = "Creator - Settlement", description = "쇼룸 스튜디오 정산 관리 API")
public interface CreatorSettlementControllerDocs {

    String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Operation(summary = "정산 목록 (L1 · L2)",
            description = """
                    내 정산 목록입니다. 조회 전용 — KPI · 상태 칩 숫자는 `GET /v1/creator/settlements/summary`.

                    **권한:** CREATOR

                    **파라미터**
                    - `status` — `REVIEWING` · `ADJUSTING` · `PAYOUT_SCHEDULED` · `PAID` · `PAYOUT_FAILED` 복수 · 생략 시 전부.
                      **상태는 내 몫 지급 결과로 봅니다**(2026-12-20) — 내 몫이 실패했으면 `PAYOUT_FAILED` 「지급 실패」, 내 몫이 끝났으면 상대 몫이 실패해도 `PAID`
                    - `keyword` — 공구명 · 브랜드명 부분 일치
                    - `sort` — `CREATED_DESC`(정산 생성일 최신순 · 기본) · `PAYOUT_DESC`(실지급액 높은순)
                    - `page`(1부터) · `size`(기본 20 · 1~100)

                    **행 필드**(목록 열 = 공구명 · 브랜드 · 확정 거래액 · 판매 리워드 · 실지급액 · 상태 · 지급(예정)일 — 2026-12-09)
                    - `confirmedSalesAmount`(확정 거래액) · `rewardAmount`(판매 리워드) · `creatorPayoutAmount`(실지급액) · `creatorVatAmount`(사업자 부가세)
                    - 리워드율 · 원천징수 · 정산 대상 기간 · 리워드 차감은 목록에 없다(리워드율 · 원천징수 · 기간은 상세에)
                    - `payoutDate` · `payoutDateKind` — **내 행**의 지급 예정일(`SCHEDULED` 「10.12 예정」) · 지급일(`PAID` 「09.02」).
                      내 몫 지급 실패면 날짜 없이 `RETRY`(「재지급 예정」) · 정산 확인 중 · 조정 협의 · 보류 · 지급 확인 중이면 둘 다 null

                    **현금영수증 `cashReceipt`**(1222 S-4) — 간이과세자(세금계산서 발급 불가) 정산이고 인플루언서 몫이 지급된 뒤만 · 그 밖 null. 정산 상태는 「지급 완료」 그대로이고
                    「지급(예정)일」 칸만 바뀝니다.

                    | `status` | `submitOverdue` | 칸 |
                    |---|---|---|
                    | `PENDING_INPUT` | false | 「09.07까지 제출」(`submitDueDate`) |
                    | `PENDING_INPUT` | true | 「현금영수증 미제출」 — 이 뒤에도 올릴 수 있다 |
                    | `SUBMITTED` · `REJECTED` · `VERIFIED` | false | 지급일 |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 목록과 페이지 정보",
                    content = @Content(schema = @Schema(implementation = PageResponse.class),
                            examples = @ExampleObject(summary = "size=3 — 정산 확인 중 · 지급 예정 · 지급 완료", value = LIST))),
            @ApiResponse(responseCode = "400", description = "size 1~100 밖 · 없는 enum 값 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "페이지 크기", value = ERR_PAGE_SIZE),
                            @ExampleObject(name = "enum", value = ERR_INVALID_INPUT)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<PageResponse<CreatorSettlementDto.ListItem>> getSettlements(
            @Parameter(description = "상태 필터(복수) — REVIEWING · ADJUSTING · PAYOUT_SCHEDULED · PAID", example = "REVIEWING")
            Set<SettlementStatus> status,
            @Parameter(description = "공구명 · 브랜드명 부분 일치", example = "크림") String keyword,
            @Parameter(description = "정렬 — CREATED_DESC(기본) · PAYOUT_DESC", example = "CREATED_DESC") SettlementPartySort sort,
            PagingRequest pagingRequest);

    @Operation(summary = "정산 요약 (KPI 4칸 · 상태 칩 · GNB 배지)",
            description = """
                    인플루언서 전체 기준입니다 — 검색어 · 상태 칩을 따라가지 않습니다. **건수 0 이면 `amount = null`**(FE 「—」).

                    **권한:** CREATOR

                    | 필드 | 내용 |
                    |---|---|
                    | `totalPaid` | 누적 수령 — 내 행 지급 완료 · 실지급액(세후) |
                    | `payoutScheduled` | 지급 예정 — 내 행 지급 예정 · 처리 중 · **보류** · **재지급 예정(지급 실패)** 합(재지급 건수는 `retryCount`). `nearestDate` 는 보류 건을 빼고 가장 가까운 예정일 |
                    | `reviewing` | 정산 확인 중 건수 · 요청 가능 창이 열린 것 중 가장 임박한 마감(`nearestDueAt`) |
                    | `adjusting` | 조정 협의 건수 |
                    | `statusCounts` | 상태 칩 숫자 — 목록 상태와 같은 기준(내 몫). 지급 실패는 `PAYOUT_FAILED` 로 따로 센다 |
                    | `attentionCount` | GNB 「정산 관리」 배지 = 요청 가능 창이 열린 정산 확인 중 + 세금계산서 입력 대기 · 반려. 조정 협의의 「내 응답 필요」는 연결·소통 배지가 센다 |
                    | `payoutCondition` | `TAX_INVOICE_UNVERIFIED` — 지급 예정 중 세금계산서 확인 전이라 보류된 건이 있다(「지급 조건 세금계산서 확인 후」) · 없으면 null |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "KPI · 상태 칩 · 배지",
                    content = @Content(schema = @Schema(implementation = CreatorSettlementDto.Summary.class),
                            examples = @ExampleObject(summary = "누적 수령 3건 · 10.12 지급 예정 · 확인 중 1건 → 배지 1", value = SUMMARY))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<CreatorSettlementDto.Summary> getSummary();

    @Operation(summary = "정산 상세 (D1 ~ D5c)",
            description = """
                    시안 11장이 응답 하나를 씁니다. 블록은 상태에 따라 **null** 입니다 — FE 는 null 인 블록을 그리지 않습니다.

                    **권한:** CREATOR — 남의 정산은 404

                    | 블록 | 규칙 |
                    |---|---|
                    | `settlement` | 헤더 — `taxInvoiceRequired` = 사업자(세금계산서 제출 대상) |
                    | `timeline` | `payoutDueDate` 는 **내 행** 기준 — 사업자 발행 전 · 정산 확인 중 · 조정 협의면 null. `payoutDueNote` 는 아래 |
                    | `review` | 정산 확인 중에서만 — `canRequestAdjustment`(마감 전 ∧ 협의 없음) · `requestDeadlineAt`. 조정 상한은 내리지 않는다(요청 금액은 서버가 검증). 그 외 null |
                    | `breakdown` | 확정 거래액까지(브랜드 축 상단) + 인플루언서 축. PG · 플랫폼 수수료 · 브랜드 몫 · 브랜드 수취액은 내리지 않는다. `rewardRates` — 상품별 리워드율. 정산 후 환불 차감은 없다(2026-12-04 · 브랜드 부담) |
                    | `payouts` | 지급 경로(내 행 첫 줄) — 아래 「지급 경로 행」 |
                    | `payment` | 내 계좌(**뒤 6자리**) · 지시 후엔 지급 시점 스냅샷 · 예금주는 실명. 계좌가 없으면(온보딩 미완료) null |
                    | `adjustment` | 조정 내역 — 협의가 없으면 null. 차례(`turn`)는 **나 기준** |
                    | `withholding` | 비사업자만 — `receiptAvailable`(지급 완료 ∧ 원천징수영수증 생성) · `receiptLabel` 「징수 예정액」→「징수액」. 사업자는 null |
                    | `taxInvoice` | 사업자 ∧ 확정 후 카드 — 아래 「세금계산서 카드」. 그 전 null |
                    | `cashReceipt` | 간이과세자(세금계산서 발급 불가) ∧ 내 몫 지급 완료 후 카드 — `submitDueDate`(입금일 + 5일) · `submitOverdue`(미제출). 그 전 null |
                    | `items` | 명세 미리보기 5건(소비자 열 없음) · `downloadAvailable`(확정 후) |

                    **`timeline.payoutDueNote`** — 「자동 확정 10.06 + 3영업일 · 10.09 한글날 제외」 · 「합의 확정 …」 · 「기한 만료 확정 …」 ·
                    내 행 보류는 **보류 사유**를 따른다 — 세금계산서 확인 전 「발행 확인 후 + 3영업일」 · 「확인 후 + 3영업일」 · 「재제출 확인 후 + 3영업일」, 그 밖의 사유는
                    그 사유의 지급일 문구(`settlement.payoutHold.scheduleLabel` 과 같다 — 「정지 해제 다음 영업일 지급」 · 「계좌 확인 후 지급」). 사업자라도 정지 · 계좌 확인 보류면 세금계산서 문구가 아니다

                    **지급 경로 행 `payouts.rows[]`** — `amount` 는 **내 행만**. 브랜드 · 플랫폼 행은 `amount = null`(브랜드 몫 · 결제 수수료 비공개 · 2026-12-09)
                    - `shownAfterConfirm = true`(확정 전) — 내 금액만 보이고 상태는 「확인 기간 후 지급」(`WAITING`) · 「보류 중」(`HELD` — 조정 협의)
                    - 확정 후 — 「10.12 지급 예정」 · 「10.07 지급 완료」 · 0원 행은 「—」
                    - 내 행 보류(`BLOCKED`) — 세금계산서 확인 전이면 카드 상태(「발행 필요」 · 「확인 중」 · 「반려 · 재제출 필요」), 그 밖의 사유면 사유 라벨(`hold.label` — 「계정 이용 정지 · 지급 정지」 · 「정산 계좌 확인 중」)
                    - 분배 실패는 누구 행이든 「지급 실패 · 재지급 예정」(`FAILED`)으로 보인다 — 정산 상태는 **내 몫이 실패일 때만** `PAYOUT_FAILED`(2026-12-20) · 사유는 `payoutFailure`

                    **세금계산서 카드 `taxInvoice.cardStatus`** — `PENDING_INPUT`(발행 필요) · `SUBMITTED`(확인 중) · `REJECTED`(반려 — `rejectReason` 텍스트 표시) ·
                    `VERIFIED`(승인). 「세금계산서 발행 정보」 — `recipient` = 공급받는자 **공구 브랜드**(상호 · 대표자 · 사업자등록번호 · 사업장 주소 · 업태 · 수신 이메일) ·
                    `itemName` 「공동구매 리워드 (공동구매명)」 · 공급가액 = 리워드 ÷ 1.1(원 미만 절사) · 세액 = 리워드 − 공급가액 · 작성일자 = 발행 당일.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 상세",
                    content = @Content(schema = @Schema(implementation = CreatorSettlementDto.Detail.class), examples = {
                            @ExampleObject(name = "정산 확인 중 · 비사업자", summary = "조정 요청 가능 · 확인 기간 후 지급", value = DETAIL_REVIEWING),
                            @ExampleObject(name = "지급 예정 · 비사업자", summary = "10.12 지급 예정 · 원천징수 18,084(징수 예정액)", value = DETAIL_SCHEDULED),
                            @ExampleObject(name = "조정 협의 · 사업자", summary = "민지의 뷰티룸 시점 — 내 282,000 제안 · 상대 응답 대기 · 전 행 보류 중", value = DETAIL_ADJUSTING),
                            @ExampleObject(name = "세금계산서 확인 중 · 사업자", summary = "지우 스타일 시점 — 내 몫 보류(확인 중) · 브랜드 몫 지급 완료", value = DETAIL_TAX_INVOICE)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<CreatorSettlementDto.Detail> getSettlement(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId);

    @Operation(summary = "정산 명세 (전체 · 페이지)",
            description = """
                    명세(주문 항목 1행) — 주문번호 내림차순 · **상태 무관**하게 열립니다(확정 전에도). 소비자 열이 없습니다.

                    **권한:** CREATOR

                    - `status` — `CONFIRMED`(구매확정) · `PARTIAL_RETURNED`(부분 반품 — `settledQuantity/quantity`) · `RETURNED` · `CANCELLED` · `DELIVERY_EXCEPTION`
                    - `rewardAmount` = 내 리워드 · `rewardRate` 는 % 값(10.0 = 10%)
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
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<PageResponse<CreatorSettlementDto.Item>> getItems(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
            PagingRequest pagingRequest);

    @Operation(summary = "전체 명세 다운로드 (xlsx)",
            description = """
                    파일명 `정산명세_{정산번호}.xlsx`(`Content-Disposition: attachment; filename*=UTF-8''…`).

                    **권한:** CREATOR

                    **열** — 주문번호 · 상품 · 옵션 · 수량 · 반영 수량 · 결제금액 · 상태 · 정산 반영액 · 리워드율 · 리워드 +
                    합계 행(확정 거래액 · 항목 리워드 합계 · 합의 후 리워드). 소비자 열 없음.

                    **확정 후만** — 정산 확인 중 · 조정 협의면 409 `SETTLEMENT_STATEMENT_NOT_READY`(`items.downloadAvailable` 과 같은 조건 · 세 서피스 공통).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx", content = @Content(mediaType = XLSX)),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "확정 전 (`SETTLEMENT_STATEMENT_NOT_READY`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_STATEMENT_NOT_READY)))
    })
    ResponseEntity<byte[]> downloadItems(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId);

    @Operation(summary = "세금계산서 파일 제출 (D5 · D5b)",
            description = """
                    사업자 정산이 확정되면 카드(`taxInvoice`)의 「세금계산서 발행 정보」대로 **브랜드 앞으로** 발행한 세금계산서 파일을 올립니다.
                    승인번호 입력은 폐기됐습니다(2026-12-09).

                    **권한:** CREATOR

                    **multipart/form-data**

                    | 파트 | 규칙 |
                    |---|---|
                    | `attachment` | 세금계산서 파일 1개 — **필수** · PDF · JPG · PNG · 10MB 이하(파일 머리로 판정) |

                    반려 뒤 재제출은 **같은 카드**이고 파일은 새 파일로 바뀝니다(이전 파일은 제출 이력으로 남는다).

                    | 검사 | 결과 |
                    |---|---|
                    | 내 정산 아님 | 404 `SETTLEMENT_NOT_FOUND` |
                    | 세금계산서 증빙 정산이 아님(비사업자 · 현금영수증) | 409 `SETTLEMENT_TAX_INVOICE_NOT_REQUIRED` |
                    | 확정 전 · 이미 확인 중(`SUBMITTED`) · 승인(`VERIFIED`) | 409 `SETTLEMENT_TAX_INVOICE_NOT_OPEN` |
                    | 파일 없음 · PDF/JPG/PNG 아님 · 10MB 초과 | 400 `INVALID_INPUT` |

                    결과 카드는 `cardStatus = SUBMITTED`(「확인 중」)이고, 운영팀이 홈택스 「제3자 전자(세금)계산서 조회」로 발급 사실을 확인해 승인 · 반려(사유)합니다.
                    승인되면 내 몫 지급 예정일 = 승인일 + 3영업일입니다. 승인 전에는 내 몫이 지급되지 않습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "제출 — 갱신된 세금계산서 카드",
                    content = @Content(schema = @Schema(implementation = CreatorSettlementDto.TaxInvoiceSubmitResponse.class),
                            examples = @ExampleObject(summary = "SUBMITTED(확인 중) · 제출 파일명", value = TAX_INVOICE_SUBMIT_RESPONSE))),
            @ApiResponse(responseCode = "400", description = "파일 없음 · 형식 · 크기 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "형식", value = ERR_EVIDENCE_TYPE),
                            @ExampleObject(name = "10MB 초과", value = ERR_EVIDENCE_SIZE)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "비사업자 · 지금 제출할 수 없음 · 그 사이 상태 변경",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "비사업자", value = ERR_TAX_INVOICE_NOT_REQUIRED),
                            @ExampleObject(name = "확정 전 · 확인 중 · 승인", value = ERR_TAX_INVOICE_NOT_OPEN),
                            @ExampleObject(name = "상태 변경", value = ERR_TAX_DOCUMENT_STATE_CHANGED)
                    }))
    })
    ResponseEntity<CreatorSettlementDto.TaxInvoiceSubmitResponse> submitTaxInvoice(
            @Parameter(description = "정산 id", example = "25", required = true) Long settlementId,
            @Parameter(description = "세금계산서 파일(필수 · PDF · JPG · PNG · 10MB)") MultipartFile attachment);

    @Operation(summary = "현금영수증 파일 제출 (D6 ~ D6c · 간이과세자 세금계산서 발급 불가)",
            description = """
                    증빙 유형이 현금영수증(`settlement.evidenceType = CASH_RECEIPT`)인 정산의 **내 몫 지급이 끝나면**(1220 S-2 — 지급 전에는 카드가 `null`), 카드(`cashReceipt`)의 발급 대상(공구 브랜드
                    사업자등록번호) 앞으로 발급한 **지출증빙용 현금영수증** 파일을 올립니다(2026-12-10). 리워드는 부가세 구분 없이 **전액** 지급됩니다.

                    **권한:** CREATOR

                    **multipart/form-data**

                    | 파트 | 규칙 |
                    |---|---|
                    | `attachment` | 현금영수증 파일 1개 — **필수** · PDF · JPG · PNG · 10MB 이하(파일 머리로 판정) |

                    **제출 기한**(1222 S-4) — 입금 다음 날부터 달력 5일(주말 · 공휴일 포함) — 카드의 `submitDueDate`. 지나면 `submitOverdue = true`(「미제출」)이고 **그 뒤에도 같은 API 로
                    올릴 수 있습니다**. 다음 정산 지급은 보류하지 않습니다. 알림은 지급일 · 3일째 · 5일째에 가고 파일을 올리면 멈춥니다.

                    반려 뒤 재제출은 같은 카드이고 파일은 새 파일로 바뀝니다(이전 파일은 제출 이력).

                    | 검사 | 결과 |
                    |---|---|
                    | 내 정산 아님 | 404 `SETTLEMENT_NOT_FOUND` |
                    | 현금영수증 증빙 정산이 아님 | 409 `SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED` |
                    | 내 몫 지급 전 · 이미 확인 중(`SUBMITTED`) · 확인 완료(`VERIFIED`) | 409 `SETTLEMENT_TAX_INVOICE_NOT_OPEN` |
                    | 파일 없음 · PDF/JPG/PNG 아님 · 10MB 초과 | 400 `INVALID_INPUT` |

                    **확인 주체는 브랜드**입니다(세금계산서의 운영팀 확인과 다름). 제출일(비영업일이면 다음 영업일) + **2영업일 끝**까지 브랜드가 반려하지 않으면
                    자동 확인됩니다(주말 · 공휴일 제외) — 카드의 `autoConfirmAt`. 지급은 이미 끝났으므로 제출 · 확인 · 반려가 정산 상태(지급 완료)를 바꾸지 않습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "제출 — 갱신된 현금영수증 카드",
                    content = @Content(schema = @Schema(implementation = CreatorSettlementDto.CashReceiptSubmitResponse.class),
                            examples = @ExampleObject(summary = "SUBMITTED(브랜드 확인 중) · 자동 확인 예정", value = """
                                    {
                                      "settlementId": 31,
                                      "cashReceipt": {
                                        "cardStatus": "SUBMITTED",
                                        "recipient": { "name": "주식회사 데일리랩", "representative": "김대표", "registrationNumber": "123-45-67890",
                                                       "address": "서울특별시 성동구 성수이로 1", "businessCondition": "도소매", "taxEmail": "tax@dailylab.co.kr" },
                                        "purpose": "지출증빙용",
                                        "amount": 99505,
                                        "submittedAt": "2026-12-11T02:10:00Z",
                                        "attachmentName": "현금영수증_데일리랩.pdf",
                                        "attachmentContentType": "application/pdf",
                                        "autoConfirmAt": "2026-12-15T14:59:59Z",
                                        "rejectReason": null, "rejectedAt": null,
                                        "confirmedAt": null, "confirmedBy": null, "confirmedByLabel": null,
                                        "submitDueDate": "2026-12-15", "submitOverdue": false
                                      }
                                    }
                                    """))),
            @ApiResponse(responseCode = "400", description = "파일 없음 · 형식 · 크기 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "형식", value = ERR_EVIDENCE_TYPE),
                            @ExampleObject(name = "10MB 초과", value = ERR_EVIDENCE_SIZE)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "현금영수증 정산 아님 · 지금 제출할 수 없음 · 그 사이 상태 변경",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "현금영수증 정산 아님", value = """
                                    {"code": "SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED", "message": "간이과세자(세금계산서 발급 불가) 정산만 현금영수증을 제출합니다."}
                                    """),
                            @ExampleObject(name = "확정 전 · 확인 중 · 확인 완료", value = ERR_TAX_INVOICE_NOT_OPEN),
                            @ExampleObject(name = "상태 변경", value = ERR_TAX_DOCUMENT_STATE_CHANGED)
                    }))
    })
    ResponseEntity<CreatorSettlementDto.CashReceiptSubmitResponse> submitCashReceipt(
            @Parameter(description = "정산 id", example = "31", required = true) Long settlementId,
            @Parameter(description = "현금영수증 파일(필수 · PDF · JPG · PNG · 10MB)") MultipartFile attachment);

    @Operation(summary = "제출한 현금영수증 파일 다운로드 (D6c)",
            description = """
                    마지막으로 제출한 현금영수증 파일을 내려받습니다 — `Content-Type` 은 올린 파일 그대로(PDF · JPEG · PNG).

                    **권한:** CREATOR

                    첨부가 없었으면 404 `SETTLEMENT_NOT_FOUND` — `cashReceipt.attachmentName = null` 이면 버튼을 그리지 않습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "파일", content = {@Content(mediaType = "application/pdf"),
                    @Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png")}),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 · 첨부 없음 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<byte[]> downloadCashReceiptAttachment(
            @Parameter(description = "정산 id", example = "31", required = true) Long settlementId);

    @Operation(summary = "원천징수영수증 다운로드 (PDF)",
            description = """
                    비사업자 정산의 내 몫 지급 완료 뒤 시스템이 만드는 원천징수영수증입니다 — 상세 `withholding.receiptAvailable = true` 일 때만.
                    바이트 스트림으로 내립니다(링크가 밖으로 새지 않게).

                    **권한:** CREATOR

                    생성 전(지급 전 · 생성 재시도 중) · 사업자 정산이면 409 `SETTLEMENT_RECEIPT_NOT_READY`.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "영수증 생성 전 (`SETTLEMENT_RECEIPT_NOT_READY`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_RECEIPT_NOT_READY)))
    })
    ResponseEntity<byte[]> downloadWithholdingReceipt(
            @Parameter(description = "정산 id", example = "24", required = true) Long settlementId);

    @Operation(summary = "제출한 세금계산서 파일 다운로드 (D5c)",
            description = """
                    마지막으로 제출한 세금계산서 파일을 내려받습니다 — `Content-Type` 은 올린 파일 그대로(PDF · JPEG · PNG).

                    **권한:** CREATOR

                    첨부가 없었으면 404 `SETTLEMENT_NOT_FOUND` — `taxInvoice.attachmentName = null` 이면 버튼을 그리지 않습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "파일", content = {@Content(mediaType = "application/pdf"),
                    @Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png")}),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 남의 정산 · 첨부 없음 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<byte[]> downloadTaxInvoiceAttachment(
            @Parameter(description = "정산 id", example = "25", required = true) Long settlementId);

    @Operation(summary = "연간 지급 내역 다운로드 (xlsx)",
            description = """
                    **[기획 제외 · 2026-12-09 화면 삭제] Swagger 숨김.** 동작은 그대로 남겨 두었다 — 아래는 숨기기 전 설명이다.

                    `year`(생략 시 올해)에 **내 몫 지급 완료일**이 속한 정산 전부를 엑셀로 내려받습니다 — 종합소득세 신고용.

                    **권한:** CREATOR

                    **열** — 정산번호 · 공구명 · 브랜드 · 지급일 · 판매 리워드 · 차감 · (비사업자) 소득세 · 지방소득세 / (사업자) 부가세 · 세금계산서 승인번호 ·
                    실지급액 + 합계 행.

                    그 해 지급이 없으면 빈 파일이 아니라 404 `SETTLEMENT_NOT_FOUND` 입니다(빈 엑셀은 「올해 소득 0」으로 읽힌다).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx", content = @Content(mediaType = XLSX)),
            @ApiResponse(responseCode = "400", description = "연도 형식 오류 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_INVALID_INPUT))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "크리에이터 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "그 해 지급 없음 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<byte[]> downloadAnnualStatement(@Parameter(description = "연도 — 생략 시 올해", example = "2026") Integer year);
}
