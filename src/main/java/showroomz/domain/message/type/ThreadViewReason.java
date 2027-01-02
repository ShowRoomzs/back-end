package showroomz.domain.message.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 브랜드 · 인플루언서 스레드 열람 사유(68 계획 · AJ-48 · AJ-56) — 이슈에서 열 때와 「스레드」에서 찾아 열 때 고르는 목록이 다르다. */
@Getter
@RequiredArgsConstructor
public enum ThreadViewReason {
    AMOUNT_CHECK("금액 사실 확인", true, false),
    INQUIRY_SUPPORT("문의 응대", true, false),
    TERMINATION_CHECK("계약 해지 · 공구 중단 확인", false, true),
    FIXED_FEE_CHECK("원고료(고정 지급) 확인", false, true),
    SANCTION_APPEAL_CHECK("정지 이의 신청 확인", false, true),
    FRAUD_INVESTIGATION("부정 거래 조사", true, true),
    AUTHORITY_COOPERATION("수사기관 협조", true, true);

    private final String label;
    /** 정산 이슈가 있었던 두 사람의 스레드에서만 고를 수 있는 사유인지 */
    private final boolean fromIssue;
    private final boolean fromSearch;
}
