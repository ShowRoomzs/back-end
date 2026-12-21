package showroomz.domain.proposal.service;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.type.ProposalPeriodType;
import showroomz.domain.proposal.type.ProposalPostTiming;
import showroomz.domain.proposal.type.ProposalPriceDisclosure;
import showroomz.domain.proposal.type.ProposalSampleType;
import showroomz.domain.proposal.type.ProposalTeaserStory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 제안서 작성 폼(P2 · 61 설계서 2-1 · 3-1) — 새로 만들기 · 고치기 · 복제 폼이 같은 모양을 쓴다. 검증은 {@link ProposalValidator} 가 칸 단위로 한 번에 한다.
 *
 * @param version        고칠 때만 — 읽은 때의 버전(다르면 409 {@code PROPOSAL_VERSION_CONFLICT})
 * @param brandIntro     브랜드 소개를 <b>고쳤을 때만</b> 보낸다. null = 손대지 않음 · 빈 문자열 = 지움(3-5)
 * @param brandIntroBase 화면이 처음 읽은 소개의 해시(form-sources · 상세의 {@code brand.introHash}) — 지금 값과 다르면 409
 */
@Schema(description = "제안서 작성 폼 — 비운 칸은 null")
public record ProposalForm(
        @Schema(description = "[고칠 때] 읽은 때의 버전", example = "3", nullable = true) Long version,
        @Schema(description = "제목 2 ~ 30자", example = "겨울 보습 라인 공구 제안") String title,
        @Schema(description = "회신 기한(일) — 7 · 14 · 30", example = "14") Integer replyDays,
        @Schema(description = "담당자 이름", example = "김민지") String contactName,
        @Schema(description = "담당자 이메일", example = "md@purelab.co.kr") String contactEmail,
        @Schema(description = "담당자 전화 — 선택", nullable = true) String contactPhone,
        @Schema(description = "전화번호도 보여 주기") Boolean contactPhoneVisible,
        @Schema(description = "[1 브랜드 소개] 고쳤을 때만 — null 이면 손대지 않음 · 빈 문자열이면 지움 · 1,000자", nullable = true) String brandIntro,
        @Schema(description = "[1 브랜드 소개] 화면이 읽은 소개 해시(brand.introHash) — brandIntro 를 보낼 때 함께", nullable = true) String brandIntroBase,
        @Schema(description = "[1] 대표 실적 60자", nullable = true) String achievements,
        @Schema(description = "[3] 상품 1 ~ 10개") List<Item> items,
        @Schema(description = "[3] 공구가 · 리워드율은 협의할 수 있어요") Boolean priceNegotiable,
        @Schema(description = "[3] 소비자 혜택 60자", nullable = true) String consumerBenefit,
        @Schema(description = "[4] 고정 지급비(원) — null = 없음 · 0 ~ 10,000,000", nullable = true) Integer fixedFeeAmount,
        @Schema(description = "[4] 공구 기간 — DATES(날짜 지정) · DAYS(일수만)") ProposalPeriodType periodType,
        @Schema(description = "[4] DATES 시작일", nullable = true) LocalDate periodStartDate,
        @Schema(description = "[4] DATES 끝일", nullable = true) LocalDate periodEndDate,
        @Schema(description = "[4] DAYS 일수 3 ~ 30", nullable = true) Integer periodDays,
        @Schema(description = "[4] 기간 조율할 수 있어요") Boolean periodNegotiable,
        @Schema(description = "[4] 샘플 — ADVANCE · AFTER_CONFIRM · NONE") ProposalSampleType sampleType,
        @Schema(description = "[4] 샘플 구성 40자", nullable = true) String sampleComposition,
        @Schema(description = "[5 바꾸기] 샘플 발송 — 회신(또는 계약) 뒤 N일 안 · 0 ~ 30 · null = 자동(3)", nullable = true) Integer schedSampleOffsetDays,
        @Schema(description = "[5 바꾸기] 콘텐츠 초안 — 오픈 N일 전까지 · 0 ~ 30 · null = 자동(4)", nullable = true) Integer schedDraftDaysBefore,
        @Schema(description = "[5 바꾸기] 계약 — 오픈 N일 전까지 · 3 ~ 30 · null = 자동(3)", nullable = true) Integer schedContractDaysBefore,
        @Schema(description = "[6] 피드 수") Integer contentFeedCount,
        @Schema(description = "[6] 릴스 수") Integer contentReelsCount,
        @Schema(description = "[6] 스토리 수") Integer contentStoryCount,
        @Schema(description = "[6] 게시 시점") ProposalPostTiming postTiming,
        @Schema(description = "[6] 예고 스토리") ProposalTeaserStory teaserStory,
        @Schema(description = "[6] 게시 유지 30 · 60 · 90일 — null = 정하지 않음", nullable = true) Integer postRetentionDays,
        @Schema(description = "[6] 강조할 점 100자", nullable = true) String highlights,
        @Schema(description = "[6] 꼭 넣어 주세요 100자 — @계정 · #해시태그 허용", nullable = true) String mustInclude,
        @Schema(description = "[6] 피해야 할 표현 100자", nullable = true) String avoidExpressions,
        @Schema(description = "[6] 사전 검수") Boolean preReview,
        @Schema(description = "[6] 수정 요청 1 · 2 — 사전 검수가 없으면 무시", nullable = true) Integer revisionCount,
        @Schema(description = "[6] 가격 공개") ProposalPriceDisclosure priceDisclosure,
        @Schema(description = "[6] 2차 활용 원해요") Boolean secondaryUse,
        @Schema(description = "[6] 2차 활용 개월(원해요면 ≥ 1)", nullable = true) Integer secondaryUseMonths,
        @Schema(description = "[7] 준비 수량", nullable = true) Integer preparedQuantity,
        @Schema(description = "[8] 비고 500자 — 연락처 · 외부 링크는 넣을 수 없다", nullable = true) String note) {

    @Schema(name = "ProposalFormItem")
    public record Item(
            @Schema(example = "87") Long productId,
            @Schema(description = "공구가 — 정가 이하 · 10원 단위", example = "22400") Integer groupBuyPrice,
            @Schema(description = "리워드율 0.0 ~ 90.0", example = "15.0") BigDecimal rewardRate,
            @Schema(description = "[2 상품 소개] 특장점 ≤ 3줄 × 30자", nullable = true) List<String> features) {
    }

    public static boolean isTrue(Boolean b) {
        return Boolean.TRUE.equals(b);
    }
}
