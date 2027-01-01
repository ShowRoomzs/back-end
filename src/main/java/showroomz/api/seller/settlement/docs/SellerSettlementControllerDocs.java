package showroomz.api.seller.settlement.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import showroomz.api.app.auth.DTO.ErrorResponse;
import showroomz.api.seller.settlement.dto.SellerSettlementDto;
import showroomz.api.seller.settlement.dto.SellerTaxReportDto;
import showroomz.domain.settlement.type.SettlementPartySort;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;

import java.util.Set;

import static showroomz.api.seller.settlement.docs.SellerSettlementDocsExamples.*;

@Tag(name = "Seller - Settlement", description = "파트너센터 정산 관리 API")
public interface SellerSettlementControllerDocs {

    String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Operation(summary = "정산 목록 (L1 · L2)",
            description = """
                    내 브랜드의 정산 목록입니다. 상태 칩 숫자 · KPI 는 `GET /v1/seller/settlements/summary`.

                    **권한:** SELLER

                    **파라미터**
                    - `status` — `REVIEWING` · `ADJUSTING` · `PAYOUT_SCHEDULED` · `PAID` · `PAYOUT_FAILED` 복수(`?status=REVIEWING&status=ADJUSTING`) · 생략 시 전부.
                      **상태는 내 몫 지급 결과로 봅니다**(2026-12-20) — 내 몫이 실패했으면 `PAYOUT_FAILED` 「지급 실패」, 내 몫이 끝났으면 상대 몫이 실패해도 `PAID`.
                    - `keyword` — 공구명 · 인플루언서 쇼룸명 부분 일치
                    - `sort` — `CREATED_DESC`(정산 생성일 최신순 · 기본) · `PAYOUT_DESC`(브랜드 수취액 높은순)
                    - `page`(1부터) · `size`(기본 20 · 1~100)

                    **행 필드** — 열은 계산 순서 그대로: 확정 거래액 · 수수료(`feeAmount` = PG + 플랫폼) · 리워드 · 리워드 부가세 · 브랜드 수취액(차감 후).

                    **「지급(예정)일」 열 `schedule`** — 브랜드 행 기준

                    | `kind` | 시안 | `date` |
                    |---|---|---|
                    | `REVIEW_DUE` | 「09.28까지 확인」 | 확인 마감일 |
                    | `PAYOUT_DUE` | 「10.12 예정」 | 브랜드 행 지급 예정일 |
                    | `PAID` | 「10.07」 | 브랜드 행 지급일 — 정산이 아직 지급 예정이어도(인플루언서 행 보류 등) 브랜드 몫이 나갔으면 이 값 |
                    | `RETRY` | 「재지급 예정」 | null — 브랜드 몫 지급 실패 |
                    | `NONE` | 「—」 | null — 조정 협의 · 지급 확인 중 |

                    **현금영수증 `cashReceipt`**(1222 S-4) — 간이과세자(세금계산서 발급 불가) 정산이고 인플루언서 몫이 지급된 뒤만 · 그 밖 null. 정산 상태는 「지급 완료」 그대로이고
                    「지급(예정)일」 칸만 바뀝니다.

                    | `status` | `submitOverdue` | 칸 |
                    |---|---|---|
                    | `PENDING_INPUT` | false | 지급일(`schedule`) |
                    | `PENDING_INPUT` | true | 「현금영수증 미제출」 |
                    | `SUBMITTED` | false | 「10.21까지 확인」(`autoConfirmAt`) |
                    | `REJECTED` · `VERIFIED` | false | 지급일(`schedule`) |

                    브랜드 몫이 아직 지급 전이면(`schedule.kind` 가 `PAID` 가 아니면) `schedule` 을 먼저 보입니다. 미제출이 돼도 브랜드에게 알림은 가지 않습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 목록과 페이지 정보",
                    content = @Content(schema = @Schema(implementation = PageResponse.class),
                            examples = @ExampleObject(summary = "size=3 — 조정 협의 · 지급 예정 · 브랜드 몫만 지급 완료", value = LIST))),
            @ApiResponse(responseCode = "400", description = "size 1~100 밖 · 없는 enum 값 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = {
                            @ExampleObject(name = "페이지 크기", value = ERR_PAGE_SIZE),
                            @ExampleObject(name = "enum", value = ERR_INVALID_INPUT)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<PageResponse<SellerSettlementDto.ListItem>> getSettlements(
            @Parameter(description = "상태 필터(복수) — REVIEWING · ADJUSTING · PAYOUT_SCHEDULED · PAID", example = "PAYOUT_SCHEDULED")
            Set<SettlementStatus> status,
            @Parameter(description = "공구명 · 인플루언서 쇼룸명 부분 일치", example = "세럼") String keyword,
            @Parameter(description = "정렬 — CREATED_DESC(기본) · PAYOUT_DESC", example = "CREATED_DESC") SettlementPartySort sort,
            PagingRequest pagingRequest);

    @Operation(summary = "정산 요약 (KPI · 상태 칩 · GNB 배지)",
            description = """
                    마켓 전체 기준입니다 — 검색어 · 상태 칩을 따라가지 않습니다.

                    **권한:** SELLER

                    | 필드 | 내용 |
                    |---|---|
                    | `paid` | 누적 지급 — 브랜드 행 지급 완료 합 · 건수. **건수 0 이면 `amount = null`**(FE 「—」 — 0원은 실적처럼 읽힌다) |
                    | `scheduled` | 지급 예정 — 브랜드 행 지급 예정 · 처리 중 · **재지급 예정(지급 실패)** 합 · 건수(0 이면 `amount = null`) · 그중 재지급 건수는 `scheduledRetryCount` |
                    | `nextPayoutDate` | 가장 가까운 브랜드 행 지급 예정일 |
                    | `scheduledHasClawback` | 지급 예정 중 차감(이전 회차 환불 회수)이 반영된 건이 있는가 — KPI 보조 문구 |
                    | `reviewingCount` · `reviewingDueAt` | 요청 가능 창이 열린 정산 확인 중 건수 · 가장 임박한 확인 마감 |
                    | `adjustingCount` | 조정 협의 건수 |
                    | `statusCounts` | 상태 칩 숫자 — 목록 상태와 같은 기준(내 몫). 지급 실패는 `PAYOUT_FAILED` 로 따로 센다 |
                    | `attentionCount` | GNB 「정산 관리」 배지 = 요청 가능 창이 열린 정산 확인 중 건수. 조정 협의의 「내 응답 필요」는 연결·소통 배지가 센다 |
                    | `adjustmentMyTurnCount` | 조정 협의 「내 응답 필요」 — 인플루언서 제안이 응답 대기인 열린 협의 수(홈 정산 카드 · `GET /v1/seller/badges`) |

                    `paid.count` 는 **브랜드 행** 건수라 `statusCounts.PAID` 와 다를 수 있습니다(인플루언서 행이 보류 중인 정산은 지급 예정이지만 브랜드 몫은 지급 완료).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "KPI · 상태 칩 · 배지",
                    content = @Content(schema = @Schema(implementation = SellerSettlementDto.Summary.class), examples = {
                            @ExampleObject(name = "운영 중", summary = "누적 지급 4건 · 지급 예정 1건 · 조정 협의 1건", value = SUMMARY),
                            @ExampleObject(name = "첫 정산", summary = "지급 실적 없음(amount null) · 정산 확인 중 1건 → 배지 1", value = SUMMARY_FIRST)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<SellerSettlementDto.Summary> getSummary();

    // ------------------------------------------------------------------ 세금 신고 자료(68 계획 3-3 · 3-4)

    @Operation(summary = "원천세 신고 자료 — 원천징수한 달 목록 (파트너센터 13 W1)",
            description = """
                    비사업자 인플루언서에게 리워드를 **실제로 지급한 달**(인플루언서 몫 지급 완료일, 한국 날짜) 목록 — 최신 달부터(AI-32 · 결정 7-40).

                    **권한:** SELLER · 원천징수의무자는 브랜드입니다(뗀 세금은 정산금과 함께 브랜드 계좌로 보냈습니다 · AI-31).

                    - `peopleCount` 는 같은 인플루언서를 한 번만 셉니다. `dueDate` = 다음 달 10일, 토 · 일 · 공휴일이면 다음 영업일.
                    - 빈 배열이면 W3 「자료 없음」.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "달 목록", content = @Content(examples = @ExampleObject(value = """
                    [{"month": "2027-01", "peopleCount": 2, "withholdingTotal": 24112, "dueDate": "2027-02-10"}]
                    """))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN)))
    })
    ResponseEntity<java.util.List<SellerTaxReportDto.WithholdingMonth>> getWithholdingMonths();

    @Operation(summary = "원천세 신고 자료 — 한 달 (파트너센터 13 W1)",
            description = """
                    한 줄 = 정산 하나(인플루언서(쇼룸 이름) · **업종코드 940306** · 공구 · 정산번호 · 지급일 · 리워드 · 세율 · 소득세 · 지방소득세), 합계(인원 · 리워드 · 소득세 · 지방소득세), 신고 · 납부 기한.

                    **권한:** SELLER · 자기 공구의 인플루언서만.

                    - 세율과 금액은 실제로 뗀 값(정산에 저장된 값 · AI-29 ③)입니다. 2027-01-01 지급분부터 2.2%.
                    - **실명 · 주민등록번호는 화면 응답에 없습니다** — 엑셀에만 있습니다.
                    - 그 달에 지급이 없으면 `rows` 가 비어 있습니다.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "한 달 자료", content = @Content(schema = @Schema(implementation = SellerTaxReportDto.WithholdingReport.class))),
            @ApiResponse(responseCode = "400", description = "month 형식 오류(YYYY-MM)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<SellerTaxReportDto.WithholdingReport> getWithholdingReport(
            @Parameter(description = "지급 월 YYYY-MM", example = "2027-01", required = true) java.time.YearMonth month);

    @Operation(summary = "원천세 신고 자료 엑셀 (파트너센터 13 W2 뒤)",
            description = """
                    **로그인 비밀번호를 다시 확인한 뒤에만** 받습니다 — `POST /v1/seller/auth/password-confirm` 의 토큰을 `X-Password-Confirm-Token` 헤더로.

                    **권한:** SELLER

                    - 열: 정산번호 · **실명(본인인증)** · **주민등록번호** · 업종코드 · 공구 · 지급일 · 리워드 · 세율 · 소득세 · 지방소득세. 맨 아래 합계 줄에 인원과 금액.
                    - 받은 사람 · 시각 · IP 를 기록합니다.
                    - 토큰이 없거나 지났으면 403 `SELLER_PASSWORD_CONFIRM_REQUIRED`.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx",
                    content = @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")),
            @ApiResponse(responseCode = "403", description = "비밀번호 확인 필요",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                            {"code": "SELLER_PASSWORD_CONFIRM_REQUIRED", "message": "비밀번호를 다시 확인해 주세요."}
                            """)))
    })
    ResponseEntity<byte[]> downloadWithholdingReport(
            @Parameter(description = "지급 월 YYYY-MM", example = "2027-01", required = true) java.time.YearMonth month,
            @Parameter(description = "비밀번호 다시 확인 토큰", in = io.swagger.v3.oas.annotations.enums.ParameterIn.HEADER,
                    name = "X-Password-Confirm-Token", required = true) String confirmToken,
            @Parameter(hidden = true) jakarta.servlet.http.HttpServletRequest request);

    @Operation(summary = "부가세 신고 자료 (파트너센터 13 V1)",
            description = """
                    기간의 매출(구매확정 기준)과 받은 세금계산서(AI-38 · 결정 7-43). 비밀번호를 다시 묻지 않습니다.

                    **권한:** SELLER

                    - `period` = `2027Q1`(3개월) · `2027H1`(반년) · `2027`(1년), 최근 2년까지(`availablePeriods`). 지나지 않은 기간은 어제까지(`closed=false`).
                    - **매출** = 구매확정된 주문에서 소비자가 낸 금액(배송비 포함) − 구매확정 뒤 환불, 결제수단별. 매출은 구매확정된 날, 환불은 환불한 날의 기간. 수수료와 리워드는 빼지 않습니다. 공급가액 = 합계 ÷ 1.1 버림.
                    - **받은 세금계산서** = 작성일자가 기간인 SHOWROOMZ 세금계산서 · 수정세금계산서(음수) · 인플루언서 세금계산서. 한 건도 없으면 빈 배열(화면은 표를 숨김).
                    - `hasSales=false` 면 「이 기간에는 판매한 내역이 없어요」 · [엑셀 다운로드] 비활성.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "부가세 자료", content = @Content(schema = @Schema(implementation = SellerTaxReportDto.VatReport.class))),
            @ApiResponse(responseCode = "400", description = "기간 형식 오류 · 2년보다 앞 · 아직 시작하지 않은 기간",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = """
                            {"code": "SETTLEMENT_REPORT_PERIOD_INVALID", "message": "기간을 확인해 주세요."}
                            """)))
    })
    ResponseEntity<SellerTaxReportDto.VatReport> getVatReport(
            @Parameter(description = "기간 — 2027Q1 · 2027H1 · 2027", example = "2027Q1", required = true) String period);

    @Operation(summary = "부가세 신고 자료 엑셀 (파트너센터 13 V2)",
            description = """
                    시트 3장 — ① 월별 · 결제수단별 합계(공급가액 · 세액) ② 주문별(주문번호 · 결제한 날 · 배송 완료한 날 · 구매확정된 날 · 결제수단 · 결제 금액 · 환불한 날 · 환불 금액) ③ 받은 세금계산서(서류 · 발행한 쪽 · 승인번호 · 작성일자 · 공급가액 · 세액).

                    소비자 이름과 연락처는 넣지 않습니다. 지나지 않은 기간이면 시트 맨 위에 「기간이 종료되지 않음」.
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx",
                    content = @Content(mediaType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")),
            @ApiResponse(responseCode = "400", description = "기간 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<byte[]> downloadVatReport(
            @Parameter(description = "기간 — 2027Q1 · 2027H1 · 2027", example = "2027Q1", required = true) String period);

    @Operation(summary = "정산 상세 (D1 ~ D5)",
            description = """
                    블록은 상태에 따라 **null** 이 됩니다 — FE 는 null 인 블록을 그리지 않습니다.

                    **권한:** SELLER — 남의 정산은 404(존재를 알리지 않는다)

                    | 블록 | 규칙 |
                    |---|---|
                    | `dates` | `payoutDueDate` · `paidAt` 은 **브랜드 행** 기준. `payoutBasis` — 정산 근거 문장(「자동 확정 10.06 + 3영업일 · 10.09 한글날 제외」) · 확정 전 null |
                    | `adjustment` | 조정 내역 — 협의가 없으면 null. 차례(`turn`) · 「내 · 상대 최신 제안」은 **나(브랜드) 기준**. 종료 뒤에도 이력으로 남는다 |
                    | `breakdown` | 브랜드 축 분해(계산 순서). `originalRewardAmount ≠ rewardAmount` 면 조정 합의로 바뀐 것. `platformFee.normalRate` — 베타 종료 후 정상 요율. `consumerDeliveryFee`(소비자 결제 배송비 — 브랜드 가산)는 §46 B-6 미결 행. `clawbacks` — 이전 회차 환불의 회수(없으면 []) |
                    | `payouts` | 지급 경로(브랜드 첫 행 · `label` 「우리」) · **확정 전에도 내린다** — `status` 는 `WAITING`(「확인 기간 후 지급」) · `HELD`(조정 협의 중 「보류 중」), 금액은 지금 계산값. 아래 「분배 행 상태」 |
                    | `payment` | 지급 정보 — 확정 전에는 지금 등록된 입금 계좌. 지시 후엔 지급 시점 계좌 스냅샷 · 지시 전엔 현재 등록 계좌(**뒤 6자리 노출**). `pgReference` 는 브랜드 행 지급 완료 뒤에만 |
                    | `taxDocuments` | SHOWROOMZ 발행 세금계산서(수수료 세금계산서 · 수정세금계산서) — 확정 시 생긴다 · 확정 전 null. 비사업자 인플루언서면 원천징수영수증(`WITHHOLDING_RECEIPT`) 줄도 있다 — 지급 완료 뒤 발급 전에는 `documentId = null`. `downloadable = true` 면 `[다운로드]` |
                    | `payoutFailure` | 내 몫 지급 실패 — 실패 시각 · 금액 · 사유 코드 · 라벨. 실패가 아니면 null |
                    | `payoutForecast` | 지급 예정일과 기준 문장(「자동 확정일 + 3영업일」). 날짜를 모르면 `date = null` · 지급 완료 · 실패면 null |
                    | `withholdingReportDueDate` | 원천세 신고 · 납부 기한 — 비사업자 인플루언서만. 지급 전이면 지급 예정일 기준 · 날짜를 모르면 null |
                    | `influencerTax` | 인플루언서 세무 표시값 — 「브랜드가 챙길 인플루언서 증빙은 없습니다」 |
                    | `cashReceipt` | 인플루언서 현금영수증(간이과세 · 세금계산서 발급 불가) — 인플루언서 몫 지급 완료 후만 · `submitDueDate`(제출 기한) · `submitOverdue`(「미제출」) |
                    | `claimShipping` | 반품 · 교환 배송비 — 분해 밖 · 표시 전용(소비자 부담 · 브랜드 부담) |
                    | `items` · `itemTotalCount` | 명세 미리보기 5건(주문번호 내림차순) · 전체는 `/items` |
                    | `actions` | 아래 |

                    **분배 행 상태(`payouts[].status` · `statusLabel`)**
                    - 지급 실패는 누구 행이든 `FAILED`(「지급 실패 · 재지급 예정」)로 보인다 — 정산 상태는 **내 몫이 실패일 때만** `PAYOUT_FAILED`(2026-12-20) · 사유는 `payoutFailure`
                    - 지급 처리 중(`REQUESTED`)도 「지급 예정」으로 보인다
                    - 인플루언서 행 보류(`BLOCKED`) — 사업자는 「발행 확인 후 지급」, 비사업자는 「지급 예정」

                    **버튼 `actions`**

                    | 필드 | 조건 |
                    |---|---|
                    | `canRequestAdjustment` | 정산 확인 중 ∧ 마감 전 ∧ 협의 없음 — [정산 조정 요청] |
                    | `canRespondAdjustment` | 조정 협의의 내 차례(`MY_TURN` · `OPEN_FLOOR`) — [연결·소통에서 응답] |
                    | `canDownloadStatement` | 확정 후 — [전체 명세 다운로드] |
                    | `canDownloadTaxInvoice` | 수수료 세금계산서 발행본 등록 후 |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "정산 상세",
                    content = @Content(schema = @Schema(implementation = SellerSettlementDto.Detail.class), examples = {
                            @ExampleObject(name = "지급 예정", summary = "자동 확정 → 10.12 지급 예정 · 세금계산서 발행 대기", value = DETAIL_SCHEDULED),
                            @ExampleObject(name = "조정 협의", summary = "인플루언서 다른 금액 제안 → 내 응답 필요 · 분배 · 지급 정보 null", value = DETAIL_ADJUSTING)
                    })),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<SellerSettlementDto.Detail> getSettlement(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId);

    @Operation(summary = "정산 명세 (전체 · 페이지)",
            description = """
                    명세(주문 항목 1행) — 주문번호 내림차순 · **상태 무관**하게 열립니다(확정 전에도). 소비자 이름은 마스킹입니다.

                    **권한:** SELLER

                    - `status` — `CONFIRMED`(구매확정) · `PARTIAL_RETURNED`(부분 반품 — 「확정 1/2」처럼 `settledQuantity/quantity` 병기) · `RETURNED` · `CANCELLED` · `DELIVERY_EXCEPTION`
                    - `settledAmount` = 단가 × 반영 수량 · `rewardRate` 는 % 값(10.0 = 10%)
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
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<PageResponse<SellerSettlementDto.Item>> getItems(
            @Parameter(description = "정산 id", example = "26", required = true) Long settlementId,
            PagingRequest pagingRequest);

    @Operation(summary = "전체 명세 다운로드 (xlsx)",
            description = """
                    파일명 `정산명세_{정산번호}.xlsx`(`Content-Disposition: attachment; filename*=UTF-8''…`).

                    **권한:** SELLER

                    **열** — 정산번호 · 주문번호 · 하위주문번호 · 주문자(마스킹) · 상품 · 옵션 · 수량 · 반영 수량 · 단가 · 결제금액 · 상태 · 정산 반영액 ·
                    리워드율 · 리워드 + 합계 행(확정 거래액 · 항목 리워드 합계 · 합의 후 리워드).

                    **확정 후만** — 정산 확인 중 · 조정 협의면 409 `SETTLEMENT_STATEMENT_NOT_READY`(`actions.canDownloadStatement` 와 같은 조건 · 세 서피스 공통).
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "xlsx", content = @Content(mediaType = XLSX)),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드의 정산 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "확정 전 (`SETTLEMENT_STATEMENT_NOT_READY`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_STATEMENT_NOT_READY)))
    })
    ResponseEntity<byte[]> downloadItems(@Parameter(description = "정산 id", example = "26", required = true) Long settlementId);

    @Operation(summary = "SHOWROOMZ 발행 세금계산서 다운로드 (PDF)",
            description = """
                    상세 `taxDocuments[].downloadable = true` 인 문서(수수료 세금계산서 · 수정세금계산서 — 운영팀이 발행본을 등록한 뒤)의 PDF 바이트 스트림입니다.

                    **권한:** SELLER

                    - 발행 전(`PENDING_ISSUE`)이면 409 `SETTLEMENT_TAX_INVOICE_NOT_ISSUED`
                    - 다른 정산의 문서 · 수수료 세금계산서가 아닌 문서면 404
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "PDF", content = @Content(mediaType = "application/pdf")),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드 · 다른 정산의 문서 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "발행 전 (`SETTLEMENT_TAX_INVOICE_NOT_ISSUED`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_TAX_INVOICE_NOT_ISSUED)))
    })
    ResponseEntity<byte[]> downloadTaxDocument(
            @Parameter(description = "정산 id", example = "25", required = true) Long settlementId,
            @Parameter(description = "문서 id — taxDocuments[].documentId", example = "62", required = true) Long documentId,
            @Parameter(description = "비밀번호 다시 확인 토큰(`POST /v1/seller/auth/password-confirm`) — **원천징수영수증만 필수**(AI-35). "
                    + "없거나 지났으면 403 `SELLER_PASSWORD_CONFIRM_REQUIRED`. 다른 문서는 보내지 않아도 된다",
                    in = io.swagger.v3.oas.annotations.enums.ParameterIn.HEADER, name = "X-Password-Confirm-Token") String confirmToken,
            @Parameter(hidden = true) jakarta.servlet.http.HttpServletRequest request);

    @Operation(summary = "인플루언서 현금영수증 파일 다운로드",
            description = """
                    간이과세자(세금계산서 발급 불가) 인플루언서가 브랜드 사업자번호 앞으로 발급해 올린 **지출증빙용 현금영수증** 파일입니다(2026-12-10).
                    `Content-Type` 은 올린 파일 그대로(PDF · JPEG · PNG). 상세 `cashReceipt.attachmentName = null` 이면 버튼을 그리지 않습니다.

                    **권한:** SELLER
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "파일", content = {@Content(mediaType = "application/pdf"),
                    @Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png")}),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드 · 첨부 없음 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND)))
    })
    ResponseEntity<byte[]> downloadCashReceipt(
            @Parameter(description = "정산 id", example = "31", required = true) Long settlementId);

    @Operation(summary = "인플루언서 현금영수증 확인",
            description = """
                    인플루언서가 올린 현금영수증을 **브랜드가 확인**합니다(2026-12-10 · 세금계산서의 운영팀 확인과 주체가 다름). 인플루언서 몫은
                    이미 지급됐고(1220 S-1), 확인은 정산 상태를 바꾸지 않습니다.

                    **권한:** SELLER

                    확인하지 않아도 제출일(비영업일이면 다음 영업일) + **2영업일 끝**까지 반려가 없으면 자동 확인됩니다(`cashReceipt.autoConfirmAt` · 주말 · 공휴일 제외).

                    | 검사 | 결과 |
                    |---|---|
                    | 다른 브랜드 정산 | 404 `SETTLEMENT_NOT_FOUND` |
                    | 현금영수증 증빙 정산이 아님 | 409 `SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED` |
                    | 확인 대기(`SUBMITTED`)가 아님 · 그 사이 자동 확인 | 409 `SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED` |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "확인 — 갱신된 카드(status = VERIFIED · confirmedBy = BRAND)",
                    content = @Content(schema = @Schema(implementation = SellerSettlementDto.CashReceipt.class))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "현금영수증 정산 아님 · 확인 대기 아님",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<SellerSettlementDto.CashReceipt> confirmCashReceipt(
            @Parameter(description = "정산 id", example = "31", required = true) Long settlementId);

    @Operation(summary = "인플루언서 현금영수증 반려",
            description = """
                    인플루언서가 올린 현금영수증을 사유와 함께 반려합니다 — 사유는 스튜디오 카드에 그대로 보이고, 인플루언서가 새 파일로 다시 올리면 자동 확인
                    기한(제출일 + 2영업일)이 다시 시작됩니다.

                    **권한:** SELLER

                    | 검사 | 결과 |
                    |---|---|
                    | 사유 없음 · 500자 초과 | 400 `INVALID_INPUT` |
                    | 다른 브랜드 정산 | 404 `SETTLEMENT_NOT_FOUND` |
                    | 현금영수증 증빙 정산이 아님 | 409 `SETTLEMENT_CASH_RECEIPT_NOT_REQUIRED` |
                    | 확인 대기(`SUBMITTED`)가 아님 · 그 사이 자동 확인 | 409 `SETTLEMENT_TAX_DOCUMENT_STATE_CHANGED` |
                    """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "반려 — 갱신된 카드(status = REJECTED)",
                    content = @Content(schema = @Schema(implementation = SellerSettlementDto.CashReceipt.class))),
            @ApiResponse(responseCode = "400", description = "사유 없음 · 500자 초과 (`INVALID_INPUT`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_INVALID_INPUT))),
            @ApiResponse(responseCode = "401", description = "인증 실패",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_UNAUTHORIZED))),
            @ApiResponse(responseCode = "403", description = "판매자 권한 없음",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_FORBIDDEN))),
            @ApiResponse(responseCode = "404", description = "없음 · 다른 브랜드 (`SETTLEMENT_NOT_FOUND`)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class), examples = @ExampleObject(value = ERR_SETTLEMENT_NOT_FOUND))),
            @ApiResponse(responseCode = "409", description = "현금영수증 정산 아님 · 확인 대기 아님",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    ResponseEntity<SellerSettlementDto.CashReceipt> rejectCashReceipt(
            @Parameter(description = "정산 id", example = "31", required = true) Long settlementId,
            SellerSettlementDto.CashReceiptRejectRequest request);
}
