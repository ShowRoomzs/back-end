package showroomz.api.seller.contract.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.contract.type.FixedFeeTrigger;
import showroomz.domain.contract.type.SecondaryUsePeriodType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 임시저장(B1·B2) — <b>전체 교체(PUT 시맨틱)</b>다.
 *
 * <p>계약 폼은 항목 배열을 포함한 하나의 덩어리라 PATCH로 쪼개면 "3번째 행 삭제"를 표현할 수 없다.
 * 항목은 요청 배열로 통째 교체하고 {@code sort_order}는 배열 index로 채운다(설계서 4-2).
 *
 * <p>여기서 보는 것은 <b>형식뿐</b>이다 — 길이·숫자 범위·enum·10원 단위. 「필수」 판정은
 * 검토 요청 시점에만 한다(설계서 0-3). 그러지 않으면 시안이 보장한
 * "검토 요청 전까지 임시저장할 수 있습니다"가 거짓이 된다.
 */
@Schema(description = "계약 임시저장 요청 — 전체 교체")
public record ContractUpdateRequest(

        @Schema(description = "상세 조회로 받은 낙관적 락 버전. 다른 탭에서 먼저 저장됐으면 409(설계서 3-4)",
                example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull
        Long version,

        @Schema(description = "계약 상대 ID — 스레드 경유로 고정된 계약이면 다른 값을 보낼 수 없다", example = "31", nullable = true)
        Long creatorId,

        @Schema(description = "공구명 — 2~40자 판정은 검토 요청 시점에 한다", example = "가을 앰플 신제품 공구", nullable = true)
        @Size(max = 40)
        String title,

        @Schema(description = "공구 시작 일시 — UTC(…Z) · KST 10:00 이면 01:00Z", example = "2026-09-01T01:00:00Z", nullable = true) LocalDateTime groupBuyStartAt,
        @Schema(description = "공구 종료 일시 — UTC(…Z) · KST 23:59 면 14:59Z", example = "2026-09-17T14:59:00Z", nullable = true) LocalDateTime groupBuyEndAt,

        @Schema(description = "고정 지급비(원) · 0원 허용 · 최대 1,000만원", nullable = true)
        @Min(0) @Max(10_000_000)
        Integer fixedFeeAmount,

        @Schema(description = "지급 시점: CONTRACT_SIGNED(계약 체결 후) / POST_REGISTERED / GROUP_BUY_ENDED / SETTLEMENT_COMPLETED", example = "POST_REGISTERED", nullable = true) FixedFeeTrigger fixedFeeTrigger,

        @Schema(description = "고지 확인 체크 — true로 바뀌는 순간의 시각이 저장된다. "
                + "false를 보내면 확인 시각이 지워진다", nullable = true)
        Boolean fixedFeeNoticeAgreed,

        @Schema(description = "피드 게시 수", example = "1", nullable = true) @Min(0) Integer contentFeedCount,
        @Schema(description = "릴스 게시 수", example = "1", nullable = true) @Min(0) Integer contentReelsCount,
        @Schema(description = "스토리 게시 수", example = "0", nullable = true) @Min(0) Integer contentStoryCount,

        @Schema(description = "게시 완료 기한", nullable = true) LocalDate contentDueDate,

        @Schema(description = "브랜드의 콘텐츠 2차 활용 허용 여부", nullable = true) Boolean secondaryUseAllowed,
        @Schema(description = "2차 활용 기간: FIXED / UNLIMITED", example = "FIXED", nullable = true) SecondaryUsePeriodType secondaryUsePeriodType,
        @Schema(description = "FIXED일 때의 개월 수", example = "3", nullable = true) @Min(1) Integer secondaryUseMonths,
        @Schema(description = "브랜드 사전 검수 여부", nullable = true) Boolean brandPreReview,

        @Schema(description = "비고, 최대 500자", nullable = true) @Size(max = 500) String note,

        @Schema(description = "게시 유지 기간(일) — 30 · 60 · 90(계약서 제8조③ · 생성규격 v1.4 ⓖ). 화면 기본값 30. "
                + "임시저장은 비워 둘 수 있고 검토 요청 때 필수다", example = "30", nullable = true)
        Integer postRetentionDays,

        @Schema(description = "샘플 제공 여부(제12조 · ⓗ) — true 제공 / false 제공 안 함. 화면 기본값 true. 검토 요청 때 필수",
                example = "true", nullable = true)
        Boolean sampleProvided,

        @Schema(description = "샘플 구성, 최대 40자 — 비우면 계약서에 「따로 정하지 않음」. 제공 안 함이면 저장하지 않는다(null)",
                example = "글로우 세럼 앰플 30ml 본품 1개", nullable = true)
        @Size(max = 40)
        String sampleComposition,

        @Schema(description = "샘플 비용 종류(제12조 · 결정 7-111) — FREE 무료 / PAID 유료. 보내지 않으면 sampleFee 로 본다(없으면 무료)",
                example = "PAID", nullable = true)
        SampleFeeType sampleFeeType,

        @Schema(description = "샘플 비용(원) — 배송비와 부가가치세 포함. PAID 면 1원 이상(검토 요청 때 검사). FREE · 제공 안 함이면 무시. "
                + "인플루언서가 브랜드에 직접 보내는 돈이라 정산에 넣지 않는다", example = "30000", nullable = true)
        @Max(100_000_000)
        Integer sampleFee,

        @Schema(description = "2차 활용 범위, 최대 200자(제9조) — 비우면 계약서에 「따로 정하지 않음」. 2차 활용 불허면 저장하지 않는다(null)",
                example = "갑의 공식 인스타그램 및 자사몰 상세페이지", nullable = true)
        @Size(max = 200)
        String secondaryUseScope,

        @Schema(description = "상품 항목 — 통째 교체된다. 빈 배열이면 전부 삭제다")
        @Valid
        List<Item> items,

        @Schema(description = "「제안서에서 가져오기」(B1)로 채운 저장이면 그 보낸 건 ID — 근거로 남긴다(61 설계서 9-1). "
                + "수락 · 지금 연결된 · 같은 상대의 건만", example = "88", nullable = true)
        Long proposalSendId
) {

    /** 계약서 v1.4 새 칸 없이 저장(기존 호출부). */
    public ContractUpdateRequest(Long version, Long creatorId, String title, LocalDateTime groupBuyStartAt, LocalDateTime groupBuyEndAt,
                                 Integer fixedFeeAmount, FixedFeeTrigger fixedFeeTrigger, Boolean fixedFeeNoticeAgreed,
                                 Integer contentFeedCount, Integer contentReelsCount, Integer contentStoryCount, LocalDate contentDueDate,
                                 Boolean secondaryUseAllowed, SecondaryUsePeriodType secondaryUsePeriodType, Integer secondaryUseMonths,
                                 Boolean brandPreReview, String note, List<Item> items, Long proposalSendId) {
        this(version, creatorId, title, groupBuyStartAt, groupBuyEndAt, fixedFeeAmount, fixedFeeTrigger, fixedFeeNoticeAgreed,
                contentFeedCount, contentReelsCount, contentStoryCount, contentDueDate, secondaryUseAllowed, secondaryUsePeriodType,
                secondaryUseMonths, brandPreReview, note, null, null, null, null, null, null, items, proposalSendId);
    }

    /** 가져오기 근거 없이 저장(기존 호출부). */
    public ContractUpdateRequest(Long version, Long creatorId, String title, LocalDateTime groupBuyStartAt, LocalDateTime groupBuyEndAt,
                                 Integer fixedFeeAmount, FixedFeeTrigger fixedFeeTrigger, Boolean fixedFeeNoticeAgreed,
                                 Integer contentFeedCount, Integer contentReelsCount, Integer contentStoryCount, LocalDate contentDueDate,
                                 Boolean secondaryUseAllowed, SecondaryUsePeriodType secondaryUsePeriodType, Integer secondaryUseMonths,
                                 Boolean brandPreReview, String note, List<Item> items) {
        this(version, creatorId, title, groupBuyStartAt, groupBuyEndAt, fixedFeeAmount, fixedFeeTrigger, fixedFeeNoticeAgreed,
                contentFeedCount, contentReelsCount, contentStoryCount, contentDueDate, secondaryUseAllowed, secondaryUsePeriodType,
                secondaryUseMonths, brandPreReview, note, null, null, null, null, null, null, items, null);
    }

    @Schema(description = "계약 상품 항목")
    public record Item(

            @Schema(description = "기존 항목 ID — 상세 조회로 받은 값을 그대로 돌려보낸다. 새 행이면 null. "
                    + "「상품을 바꾼 행은 공구가·리워드율·최소 물량이 초기화된다」(§25-5-3)를 서버도 집행하는데, "
                    + "행 식별자가 없으면 중간 행을 지웠을 때 뒤 행이 밀려 올라온 것을 상품 변경으로 오인해 "
                    + "사용자가 보고 있는 값을 지운다", nullable = true)
            Long contractItemId,

            @Schema(description = "상품 ID — 미선택 행도 저장할 수 있다", example = "87", nullable = true)
            Long productId,

            @Schema(description = "공구가(원) — 10원 단위", example = "28000", nullable = true)
            @Min(0) @Max(100_000_000)
            Integer groupBuyPrice,

            @Schema(description = "리워드율(%) — 0.0~90.0, 소수점 첫째 자리까지", example = "15.0", nullable = true)
            @DecimalMin("0.0") @DecimalMax("90.0")
            BigDecimal rewardRate,

            @Schema(description = "옵션별 최소 물량 — 상품의 옵션 전량이 행이 된다(옵션 계획서 3-2). "
                    + "보내지 않은 옵션은 수량 null로 저장되고, 상품의 옵션이 아닌 variantId는 400이다. "
                    + "상품을 바꾼 행은 여기 값을 버리고 새 상품의 옵션을 수량 null로 채운다. "
                    + "상품 단위 최소 물량은 받지 않는다 — 옵션 합계의 파생값이다", nullable = true)
            @Valid
            List<Option> options
    ) {

        public List<Option> optionsOrEmpty() {
            return options == null ? List.of() : options;
        }
    }

    @Schema(description = "옵션별 최소 물량 — 옵션은 재고 확보 수량만 받는다. 공구가·리워드율은 상품 단위다")
    public record Option(

            @Schema(description = "옵션(variant) ID — 폼 선택지 products[].options[].variantId", example = "301",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull
            Long variantId,

            @Schema(description = "이 옵션의 최소 확보 물량", example = "200", nullable = true)
            @Min(0) @Max(1_000_000)
            Integer minQuantity
    ) {
    }
}
