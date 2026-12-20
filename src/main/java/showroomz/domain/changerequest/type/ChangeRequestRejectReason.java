package showroomz.domain.changerequest.type;

import java.util.EnumSet;
import java.util.Set;

/**
 * §15-8·§16-5 정형 반려 사유. 입점 심사용 {@code RejectionReasonType}과 별도로 둔다 —
 * 목록이 다르고 공개 정책이 정반대(입점 인플루언서는 비공개, 변경 요청은 공개)다.
 * description은 가공 없이 브랜드 배너·통지 메일에 그대로 실리므로 문장형을 유지한다.
 */
public enum ChangeRequestRejectReason {
    EVIDENCE_MISSING("증빙 서류 미첨부", EnumSet.of(ChangeRequestType.BUSINESS_INFO)),
    EVIDENCE_VALUE_MISMATCH("증빙 서류와 요청 값이 일치하지 않음", EnumSet.of(ChangeRequestType.BUSINESS_INFO)),
    EVIDENCE_UNREADABLE("서류 판독 불가 (흐림·잘림)", EnumSet.of(ChangeRequestType.BUSINESS_INFO)),
    EVIDENCE_EXPIRED("서류 유효기간 경과", EnumSet.of(ChangeRequestType.BUSINESS_INFO)),
    REASON_INSUFFICIENT("변경 사유 불충분", EnumSet.of(ChangeRequestType.BUSINESS_INFO)),
    BANKBOOK_MISSING("통장 사본 미첨부", EnumSet.of(ChangeRequestType.SETTLEMENT_ACCOUNT, ChangeRequestType.CREATOR_ACCOUNT)),
    HOLDER_NAME_MISMATCH("예금주와 사업자 명의 불일치", EnumSet.of(ChangeRequestType.SETTLEMENT_ACCOUNT, ChangeRequestType.CREATOR_ACCOUNT)),
    ACCOUNT_NUMBER_INVALID("계좌번호 오류·미개설 계좌", EnumSet.of(ChangeRequestType.SETTLEMENT_ACCOUNT, ChangeRequestType.CREATOR_ACCOUNT)),
    BANKBOOK_UNREADABLE("통장 사본 판독 불가", EnumSet.of(ChangeRequestType.SETTLEMENT_ACCOUNT, ChangeRequestType.CREATOR_ACCOUNT)),
    // ---- 인플루언서 사업자 구분 변경(§16-2a · 시안 C8b — 표기 그대로 · 두 방향 공통 · 16 설계서 2-2)
    LICENSE_UNREADABLE("사업자등록증 판독 불가 (흐림·잘림)", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL, ChangeRequestType.CREATOR_TAX_TYPE)),
    LICENSE_OWNER_NAME_MISMATCH("등록증의 대표자명이 본인 실명과 다름", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL)),
    BUSINESS_NUMBER_MISMATCH("사업자등록번호가 등록증과 다름", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL)),
    BUSINESS_SUSPENDED_OR_CLOSED("휴업 · 폐업 상태의 사업자", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL, ChangeRequestType.CREATOR_TAX_TYPE)),
    // ---- 과세유형(2026-12-10 2-1) — 운영팀이 홈택스로 확인한다(국세청 상태조회 API 쓰지 않음).
    TAX_TYPE_MISMATCH("홈택스 조회 과세유형과 다름", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.CREATOR_TAX_TYPE)),
    TAX_EXEMPT_NOT_ACCEPTED("면세사업자는 등록할 수 없음", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.CREATOR_TAX_TYPE)),
    CLOSURE_NOT_CONFIRMED("폐업 사실이 확인되지 않음 (비사업자 전환)", EnumSet.of(ChangeRequestType.TO_BUSINESS, ChangeRequestType.TO_INDIVIDUAL)),
    OTHER("기타", EnumSet.allOf(ChangeRequestType.class));

    private final String description;
    private final Set<ChangeRequestType> supports;

    ChangeRequestRejectReason(String description, Set<ChangeRequestType> supports) {
        this.description = description;
        this.supports = supports;
    }

    public String getDescription() {
        return description;
    }

    /** 요청 유형별 문장 — 인플루언서 계좌의 예금주 기준은 사업자 명의가 아니라 본인 실명이다(1021 기-22). */
    public String descriptionFor(ChangeRequestType type) {
        if (this == HOLDER_NAME_MISMATCH && type == ChangeRequestType.CREATOR_ACCOUNT) {
            return "예금주가 본인 실명과 일치하지 않음";
        }
        return description;
    }

    public boolean supports(ChangeRequestType type) {
        return supports.contains(type);
    }

    /** OTHER를 선택했을 때만 상세 사유가 필수다(§16-5). */
    public boolean isDetailRequired() {
        return this == OTHER;
    }
}
