package showroomz.api.seller.contract.dto;

import showroomz.api.common.sanction.SanctionHoldView;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.contract.type.ContractActorType;
import showroomz.domain.contract.type.ContractDocumentType;
import showroomz.domain.contract.type.ContractEventType;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.ContractStatusTone;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.domain.contract.type.SecondaryUsePeriodType;
import showroomz.domain.contract.type.WithholdingType;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.groupbuy.type.GroupBuyTone;
import showroomz.domain.member.creator.type.CreatorTaxType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 계약 상세 — 상세 화면 13종(B2a·B3c·B3d·B4·B4a·B4b·B4c·B5·B5a·B5b·B6·B7·B8)이 이 응답 하나를 쓴다.
 * 화면 분기는 FE가 값으로 고른다(설계서 4-5).
 */
@Schema(description = "계약 상세")
public record ContractDetailResponse(

        @Schema(description = "계약 ID", example = "128")
        Long contractId,

        @Schema(description = "계약번호 — 검토 요청 전에는 null", example = "CTR-20260813-001", nullable = true)
        String contractNumber,

        @Schema(description = "공구명 — 미입력 초안이면 null", example = "가을 앰플 신제품 공구", nullable = true)
        String title,

        @Schema(description = "상태(9종)", example = "SIGNING")
        ContractStatus status,

        @Schema(description = "상태 라벨", example = "서명 대기")
        String statusLabel,

        @Schema(description = "상태 배지 색", example = "INFO")
        ContractStatusTone statusTone,

        @Schema(description = "낙관적 락 버전 — 임시저장(PUT)에 그대로 되돌려 보낸다(설계서 3-4)", example = "3")
        Long version,

        @Schema(description = "재작성 출처 계약 ID — 작성 화면 상단이 출처를 밝힌다(§26-5)", nullable = true)
        Long sourceContractId,

        @Schema(description = "브랜드의 마지막 임시저장 시각 — 작성 화면의 「마지막 저장」. "
                + "어드민 반려·서명 반영 같은 다른 변경에는 바뀌지 않는다. 한 번도 저장하지 않았으면 null",
                example = "2026-08-13T01:32:05Z", nullable = true)
        LocalDateTime updatedAt,

        @Schema(description = "체결 시각 — 계약 성립가 아니면 null. closure는 종료 3종(거절·만료·취소) 전용이라 "
                + "체결은 거기에 담기지 않는다", example = "2026-08-20T06:00:00Z", nullable = true)
        LocalDateTime concludedAt,

        @Schema(description = "계약 상대 — 미선택 초안도 객체이며 내부 값이 null") Counterparty counterparty,
        @Schema(description = "공구 기간 — 미입력 값은 null") Period period,
        @Schema(description = "계약 상품. 미등록이면 빈 배열") List<Item> items,
        @Schema(description = "원고료(고정 지급) 금액·지급 시점·확인") FixedFee fixedFee,
        @Schema(description = "콘텐츠 의무와 2차 활용 조건") Content content,
        @Schema(description = "검토 요청·승인·반려 기록") Review review,
        @Schema(description = "서명 진행과 양측 서명 시각") Signature signature,
        @Schema(description = "정산 조건 표시값") Settlement settlement,
        @Schema(description = "종료 정보 객체. 거절·만료·취소 전에는 내부 값이 null") Closure closure,
        @Schema(description = "체결 시 생성된 공구. 체결 전에는 내부 값이 null") GroupBuy groupBuy,
        @Schema(description = "현재 상태에서 받을 수 있는 문서. 없으면 빈 배열") List<Document> documents,
        @Schema(description = "현재 브랜드가 사용할 수 있는 버튼 판정") Permissions permissions,
        @Schema(description = "계약 변경 이력. 없으면 빈 배열") List<HistoryEntry> history,

        @Schema(description = "정지 보류 보조 배지 — 내 정지(MINE · 경고) · 상대 사정(COUNTERPARTY · 중립). 없으면 null(1017 설계서 8-4 · 8-5)", nullable = true)
        SanctionHoldView sanctionHold,

        @Schema(description = "서명 기한이 멈춰 있는가 — 당사자 정지 보류 중(정지 중 멈춤 · 해제 후 남은 기한부터)")
        boolean signatureDeadlinePaused,

        @Schema(description = "멈춘 서명 기한의 남은 일수 — 「풀리면 남은 7일부터 다시 세요」. 멈춘 날부터 기한 날까지의 날수(KST)이고, 멈추지 않았으면 null",
                example = "7", nullable = true)
        Integer signatureRemainingDays,

        @Schema(description = "계약 성립 = 양측 서명 완료 시각(1021 기-05) — 3단계 「양측 서명 완료 · 계약 성립」. 서명이 하나라도 비면 null. "
                + "concludedAt 은 운영자의 공구 생성 처리 시각", nullable = true)
        LocalDateTime establishedAt,

        @Schema(description = "가장 최근 해지 요청(1021 기-05) — 처리 대기면 [요청 철회] · 해지 상세(B9)의 「사유 구분 · 메모」. 요청이 없으면 null",
                nullable = true)
        TerminationRequest terminationRequest,

        @Schema(description = "초안 승인 기록(1021 기-30) — 브랜드 사전 검수 · 기록 전용. 없으면 빈 배열")
        List<DraftApproval> draftApprovals,

        @Schema(description = "사전 검수 초안 제출(B-13 · 계약서 제8조) — 수령 + 3영업일 내에 승인 · 수정 요청. 무회신이면 승인 간주. 없으면 빈 배열")
        List<DraftSubmission> draftSubmissions,

        @Schema(description = "목록 기준 이전 · 다음 계약(통합 요청 D3 · 공구 상세와 같은 방식) — 상세 조회에 목록 조건(tab · keyword · "
                + "startDate · endDate · sort)을 함께 보냈을 때만 채운다. 조건이 없거나 현재 계약이 조건에 맞지 않으면 둘 다 null")
        Navigation navigation
) {

    public record Navigation(
            @Schema(description = "목록 기준 이전 계약 id", example = "52", nullable = true) Long prevContractId,
            @Schema(description = "목록 기준 다음 계약 id", example = "38", nullable = true) Long nextContractId) {

        public static final Navigation NONE = new Navigation(null, null);
    }

    @Schema(description = "사전 검수 초안 제출 1건")
    public record DraftSubmission(
            Long submissionId,
            @Schema(example = "릴스 1차 초안") String title,
            @Schema(description = "제출 = 브랜드 수령 시각") LocalDateTime submittedAt,
            @Schema(description = "회신 기한 — 수령 + 3영업일의 끝. 지나면 승인 간주") LocalDateTime reviewDueAt,
            @Schema(description = "PENDING · APPROVED · REVISION_REQUESTED · DEEMED_APPROVED", example = "PENDING") String status,
            @Schema(example = "회신 대기") String statusLabel,
            @Schema(nullable = true) Long threadMessageId,
            @Schema(nullable = true) String note,
            @Schema(nullable = true) LocalDateTime decidedAt,
            @Schema(description = "수정 요청 내용", nullable = true) String decisionNote,
            @Schema(description = "승인 · 승인 간주로 남은 초안 승인 기록", nullable = true) Long approvalId) {
    }

    @Schema(description = "해지 요청")
    public record TerminationRequest(
            Long requestId,
            @Schema(description = "PENDING(처리 대기) · HANDLED(해지 처리됨) · REJECTED(요청 반려) · WITHDRAWN(요청 철회) · LAPSED(공구 오픈으로 닫힘)",
                    example = "PENDING") String status,
            @Schema(example = "처리 대기") String statusLabel,
            @Schema(description = "사유 코드 — 공구 중단 요청과 같은 4종", example = "QUALITY_ISSUE") String reasonCode,
            @Schema(example = "상품 품질 이슈") String reasonLabel,
            @Schema(nullable = true) String memo,
            LocalDateTime requestedAt,
            @Schema(nullable = true) LocalDateTime closedAt,
            @Schema(description = "[REJECTED] 운영팀 반려 사유", nullable = true) String rejectNote) {
    }

    @Schema(description = "초안 승인 기록 1건")
    public record DraftApproval(
            Long approvalId,
            @Schema(description = "대상", example = "릴스 1차 초안") String title,
            @Schema(example = "2026-08-12T06:40:00Z") LocalDateTime approvedAt,
            @Schema(description = "승인자 — 브랜드명", example = "무드코스메틱") String approvedByName,
            @Schema(description = "출처", example = "스레드에서 확인한 초안") String sourceLabel,
            @Schema(description = "근거 스레드 메시지", nullable = true) Long threadMessageId,
            @Schema(nullable = true) String note) {
    }

    @Schema(description = "계약 상대")
    public record Counterparty(
            @Schema(description = "인플루언서 ID — 작성중 미선택이면 null", nullable = true) Long creatorId,
            @Schema(description = "쇼룸명", example = "글로우 지민", nullable = true) String showroomName,
            @Schema(description = "연결 ID — 「스레드 열기」 딥링크의 출처", nullable = true) Long connectionId,
            @Schema(description = "스레드 경유로 고정된 상대인지 — true면 변경할 수 없다(§25-5-1)") boolean fixed
    ) {
    }

    @Schema(description = "공구 기간")
    public record Period(
            @Schema(description = "공구 시작 일시(UTC)", example = "2026-09-01T01:00:00Z", nullable = true) LocalDateTime startAt,
            @Schema(description = "공구 종료 일시(UTC)", example = "2026-09-17T14:59:00Z", nullable = true) LocalDateTime endAt,
            @Schema(description = "일수 — 시작·종료 일자 양끝 포함", example = "17", nullable = true) Integer days
    ) {
    }

    @Schema(description = "계약 상품 항목 — 상품명·정가는 계약 시점의 스냅샷이다(설계서 0-5)")
    public record Item(
            @Schema(description = "계약 상품 항목 ID. 임시저장 때 그대로 돌려보낸다", example = "42") Long contractItemId,
            @Schema(description = "상품 ID — 공구 생성·정산 귀속용 참조", nullable = true) Long productId,
            @Schema(description = "상품명(스냅샷)", nullable = true) String productName,
            @Schema(description = "정가(스냅샷)", nullable = true) Integer regularPrice,
            @Schema(description = "공구가(원, 10원 단위)", example = "28000", nullable = true) Integer groupBuyPrice,
            @Schema(description = "리워드율(%) — 정산이 이 값을 그대로 쓴다", example = "15.0", nullable = true)
            BigDecimal rewardRate,
            @Schema(description = "1개당 예상 리워드(원) — 저장하지 않는 파생값. 1원 단위 버림(설계서 1-5)",
                    example = "4200", nullable = true)
            Long unitReward,
            @Schema(description = "최소 물량 — 옵션별 최소 물량의 합계(파생값). 옵션 중 하나라도 비어 있으면 null",
                    example = "300", nullable = true) Integer minQuantity,
            @Schema(description = "옵션별 최소 물량 — 상품의 옵션 전량이 행이다. 순서는 옵션(variant) 순서")
            List<ItemOption> options
    ) {
    }

    @Schema(description = "계약 상품 옵션 — 옵션은 최소 물량만 받는다. 판매가는 공구가 + 옵션가다")
    public record ItemOption(
            @Schema(description = "계약 옵션 항목 ID", example = "7") Long contractItemOptionId,
            @Schema(description = "옵션(variant) ID — 상품 관리에서 옵션이 지워졌으면 null", example = "301", nullable = true)
            Long variantId,
            @Schema(description = "옵션명(스냅샷) — 옵션 없는 상품은 null", example = "2개 세트", nullable = true)
            String variantName,
            @Schema(description = "옵션 정가(스냅샷)", example = "60000", nullable = true) Integer regularPrice,
            @Schema(description = "옵션가 = 옵션 정가 − 상품 정가(스냅샷끼리)", example = "28000", nullable = true)
            Integer optionExtraPrice,
            @Schema(description = "옵션 판매가 = 공구가 + 옵션가 — 소비자가 이 옵션을 사는 가격. 공구가가 없으면 null",
                    example = "50000", nullable = true) Integer salePrice,
            @Schema(description = "옵션별 최소 물량", example = "100", nullable = true) Integer minQuantity,
            @Schema(description = "옵션 개당 리워드(원) = 계약에 적은 금액(%로 서명한 계약은 ⌊옵션 판매가 × 리워드율 ÷ 100⌋) — 정산(주문 단가 × 리워드율) · 계약서 PDF와 같은 계산. 옵션가가 있으면 상품 개당 리워드와 다르다", example = "7500", nullable = true) Long unitReward
    ) {
    }

    @Schema(description = "원고료(고정 지급)")
    public record FixedFee(
            @Schema(description = "원고료(고정 지급)(원). 0원이면 지급 의무 없음", example = "100000", nullable = true) Integer amount,
            @Schema(description = "지급 시점: CONTRACT_SIGNED(계약 체결 후) / POST_REGISTERED / GROUP_BUY_ENDED / SETTLEMENT_COMPLETED", example = "POST_REGISTERED", nullable = true) FixedFeeTrigger trigger,
            @Schema(description = "지급 시점 라벨", example = "공구 게시물 등록 후", nullable = true) String triggerLabel,
            @Schema(description = "지급 시점 정의(툴팁 · 1021 기-28)", example = "운영자 오픈 승인 후 게시물이 쇼룸에 노출된 때", nullable = true)
            String triggerDescription,
            @Schema(description = "지급 시점 뒤 N영업일 내에 지급", example = "7") int paymentBusinessDays,
            @Schema(description = "지급 시점이 지난 날(한국 날짜) — 아직이거나 지급 의무가 없으면 null", example = "2026-09-01", nullable = true)
            LocalDate paymentBaseDate,
            @Schema(description = "지급 기한(한국 날짜) — paymentBaseDate 다음 날부터 N영업일. 플랫폼은 지급했는지 알지 못한다", example = "2026-09-10", nullable = true)
            LocalDate paymentDueDate,
            @Schema(description = "고지 확인 체크 시각", nullable = true) LocalDateTime noticeAgreedAt,
            @Schema(description = "지급 의무가 살아 있는지 — 종료 3종이면 false. 화면이 「지급 의무 소멸」로 바뀌는 근거")
            boolean obligationAlive
    ) {
    }

    @Schema(description = "콘텐츠 의무 · 2차 활용 · 비고")
    public record Content(
            @Schema(description = "피드 게시 수", example = "1", nullable = true) Integer feedCount,
            @Schema(description = "릴스 게시 수", example = "1", nullable = true) Integer reelsCount,
            @Schema(description = "스토리 게시 수", example = "0", nullable = true) Integer storyCount,
            @Schema(description = "게시 완료 기한", nullable = true) LocalDate dueDate,
            @Schema(description = "브랜드의 콘텐츠 2차 활용 허용 여부", nullable = true) Boolean secondaryUseAllowed,
            @Schema(description = "2차 활용 기간: FIXED / UNLIMITED", nullable = true) SecondaryUsePeriodType secondaryUsePeriodType,
            @Schema(description = "FIXED일 때의 개월 수", nullable = true) Integer secondaryUseMonths,
            @Schema(description = "브랜드 사전 검수", nullable = true) Boolean brandPreReview,
            @Schema(description = "계약 비고", nullable = true) String note,
            @Schema(description = "2차 활용 범위 — 비어 있으면 계약서에 「따로 정하지 않음」 · 불허면 null", nullable = true) String secondaryUseScope,
            @Schema(description = "게시 유지 기간(일) — 30 고정(계약서 제8조③). 조항 1.9 전에 서명한 계약은 그때 고른 30 · 60 · 90, 아주 옛 계약은 null", example = "30", nullable = true) Integer postRetentionDays,
            @Schema(description = "샘플 제공 여부(제12조) — 배포 전 계약은 null", example = "true", nullable = true) Boolean sampleProvided,
            @Schema(description = "샘플 구성 — 비어 있으면 「따로 정하지 않음」 · 제공 안 함이면 null", nullable = true) String sampleComposition,
            @Schema(description = "샘플 비용 종류 — FREE 무료 · PAID 유료 · 제공 안 함이면 null", example = "PAID", nullable = true) SampleFeeType sampleFeeType,
            @Schema(description = "샘플 비용(원, 배송비와 부가가치세 포함) — 무료 0 · 제공 안 함이면 null. 정산에서 빼지 않는다", example = "30000", nullable = true) Integer sampleFee
    ) {
    }

    @Schema(description = "검토")
    public record Review(
            @Schema(description = "검토 요청 일시 — 리드타임 D+7 판정의 기준일", nullable = true) LocalDateTime requestedAt,
            @Schema(nullable = true) LocalDateTime approvedAt,
            @Schema(nullable = true) LocalDateTime rejectedAt,
            @Schema(nullable = true) RejectReason rejectReason
    ) {
        @Schema(description = "반려 사유 2단(§28-4)")
        public record RejectReason(String code, String detail) {
        }
    }

    @Schema(description = "서명 — 값은 전부 어드민이 모두싸인에서 옮겨 적은 것이다(§25-3)")
    public record Signature(
            @Schema(nullable = true) LocalDateTime requestedAt,
            @Schema(description = "서명 기한 — 만료 판단의 유일한 기준", nullable = true) LocalDateTime deadlineAt,
            @Schema(nullable = true) LocalDateTime brandSignedAt,
            @Schema(nullable = true) LocalDateTime creatorSignedAt,
            @Schema(description = "기준 시각 — 화면 「N 기준」. 사람 손으로 들어온 값이 언제 기준인지 밝힌다",
                    nullable = true) LocalDateTime asOf,
            @Schema(description = "상대가 계약서를 열람했는지. B7의 「계약서 열람 기록 없음」이 이 값으로 그려진다 — "
                    + "거절은 상대 메모가 있지만 만료는 없어 그 공백을 이 사실로 메운다")
            boolean counterpartyViewed
    ) {
    }

    @Schema(description = "정산 조건 요약 — 브랜드 입력이 아니라 자동 표시다")
    public record Settlement(
            @Schema(description = "플랫폼 수수료율(%)", example = "2") Integer platformFeeRate,
            @Schema(description = "결제 수수료율(%) — 카드 · 간편결제 · 부가세 포함",
                    example = "3.52") BigDecimal pgFeeRate,
            @Schema(description = "원천징수 구분 — 상대 계정 정보 기반 자동 전환(§25-5-6). 상대 미선택이면 null",
                    nullable = true) WithholdingType withholdingType,
            @Schema(nullable = true) String withholdingLabel,
            @Schema(description = "인플루언서 과세유형 — GENERAL(일반과세자) · SIMPLIFIED_INVOICE(간이 · 세금계산서 발급 가능) · SIMPLIFIED_RECEIPT(간이 · 현금영수증). "
                    + "비사업자 · 상대 미선택이면 null", example = "GENERAL", nullable = true) CreatorTaxType creatorTaxType
    ) {
    }

    @Schema(description = "종료 — 거절·만료·취소 공통")
    public record Closure(
            @Schema(nullable = true) LocalDateTime closedAt,
            @Schema(description = "종료 주체", nullable = true) ContractActorType actorType,
            @Schema(description = "만료는 사유가 없어 null이다", nullable = true) String reasonCode,
            @Schema(nullable = true) String reasonLabel,
            @Schema(description = "상대에게 전달되는 메모", nullable = true) String memo
    ) {
    }

    /**
     * 연결된 공구 — B5a·B5b 「공구 관리에서 보기 ↗」의 목적지. 공구는 체결 트랜잭션 안에서 자동 생성되므로
     * 생성 진입점이 없다(공구 설계서 0-2 · 2-4). 체결 전에는 둘 다 null이다.
     */
    @Schema(description = "연결된 공구 — 계약 1건 = 공구 1건. 체결 시 자동 생성된다")
    public record GroupBuy(
            @Schema(description = "생성된 공구 ID", nullable = true) Long groupBuyId,
            @Schema(description = "공구번호", example = "GB-20260806-018", nullable = true) String groupBuyNumber,
            @Schema(description = "공구 상태 — 공구가 만들어진 계약만", example = "IN_PROGRESS", nullable = true) GroupBuyStatus status,
            @Schema(description = "공구 상태 이름", example = "판매 중", nullable = true) String statusLabel,
            @Schema(description = "공구 상태 배지 색", example = "SUCCESS", nullable = true) GroupBuyTone statusTone
    ) {
    }

    @Schema(description = "계약 문서 — 검토 대기~공구 생성 대기는 계약서 생성본, 계약 성립는 체결 문서 2종")
    public record Document(
            @Schema(description = "문서 종류: GENERATED_DRAFT / SIGNED_PDF / AUDIT_TRAIL") ContractDocumentType type,
            @Schema(description = "화면 표시용 문서 종류") String typeLabel,
            @Schema(description = "다운로드 URL") String downloadUrl
    ) {
    }

    /**
     * 버튼 노출 조건이 상태 × 서명 조합 × 지급 여부로 갈린다. FE가 이 판정을 복제하면
     * 서버 허용 집합과 어긋나는 버튼이 생기므로 서버 판정을 한 번 내려준다(설계서 4-5).
     *
     * <p>{@code canRequestReview}는 <b>상태상 허용되는지</b>만 뜻한다. 필수 미입력으로 인한 버튼 비활성은
     * 에러 문구 없이 FE가 폼으로 판정하거나 {@code POST /{id}/validate}가 돌려주는
     * {@code canSubmit}으로 가린다(§25-6 · 설계서 2-5).
     */
    @Schema(description = "버튼 노출 판정 — 서버가 내려준다")
    public record Permissions(
            @Schema(description = "임시저장 가능") boolean canEdit,
            @Schema(description = "계약 삭제 가능") boolean canDelete,
            @Schema(description = "상태상 검토 요청 가능. 필수값 검증은 validate.canSubmit으로 별도 확인") boolean canRequestReview,
            @Schema(description = "검토 요청 취소 가능") boolean canCancelRequest,
            @Schema(description = "서명 안내 재발송 요청 가능") boolean canRequestResend,
            @Schema(description = "이 조건으로 새 계약 작성 가능") boolean canDuplicate,
            @Schema(description = "[해지 요청](B5 · 1021 기-05) — 성립 뒤 · 공구 오픈 전 ∧ 처리 대기 요청 없음") boolean canRequestTermination,
            @Schema(description = "해지 요청 철회 — 처리 대기 요청이 있을 때") boolean canWithdrawTermination,
            @Schema(description = "초안 승인 기록 추가(1021 기-30) — 계약 성립 이후") boolean canRecordDraftApproval,
            @Schema(description = "이용 정지로 막힌 버튼의 안내 — 정지 중이면 `canEdit` · `canRequestReview` · `canRequestResend` · "
                    + "`canDuplicate` 가 false 이고 이 문구를 함께 보인다(58 계획 3-2). 정지가 아니면 null",
                    example = "이용 정지 중에는 계약 수정 · 검토 요청 · 서명 안내 재발송 · 새 계약 작성을 할 수 없습니다. 운영팀 스레드로 문의해 주세요.",
                    nullable = true)
            String suspensionBlockedMessage
    ) {
    }

    @Schema(description = "이력 1건 — append-only")
    public record HistoryEntry(
            ContractEventType eventType,
            @Schema(description = "주체. 운영자 호칭(「어드민」/「운영자」/실명)은 읽는 서피스가 고른다(§25-9)")
            ContractActorType actorType,
            @Schema(description = "브랜드명·쇼룸명 스냅샷 — 운영자 주체는 null이다", nullable = true)
            String actorDisplayName,
            @Schema(nullable = true) String detail,
            LocalDateTime occurredAt
    ) {
    }
}
