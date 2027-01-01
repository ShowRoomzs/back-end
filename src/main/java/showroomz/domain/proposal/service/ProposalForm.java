package showroomz.domain.proposal.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.common.type.SampleFeeType;
import showroomz.domain.proposal.type.ProposalReplyDeadlineType;
import showroomz.domain.proposal.type.ProposalSaleMethod;
import showroomz.domain.proposal.type.ProposalSampleType;

import java.util.List;

/**
 * 제안서 작성 폼(P2 · 69 계획 3-2) — 새로 만들기 · 고치기 · 복제 폼이 같은 모양을 쓴다. 검증은 {@link ProposalValidator} 가 칸 단위로 한 번에 한다.
 * 진행 일정 · 콘텐츠 가이드 · 특장점은 받지 않는다(옛 필드가 와도 무시한다).
 *
 * @param version 고칠 때만 — 읽은 때의 버전(다르면 409 {@code PROPOSAL_VERSION_CONFLICT})
 */
@Schema(description = "제안서 작성 폼 — 비운 칸은 null")
public record ProposalForm(
        @Schema(description = "[고칠 때] 읽은 때의 버전", example = "3", nullable = true) Long version,
        @Schema(description = "제목 2 ~ 30자 — 브랜드만 본다(인플루언서에게는 상품으로 만든 이름이 보인다)", example = "겨울 보습 라인 공구 제안") String title,
        @Schema(description = "회신 기한 종류 — DAYS(보낸 날부터 N일) · UNTIL_LINK_CLOSED(링크를 닫을 때까지). 없으면 DAYS", example = "DAYS",
                nullable = true) ProposalReplyDeadlineType replyDeadlineType,
        @Schema(description = "회신 기한(일) — 7 · 14 · 30. UNTIL_LINK_CLOSED 면 null", example = "14", nullable = true) Integer replyDays,
        @Schema(description = "담당자 이름", example = "김민지") String contactName,
        @Schema(description = "담당자 이메일", example = "md@purelab.co.kr") String contactEmail,
        @Schema(description = "담당자 전화 — 선택", nullable = true) String contactPhone,
        @Schema(description = "전화번호도 보여 주기") Boolean contactPhoneVisible,
        @Schema(description = "[1 브랜드 소개] 300자 — 이 제안서에만 쓴다(저장해도 프로필은 바뀌지 않는다). 처음 값은 form-sources 의 brand.intro",
                nullable = true) String brandIntro,
        @Schema(description = "[1] 대표 실적 60자", nullable = true) String achievements,
        @Schema(description = "[2] 상품 1 ~ 10개") List<Item> items,
        @Schema(description = "[2] 공구가 · 리워드는 협의할 수 있어요") Boolean priceNegotiable,
        @Schema(description = "[2] 소비자 혜택 60자", nullable = true) String consumerBenefit,
        @Schema(description = "[3] 원고료(고정 지급)(원) — null = 없음 · 0 ~ 10,000,000", nullable = true) Integer fixedFeeAmount,
        @Schema(description = "[3] 희망 공구 기간 — 글 30자 · 필수", example = "1월 셋째 주부터 7일") String periodText,
        @Schema(description = "[3] 기간 조율할 수 있어요") Boolean periodNegotiable,
        @Schema(description = "[3] 판매 방식 — SHOWROOM(쇼룸에서 판매) · EXTERNAL_LINK(공구 전용 링크로 판매) · 필수") ProposalSaleMethod saleMethod,
        @Schema(description = "[3] 샘플 제공 — ADVANCE(제안 수락 후) · AFTER_CONFIRM(계약 후 · 공구 전용 링크로 판매면 고를 수 없음) · NONE(없음)")
        ProposalSampleType sampleType,
        @Schema(description = "[3] 샘플 구성 40자 — NONE 이면 저장하지 않는다", nullable = true) String sampleComposition,
        @Schema(description = "[3] 샘플 비용 — FREE(무료) · PAID(유료). 없으면 sampleFee 로 본다 · NONE 이면 저장하지 않는다", nullable = true)
        SampleFeeType sampleFeeType,
        @Schema(description = "[3] 샘플 비용(원 · 배송비 포함) — PAID 면 1 이상", example = "30000", nullable = true) Integer sampleFee,
        @Schema(description = "[4] 준비 물량", nullable = true) Integer preparedQuantity,
        @Schema(description = "[5] 비고 500자 — 연락처 · 외부 링크는 넣을 수 없다", nullable = true) String note) {

    @Schema(name = "ProposalFormItem")
    public record Item(
            @Schema(example = "87") Long productId,
            @Schema(description = "공구가 — 정가 이하 · 10원 단위", example = "22400") Integer groupBuyPrice,
            @Schema(description = "옵션마다 1개당 리워드 — 상품의 지금 옵션을 모두 보낸다(옵션이 없는 상품도 products[].variants 의 한 줄)")
            List<Option> options,
            @Schema(description = "상품 소개 100자 · 줄바꿈 허용", nullable = true) String introduction) {
    }

    @Schema(name = "ProposalFormOption")
    public record Option(
            @Schema(example = "301") Long variantId,
            @Schema(description = "1개당 리워드(원) — 10원 단위 · 옵션 판매가(공구가 + 옵션 추가금)의 90%까지. 읽을 때 null 이면 아직 적지 않은 옵션",
                    example = "3360", nullable = true) Integer unitReward) {
    }

    @JsonIgnore
    public boolean isReplyUntilClosed() {
        return replyDeadlineType == ProposalReplyDeadlineType.UNTIL_LINK_CLOSED;
    }

    public static boolean isTrue(Boolean b) {
        return Boolean.TRUE.equals(b);
    }
}
