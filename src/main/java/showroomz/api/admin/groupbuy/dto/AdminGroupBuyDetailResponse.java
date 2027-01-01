package showroomz.api.admin.groupbuy.dto;

import showroomz.api.common.sanction.SanctionHoldView;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.domain.groupbuy.type.AdminSuspensionKind;
import showroomz.domain.groupbuy.type.ChangeRequestType;
import showroomz.domain.groupbuy.type.EmergencySuspensionReason;
import showroomz.domain.groupbuy.type.ExtensionRequestStatus;
import showroomz.domain.groupbuy.type.FulfillmentResult;
import showroomz.domain.groupbuy.type.GroupBuyActorType;
import showroomz.domain.groupbuy.type.GroupBuyCloseType;
import showroomz.domain.groupbuy.type.GroupBuyIssueType;
import showroomz.domain.groupbuy.type.GroupBuyPostStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.groupbuy.type.GroupBuyTone;
import showroomz.domain.groupbuy.type.SuspensionReasonClause;
import showroomz.domain.groupbuy.service.port.GroupBuySettlementGateway.SettlementStage;
import showroomz.domain.settlement.type.SettlementTone;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 어드민 공구 상세 — 상세 13종(B1~B6)과 모달(M1~M7)의 배경이 <b>이 응답 하나</b>를 쓴다(32 설계 4절).
 *
 * <p>서버는 {@code viewPhase} 같은 값을 만들지 않는다 — 상태 × 사실 테이블 조합으로 FE가 화면을 고른다. 시안에 없는
 * 조합(준비중 미제출·반려 · 준비완료 · 정산완료 · 조기 마감 종결)에서도 값은 나온다.
 *
 * <p><b>판단 근거 숫자는 포트에서 오고, 없으면 null이다</b>(0-7) — 판정 화면에서 거짓 0은 오판으로 직행한다.
 */
@Schema(description = "어드민 공구 상세")
public record AdminGroupBuyDetailResponse(
        Summary groupBuy,
        Timeline timeline,
        Brand brand,
        CreatorRef creator,
        ContractRef contract,
        List<Item> items,
        FixedFee fixedFee,
        @Schema(description = "준비 게이트 3개 — PREPARING · READY에서만", nullable = true) Readiness readiness,
        @Schema(description = "오픈 승인 대기(게시물 PENDING)일 때만", nullable = true) OpenReview openReview,
        Post post,
        @Schema(description = "판매 중·중단 예정 = LIVE · 정산 완료 = SETTLED · 그 밖은 null. 판매 포트가 비면 항상 null",
                nullable = true) Sales sales,
        @Schema(description = "검토 중(PENDING) 중단·조기 마감 요청", nullable = true) ActiveRequest activeRequest,
        @Schema(description = "기간 연장 — 조회 카드. 어드민은 판정하지 않는다(§32-4)", nullable = true) Extension extension,
        @Schema(description = "진행 중(NOTICED) 운영자 중단 통지", nullable = true) AdminSuspension adminSuspension,
        @Schema(description = "종료·정산 완료", nullable = true) AfterEnd afterEnd,
        @Schema(description = "중단 · 조기 마감 종료", nullable = true) Closure closure,
        Permissions permissions,
        @Schema(description = "처리 이력 — 최신순. 전량 + 게시물 수정 합성 행") List<HistoryEntry> history,
        Navigation navigation,

        @Schema(description = "정지 보류 보조 배지 — 내 정지(MINE · 경고) · 상대 사정(COUNTERPARTY · 중립). 없으면 null(1017 설계서 8-4 · 8-5)", nullable = true)
        SanctionHoldView sanctionHold,

        @Schema(description = "계약 해지 요청(68 계획 · AG-12) — 처리 대기(준비 완료 공구) 또는 처리됨(해지된 공구)의 마지막 요청. 없으면 null", nullable = true)
        ContractTermination contractTermination
) {

    @Schema(name = "AdminGroupBuyContractTermination", description = "계약 해지 요청 카드 — 요청일 · 사유 · 계약 링크")
    public record ContractTermination(
            @Schema(description = "PENDING(처리 대기) · HANDLED(해지함) · REJECTED(반려)", example = "PENDING") String status,
            @Schema(description = "요청한 쪽 — SELLER · CREATOR. 요청 없이 운영팀이 해지했으면 null", nullable = true, example = "SELLER") String requesterType,
            @Schema(description = "요청한 쪽 이름", nullable = true, example = "글로우랩") String requesterName,
            @Schema(description = "사유", example = "상대방 계약 위반") String reasonLabel,
            @Schema(description = "사유 메모", nullable = true) String memo,
            @Schema(description = "요청 시각", nullable = true) LocalDateTime requestedAt,
            @Schema(description = "처리 기한 — 접수 + 3영업일과 공구 시작 중 빠른 쪽 · 처리 대기만", nullable = true) LocalDateTime dueAt,
            @Schema(description = "상대방 동의를 확인하고 처리한 시각 — 처리된 요청만", nullable = true) LocalDateTime consentConfirmedAt,
            @Schema(description = "처리한 운영자", nullable = true, example = "김운영") String processedByName,
            @Schema(description = "계약 화면 링크", example = "/admin/contracts/12") String contractLink) {
    }

    public record Summary(
            Long groupBuyId,
            @Schema(example = "GB-20260814-041") String groupBuyNumber,
            String title,
            GroupBuyStatus status,
            String statusLabel,
            GroupBuyTone statusTone,
            LocalDateTime createdAt,
            @Schema(nullable = true) LocalDateTime readyAt,
            @Schema(nullable = true) LocalDateTime openedAt,
            @Schema(nullable = true) LocalDateTime endedAt,
            @Schema(nullable = true) GroupBuyCloseType closeType,
            @Schema(nullable = true) String closeTypeLabel,
            @Schema(nullable = true) LocalDateTime settledAt
    ) {
    }

    public record Timeline(
            LocalDateTime startAt,
            LocalDateTime endAt,
            @Schema(description = "계약 원래 종료 — 연장 전 값") LocalDateTime originalEndAt,
            int totalDays,
            int elapsedDays,
            @Schema(nullable = true) Integer daysUntilStart,
            @Schema(nullable = true) Integer daysUntilEnd,
            @Schema(description = "시작 시각이 지난 준비 중 — 승인하면 다음 tick에 단축된 기간으로 바로 열린다") boolean startOverdue
    ) {
    }

    public record Brand(Long marketId, String name,
                        @Schema(description = "브랜드-인플루언서 PAIR 스레드", nullable = true) Long pairThreadId) {
    }

    public record CreatorRef(Long creatorId, String name,
                             @Schema(description = "쇼룸 계정 — URL은 FE가 만든다", example = "minjae") String accountId) {
    }

    public record ContractRef(Long contractId, String contractNumber, @Schema(nullable = true) LocalDateTime concludedAt,
                              @Schema(description = "체결 서명자 — 양측 중 나중에 서명한 쪽의 표시명(인플루언서는 쇼룸명, 브랜드는 "
                                      + "브랜드명). 이력 맨 아래 「계약 성립 · concludedAt · 서명자」 줄은 FE 가 그린다. "
                                      + "서명 시각이 없으면 null", example = "뷰티 소연", nullable = true)
                              String concludedSignerName) {
    }

    public record Item(
            Long productId,
            String productName,
            Integer regularPrice,
            Integer groupBuyPrice,
            BigDecimal rewardRate,
            @Schema(nullable = true) Long expectedUnitReward,
            @Schema(description = "최소 준비 물량 — 옵션별 최소 물량의 합계. B4 소진율의 분모") Integer minQuantity,
            @Schema(description = "옵션별 판매가·최소 준비 물량") List<ItemOption> options
    ) {
    }

    public record ItemOption(
            @Schema(nullable = true) Long variantId,
            @Schema(nullable = true) String variantName,
            @Schema(description = "옵션 판매가 = 공구가 + 옵션가", nullable = true) Integer salePrice,
            @Schema(description = "옵션별 최소 준비 물량") Integer minQuantity,
            @Schema(description = "옵션 개당 리워드(원) = 계약에 적은 금액(%로 서명한 계약은 ⌊옵션 판매가 × 리워드율 ÷ 100⌋) — 정산(주문 단가 × 리워드율) · 계약서 PDF와 같은 계산. 옵션가가 있으면 상품 개당 리워드와 다르다", nullable = true) Long unitReward
    ) {
    }

    public record FixedFee(
            @Schema(nullable = true) Integer amount,
            @Schema(nullable = true) FixedFeeTrigger trigger,
            @Schema(nullable = true) String triggerLabel,
            @Schema(description = "3서피스 문자 단위 동일 표준 표기(§29-9). 지급 여부는 내리지 않는다", nullable = true)
            String displayText
    ) {
    }

    public record Readiness(List<Gate> gates) {
    }

    public record Gate(
            GateKey key,
            @Schema(description = "채울 주체") GroupBuyActorType actorType,
            boolean done,
            @Schema(nullable = true) LocalDateTime doneAt,
            @Schema(description = "브랜드명 · 쇼룸명 · 운영자 실명", nullable = true) String doneByName,
            GateState state,
            @Schema(description = "MY_TURN만 WARNING(§29-4 「내 차례인 줄만 경고 톤」)") GroupBuyTone tone
    ) {
    }

    public enum GateKey {
        STOCK_CONFIRMED, POST_SUBMITTED, OPEN_APPROVED
    }

    public enum GateState {
        DONE, WAITING,
        /** 반려 후 재등록 대기 */
        REJECTED,
        /** 운영자 차례 — 오픈 승인 */
        MY_TURN
    }

    /** 「SLA 영업일 3일 · 기한 08.19 (D-2)」와 시작일을 한 블록에 싣는다 — 승인이 늦으면 공구가 열리지 않는다(§32-2). */
    public record OpenReview(
            LocalDateTime submittedAt,
            int slaBusinessDays,
            LocalDateTime dueAt,
            @Schema(description = "지났으면 음수") long daysLeft,
            LocalDateTime startAt,
            @Schema(description = "기한 지남 — 표시만 한다. 자동 처리 없음(§33-1 #1)") boolean overdue
    ) {
    }

    public record Post(
            GroupBuyPostStatus status,
            String statusLabel,
            GroupBuyTone statusTone,
            @Schema(description = "POST-GB-{제출일}-{post_id} — 표시 전용 파생값", nullable = true) String postNumber,
            @Schema(description = "원문 전체 — 요약·잘라내기 없음", nullable = true) String title,
            @Schema(nullable = true) String content,
            @Schema(description = "소비자 앱에 실제로 붙는 대가관계 표시 — 심사 기준 「대가관계 표시 훼손」 판정용") String disclosureText,
            @Schema(nullable = true) LocalDateTime submittedAt,
            @Schema(nullable = true) LocalDateTime reviewedAt,
            @Schema(nullable = true) String reviewedByName,
            @Schema(nullable = true) LocalDateTime lastEditedAt,
            @Schema(description = "승인 후 수정 횟수") long editCount,
            @Schema(description = "최신 판본 — 노출 중지 해제 요청에 그대로 돌려준다", nullable = true) Integer latestRevisionNo,
            @Schema(description = "반려 — 승인된 게시물에는 내리지 않는다(과거 반려는 이력에 있다)", nullable = true)
            Rejection rejection,
            @Schema(nullable = true) Hidden hidden,
            @Schema(description = "종료로 내려간 게시물 — COMPLETED · EARLY_CLOSED · SUSPENDED", nullable = true)
            GroupBuyCloseType closedBy
    ) {
    }

    public record Rejection(
            String code,
            @Schema(nullable = true) String label,
            @Schema(description = "심사 축 — AD_LAW · CONTRACT_MISMATCH · DISCLOSURE · ETC", nullable = true) String axis,
            @Schema(nullable = true) String axisLabel,
            String detail,
            LocalDateTime rejectedAt,
            @Schema(nullable = true) String rejectedByName
    ) {
    }

    public record Hidden(
            String code,
            @Schema(nullable = true) String label,
            String detail,
            LocalDateTime hiddenAt,
            @Schema(nullable = true) String hiddenByName,
            @Schema(description = "노출 중지 경과일 — 양끝 포함") int hiddenDays,
            @Schema(description = "노출 중지 당시 판본", nullable = true) Integer revisionNo,
            @Schema(description = "노출 중지 이후 주문 — 판매 포트가 비면 null(0이 아니다)", nullable = true) Long ordersSinceHidden,
            @Schema(description = "노출 중지 뒤 고친 시각 — 고치지 않았거나 유지로 끝났으면 null", example = "2026-08-17T10:05:00", nullable = true)
            LocalDateTime fixedAt,
            @Schema(description = "운영자 확인 기한 — 고친 날 + 3영업일 23:59:59", example = "2026-08-20T23:59:59", nullable = true)
            LocalDateTime dueAt,
            @Schema(description = "확인 기한이 지났는가", example = "false") boolean overdue
    ) {
    }

    public record Sales(
            SalesBasis basis,
            int orderCount,
            long amount,
            long rewardAmount,
            List<ItemQuantity> itemQuantities,
            @Schema(description = "판매 수량 합(68 계획 · AG-28)", example = "163") int quantity,
            @Schema(description = "오늘 주문 수(한국 시각) — 판매 중만", nullable = true, example = "8") Long todayOrderCount,
            @Schema(description = "날짜별 주문 수 — 판매 시작일부터 오늘 또는 끝난 날까지, 주문이 없는 날은 0") List<DailyOrders> dailyOrders,
            @Schema(description = "상품별 판매 — 계약 상품 순서") List<ProductSales> products
    ) {
    }

    @Schema(name = "AdminGroupBuyDailyOrders")
    public record DailyOrders(java.time.LocalDate date, @Schema(example = "31") long orderCount) {
    }

    @Schema(name = "AdminGroupBuyProductSales")
    public record ProductSales(
            Long productId,
            @Schema(example = "비타민 C 세럼 20ml") String productName,
            @Schema(example = "25600") Integer groupBuyPrice,
            @Schema(description = "판매 수량 — 취소 · 반품 반영", example = "163") int quantity,
            @Schema(description = "계약의 최소 준비 물량", nullable = true, example = "300") Integer minQuantity,
            @Schema(description = "판매 금액 — 주문 단가(옵션가 포함) × 수량", example = "4172800") long amount,
            @Schema(description = "남은 재고 — 계약 옵션의 지금 재고 합(같은 상품의 다른 공구와 공유)", example = "137") int remainingStock,
            @Schema(description = "모두 팔림 — 남은 재고가 0", example = "false") boolean soldOut) {
    }

    public enum SalesBasis {
        /** 판매 중 · 중단 예정 */
        LIVE,
        /** 종료(정산 전) — 남은 주문의 취소 · 반품으로 바뀔 수 있다 */
        ENDED,
        /** 중단 */
        SUSPENDED,
        SETTLED
    }

    public record ItemQuantity(Long productId, int quantity) {
    }

    public record ActiveRequest(
            Long requestId,
            ChangeRequestType type,
            String typeLabel,
            GroupBuyActorType requesterType,
            String requesterName,
            String reasonCode,
            @Schema(nullable = true) String reasonLabel,
            @Schema(description = "운영자에게 쓴 메모 — 인플루언서 요청 메모도 그대로 내린다", nullable = true) String memo,
            @Schema(description = "요청 시점 상태 — M2 경고문 분기") GroupBuyStatus statusAtRequest,
            LocalDateTime requestedAt,
            @Schema(description = "검토 경과 — 변경 요청 화면과 같은 표기(18h · 2일 3h)", example = "5일 2h") String elapsed,
            @Schema(description = "검토 기한 — 요청 + 3영업일 23:59:59") LocalDateTime dueAt,
            @Schema(description = "기한이 지났는가", example = "false") boolean overdue,
            DecisionBasis decisionBasis
    ) {
    }

    /**
     * 판단 근거(32 설계 4-5). 요청 유형마다 채우는 칸이 다르다 — SUSPEND는 요청 후 증가분·CS 문의, EARLY_CLOSE는
     * 소진율·품절 문의. <b>포트가 비면 null이다</b> — 부분 합을 전체 합처럼 내리지 않는다.
     */
    public record DecisionBasis(
            @Schema(description = "SUSPEND · 요청 시점 주문", nullable = true) Integer ordersAtRequest,
            @Schema(nullable = true) Integer ordersNow,
            @Schema(description = "SUSPEND · 요청 후 증가분 — 둘 중 하나라도 모르면 null", nullable = true) Integer ordersSinceRequest,
            @Schema(nullable = true) Integer quantityNow,
            @Schema(nullable = true) Long amountNow,
            @Schema(description = "SUSPEND · 요청 후 CS 문의", nullable = true) Inquiries inquiries,
            @Schema(description = "EARLY_CLOSE · 준비 물량 = 판매 수량 + 계약 옵션의 현재 재고(같은 상품의 다른 공구와 공유). "
                    + "판매 수량을 모르면 null", nullable = true) Integer preparedQuantity,
            @Schema(description = "EARLY_CLOSE · 소진율(%)", nullable = true) Integer sellThroughRate,
            @Schema(description = "EARLY_CLOSE · 요청 후 재입고 문의", nullable = true) Long soldOutInquiriesSinceRequest,
            @Schema(description = "EARLY_CLOSE · 현재 종료 예정", nullable = true) LocalDateTime originalEndAt,
            @Schema(description = "EARLY_CLOSE · 승인하면 누르는 시각이 종료 시각이다", nullable = true) Boolean endsImmediatelyIfApproved,
            @Schema(description = "SUSPEND · 요청 뒤 들어온 상품 문의만(68 계획 · AG-28) — `inquiries.total`은 1:1 문의를 더한 값이다", nullable = true)
            ProductInquiries productInquiries
    ) {
    }

    @Schema(name = "AdminGroupBuyProductInquiries")
    public record ProductInquiries(
            @Schema(example = "9") long count,
            @Schema(description = "최근 3건") List<ProductInquiryPreview> latest) {
    }

    @Schema(name = "AdminGroupBuyProductInquiryPreview")
    public record ProductInquiryPreview(Long inquiryId, LocalDateTime createdAt,
                                        @Schema(example = "세럼이 두 층으로 나뉘어 있는데 원래 이런가요?") String content) {
    }

    public record Inquiries(
            @Schema(description = "상품 문의 + 1:1 문의 — 1:1 쪽을 모르면 null", nullable = true) Long total,
            @Schema(description = "하자 관련 — 문의 유형에 하자 분류가 없어 항상 null", nullable = true) Long defectRelated
    ) {
    }

    public record Extension(
            ExtensionRequestStatus status,
            int days,
            @Schema(nullable = true) String reason,
            LocalDateTime beforeEndAt,
            LocalDateTime afterEndAt,
            int beforeTotalDays,
            int afterTotalDays,
            LocalDateTime requestedAt,
            @Schema(description = "인플루언서 응답 기한 = 현재 종료 시각") LocalDateTime respondDeadlineAt,
            @Schema(nullable = true) LocalDateTime respondedAt,
            @Schema(nullable = true) GroupBuyActorType responseActorType,
            @Schema(nullable = true) String rejectReasonCode,
            @Schema(nullable = true) String rejectReasonLabel,
            @Schema(description = "「브랜드에게 남길 메모」 — 분쟁 경위", nullable = true) String rejectMemo
    ) {
    }

    public record AdminSuspension(
            Long adminSuspensionId,
            AdminSuspensionKind kind,
            @Schema(nullable = true) SuspensionReasonClause clause,
            @Schema(nullable = true) String clauseLabel,
            String noticeBody,
            LocalDateTime noticedAt,
            @Schema(nullable = true) String noticedByName,
            @Schema(description = "통지 후 경과일", example = "3") int elapsedDays,
            LocalDateTime executeScheduledAt,
            LocalDateTime appealDeadlineAt,
            @Schema(description = "통지 시점 게시물 판본 — post.latestRevisionNo와 다르면 통지 후 수정됐다", nullable = true)
            Integer noticeRevisionNo,
            @Schema(description = "통지 후 증가분 — 판매 포트가 비면 null", nullable = true) SalesSinceNotice salesSinceNotice,
            @Schema(description = "브랜드 의견 — 미제출이면 null", nullable = true) Appeal appeal,
            @Schema(description = "의견 제출 기한 지남 — 미제출이어도 운영자가 최종 판정한다(제17조④)") boolean appealDeadlinePassed,
            @Schema(description = "인플루언서 의견 — 운영팀 채널 예고 카드 뒤 답글(1021 기-21 · B2c 「인플루언서 의견: 미제출 · 운영팀 채널로 접수」). "
                    + "카드가 없는 옛 통지면 null", nullable = true) ChannelOpinion creatorOpinion
    ) {
    }

    @Schema(description = "운영팀 채널로 받은 의견")
    public record ChannelOpinion(
            @Schema(description = "인플루언서 운영팀 채널") Long threadId,
            @Schema(description = "예고 카드 메시지") Long cardMessageId,
            @Schema(description = "카드 뒤 인플루언서가 남긴 메시지 수 — 0이면 「미제출」", example = "0") long replyCount) {
    }

    public record SalesSinceNotice(int orders, long amount) {
    }

    public record Appeal(String content, LocalDateTime submittedAt,
                         @Schema(description = "의견 제출자 셀러 계정 이름 — 브랜드 명의와 다르다", nullable = true)
                         String submittedByName,
                         @Schema(description = "업로드 완료 첨부만. URL은 클릭 시 발급한다") List<AppealAttachment> attachments) {
    }

    public record AppealAttachment(Long attachmentId, String name, String contentType, long sizeBytes) {
    }

    public record AfterEnd(
            @Schema(description = "**폐기(2026-10-06) — 항상 null.** 계약 이행 확인이 없어졌다. 종료 후 화면은 orderClosure 로 그린다", nullable = true, deprecated = true) Fulfillment fulfillment,
            @Schema(description = "종료·정산 완료만", nullable = true) Settlement settlement,
            @Schema(description = "판매 포트가 비면 null", nullable = true) OrderClosure orderClosure,
            @Schema(description = "**폐기(2026-10-06)** — 이슈는 정산 조정 요청으로만 열린다(정산 조정 스레드는 어드민 20b 이슈 탭). "
                    + "기존 행이 있으면 그대로 내린다", nullable = true, deprecated = true) OpenIssue openIssue
    ) {
    }

    /**
     * 방향으로 이름 짓는다 — 운영자에게는 「나」가 없다(4-8 ①). 확인 전이면 해당 방향이 null이고 대상 의무는
     * {@code targets}가 항상 내린다.
     */
    public record Fulfillment(
            @Schema(description = "브랜드가 인플루언서의 콘텐츠 의무를 확인한 결과", nullable = true) FulfillmentCheck brandToCreator,
            @Schema(description = "인플루언서가 브랜드의 주문·배송 의무를 확인한 결과", nullable = true) FulfillmentCheck creatorToBrand,
            FulfillmentTargets targets,
            @Schema(nullable = true) LocalDateTime dueAt,
            boolean duePassed,
            @Schema(description = "false면 「무응답은 이행으로 처리됩니다」 문구를 쓰면 안 된다") boolean autoConfirmOnTimeout,
            @Schema(description = "미이행 3자 스레드", nullable = true) Long threadId,
            @Schema(description = "양측 동의 종료 — 미이행 행은 그대로 UNFULFILLED다(불가역)", nullable = true) LocalDateTime agreedAt,
            @Schema(description = "당사자 합의 문장 — 운영자 판정이 아니다", nullable = true) String resolutionNote,
            @Schema(description = "정산 보류 해제(정산 관리)", nullable = true) LocalDateTime resolvedAt,
            boolean onHold
    ) {
    }

    public record FulfillmentCheck(
            FulfillmentResult result,
            @Schema(nullable = true) String reason,
            LocalDateTime checkedAt,
            @Schema(description = "자동 이행이면 null", nullable = true) String checkedByName,
            @Schema(description = "무응답 → 자동 이행 — 반드시 그 사실을 적는다(§32-6)") boolean auto
    ) {
    }

    public record FulfillmentTargets(Target brandToCreator, Target creatorToBrand) {
    }

    public record Target(
            List<FulfillmentDuty> duties,
            @Schema(nullable = true) ContentCounts counts
    ) {
    }

    public record ContentCounts(Integer feed, Integer reels, Integer story) {
    }

    public record Settlement(
            SettlementStage stage,
            @Schema(description = "PORT(정산 모듈) · DERIVED(공구 상태에서 파생 — 중간 단계를 확정값처럼 그리지 않는다)")
            String stageSource,
            @Schema(description = "정산이 아직 안 되는 사유 — 사유가 둘이면 카드도 둘(§32-6). "
                    + "UNCLOSED_ORDERS · FULFILLMENT_PENDING · FULFILLMENT_DISPUTE · CLOSURE_UNKNOWN")
            List<SettlementBlocker> blockers,
            @Schema(nullable = true) Watch watch,
            Preview preview,
            @Schema(description = "정산 — 정산 상세로 가는 키(58 계획 5-23). 정산이 아직 없으면 null", example = "88", nullable = true)
            Long settlementId,
            @Schema(description = "정산번호 — 정산이 아직 없으면 null", example = "STL-2609-006", nullable = true)
            String settlementNumber,
            @Schema(description = "단계 라벨 — 정산이 있으면 정산 상태(정산 확인 중 · 조정 협의 · 지급 예정 · 지급 완료 · 지급 실패), "
                    + "없으면 「정산 대기」", example = "정산 확인 중") String stageLabel,
            @Schema(description = "단계 톤 — 정산이 있으면 정산 상태의 톤(정산 목록과 같은 값), 없으면 NEUTRAL", example = "INFO")
            SettlementTone stageTone
    ) {
    }

    public enum SettlementBlocker {
        /** 정산 선행 조건 미충족 — 보류가 아니다 */
        UNCLOSED_ORDERS,
        /** 한쪽이라도 이행 확인 전 */
        FULFILLMENT_PENDING,
        /** 정산 보류 — 미이행 ∧ 보류 해제 전 */
        FULFILLMENT_DISPUTE,
        /** 판매 포트가 비어 미종결을 알 수 없다 — 판정 불가 */
        CLOSURE_UNKNOWN
    }

    public record Watch(LocalDate dueAt, long elapsedDays, boolean reached) {
    }

    /** 리워드는 확정 대기 — 잠정 금액을 쓰지 않는다(§32-6). {@code rewardAmount}는 항상 null. */
    public record Preview(
            @Schema(description = "취소·반품 반영 매출 — 판매 포트가 비면 null", nullable = true) Long provisionalSalesAmount,
            @Schema(description = "리워드율(%) — %로 서명한 계약만. 1개당 금액으로 적은 계약은 []") List<BigDecimal> rewardRates,
            @Schema(description = "1개당 리워드(원) — 1개당 금액으로 적은 계약만. 작은 순 · 중복 없음. %로 서명한 계약은 []") List<Long> unitRewards,
            @Schema(nullable = true) Long rewardAmount
    ) {
    }

    /** 미종결은 단계별로, 종결은 경로별로 쪼갠다 — 둘 다 판매 모듈(주문 관리)이 판정한 숫자를 그대로 싣는다(§29-11). */
    public record OrderClosure(
            int totalCount,
            int closedCount,
            int unclosedCount,
            List<UnclosedStage> unclosed,
            @Schema(description = "종료 중 구매확정 — B5 「구매확정」. 반품·교환 거절 확정도 즉시 구매확정이라 여기 센다. 판매 모듈이 모르면 null",
                    nullable = true)
            Integer purchaseConfirmedCount,
            @Schema(description = "종료 중 환불(결제 후 취소) — B5 「환불」. 판매 모듈이 모르면 null", nullable = true)
            Integer refundedCount,
            @Schema(description = "주문 완료 시각 — 정산 상세 ordersClosedAt 과 같은 값. 정산이 아직 없으면 null",
                    example = "2026-09-04T15:00:00Z", nullable = true)
            LocalDateTime ordersClosedAt
    ) {
    }

    public record UnclosedStage(String stage, String label, int count) {
    }

    public record OpenIssue(Long issueId, GroupBuyIssueType issueType, String issueTypeLabel,
                            GroupBuyActorType openerType, LocalDateTime openedAt, @Schema(nullable = true) Long threadId,
                            @Schema(description = "답변 대기 — 스레드의 마지막 글을 개설 측이 썼으면 true. 스레드나 글이 없으면 null",
                                    nullable = true)
                            Boolean awaitingReply) {
    }

    public record Closure(
            GroupBuyCloseType closeType,
            String closeTypeLabel,
            LocalDateTime endedAt,
            @Schema(description = "REQUEST · ADMIN_NOTICE · ADMIN_EMERGENCY", nullable = true) ClosureSource source,
            @Schema(nullable = true) String reasonLabel,
            @Schema(nullable = true) String reasonDetail,
            @Schema(description = "요청 승인 종료만", nullable = true) Requester requester,
            @Schema(nullable = true) String decidedByName,
            @Schema(nullable = true) String decisionReason,
            @Schema(description = "접수분 주문 — 판매 포트가 비면 null", nullable = true) Integer acceptedOrderCount,
            @Schema(description = "운영자 중단 종료만", nullable = true) AdminBasis adminBasis
    ) {
    }

    public enum ClosureSource {
        REQUEST, ADMIN_NOTICE, ADMIN_EMERGENCY
    }

    public record Requester(GroupBuyActorType type, String name, LocalDateTime requestedAt) {
    }

    public record AdminBasis(
            AdminSuspensionKind kind,
            @Schema(nullable = true) SuspensionReasonClause clause,
            @Schema(nullable = true) EmergencySuspensionReason emergencyReason,
            @Schema(description = "호 라벨 또는 긴급 사유 라벨", nullable = true) String basisLabel,
            String body,
            @Schema(description = "집행 사유 — 예고 집행만", nullable = true) String executionNote
    ) {
    }

    /**
     * 버튼 판정(32 설계 4-10). 실행 API는 같은 판정 메서드를 다시 호출해 409로 막는다. 시각이 여는 버튼(집행)은
     * 서버 {@code now}로 판정한다 — 운영자 PC 시계로 판정하지 않는다.
     */
    public record Permissions(
            boolean canApproveOpen,
            boolean canRejectOpen,
            boolean canHidePost,
            boolean canUnhidePost,
            boolean canNoticeSuspension,
            @Schema(description = "STATUS · REQUEST_PENDING · NO_WINDOW_BEFORE_END — 버튼이 왜 잠겼는지", nullable = true)
            NoticeUnavailableReason noticeUnavailableReason,
            boolean canEmergencySuspend,
            boolean canExecuteSuspension,
            boolean canWithdrawSuspension,
            boolean canApproveRequest,
            boolean canRejectRequest,
            boolean canOpenIssue,
            @Schema(description = "정산 모듈 연동 전에는 항상 false") boolean canConfirmSettlement
    ) {
    }

    public enum NoticeUnavailableReason {
        STATUS, REQUEST_PENDING, NO_WINDOW_BEFORE_END
    }

    public record HistoryEntry(
            @Schema(description = "GroupBuyEventType — 합성 행은 POST_EDITED") String eventType,
            GroupBuyActorType actorType,
            @Schema(description = "운영자 행은 실명", nullable = true) String actorDisplayName,
            @Schema(nullable = true) String detail,
            LocalDateTime occurredAt,
            @Schema(description = "저장된 이벤트가 아닌 합성 행 — 게시물 리비전에서 만든다") boolean synthetic,
            @Schema(description = "POST_EDITED의 판본", nullable = true) Integer revisionNo
    ) {
    }

    public record Navigation(@Schema(nullable = true) Long prevGroupBuyId, @Schema(nullable = true) Long nextGroupBuyId) {
    }

    public enum FulfillmentDuty {
        SHOWROOM_POST, FEED, REELS, STORY, ORDER_DELIVERY
    }

    public static final String STAGE_SOURCE_PORT = "PORT";
    public static final String STAGE_SOURCE_DERIVED = "DERIVED";
}
