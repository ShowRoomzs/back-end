package showroomz.domain.contract.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 고정 지급비 지급 시점 — 정의 툴팁은 1021 결정 노트 기-28(파트너 08 · 어드민 01).
 * 4택(계약서 생성규격 v1.3 ⓕ · 수정요청 J-1) — {@link #printText}는 계약서 제7조②에 그대로 인쇄하는 변호사 문구다.
 */
@Getter
@RequiredArgsConstructor
public enum FixedFeeTrigger {
    CONTRACT_SIGNED("계약 체결 후", "양측 서명이 끝나 계약이 성립한 때",
            "본 계약이 성립한 날(제3조 제1항에 따라 갑과 을이 모두 전자서명을 마친 날을 말한다)"),
    POST_REGISTERED("공구 게시물 등록 후", "운영자 오픈 승인 후 게시물이 쇼룸에 노출된 때",
            "게시물 등록이 완료된 날(공동구매 오픈 승인 후 게시물이 노출된 날을 말한다)"),
    GROUP_BUY_ENDED("공구 종료 후", "공구가 끝난 때 — 조기 마감 · 중단 포함",
            "공동구매가 종료(중단을 포함한다)된 날"),
    SETTLEMENT_COMPLETED("정산 완료 후", "정산 지급이 완료된 때",
            "정산이 완료된 날(정산에 따른 지급이 완료된 날을 말한다)");

    private final String label;
    /** 지급 시점의 정의(툴팁) — 「그 뒤 N영업일 안에 지급」은 설정값({@code contract.fixed-fee-payment-business-days}). */
    private final String description;
    /** 계약서 제7조② 인쇄 문구(생성규격 §4-4 표). */
    private final String printText;
}
