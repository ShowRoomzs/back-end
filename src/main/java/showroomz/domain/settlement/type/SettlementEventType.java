package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 정산 이력(44 어드민 설계서 1-1) — 07b 처리 이력 문구와 1:1. 조정 계열은 이슈 스레드 모듈이 포트를 통해 쓴다. */
@Getter
@RequiredArgsConstructor
public enum SettlementEventType {
    CREATED("정산 생성 · 금액 공개"),
    ADJUSTMENT_REQUESTED("정산 조정 요청"),
    ADJUSTMENT_COUNTERED("다른 금액 제안"),
    ADJUSTMENT_REJECTED("조정 반대"),
    ADJUSTMENT_ACCEPTED("조정 동의"),
    ADJUSTMENT_DEADLINE_NOTICED("합의 기한 D-1 안내"),
    ADJUSTMENT_EXPIRED("합의 기한 지남"),
    /** 요청자 철회(1021 기-14). */
    ADJUSTMENT_WITHDRAWN("조정 요청 철회"),
    AUTO_CONFIRMED("자동 확정"),
    CONFIRMED_BY_AGREEMENT("합의 확정"),
    CONFIRMED_BY_EXPIRY("기한 만료 확정"),
    CONFIRMED_BY_WITHDRAWAL("철회 확정"),
    /** 확정일 기준 사업자 여부 · 과세유형이 생성 때와 달라 실지급을 다시 계산함(2026-12-10 2-3). */
    TAX_PROFILE_APPLIED("확정일 기준 증빙 반영"),
    TAX_INVOICE_REQUESTED("세금계산서 발행 요청"),
    TAX_INVOICE_SUBMITTED("세금계산서 파일 제출"),
    TAX_INVOICE_VERIFIED("세금계산서 확인"),
    TAX_INVOICE_REJECTED("세금계산서 반려"),
    BRAND_INVOICE_ISSUED("수수료 세금계산서 발행본 등록"),
    /** 간이과세자(발급 불가) 현금영수증(2026-12-10 2-2) — 제출 · 브랜드 확인 · 자동 확인 · 브랜드 반려. */
    /** 운영자가 제출 기한이 지난 현금영수증을 요청함(68 계획 · AI-27). */
    CASH_RECEIPT_REQUESTED("현금영수증 요청"),
    CASH_RECEIPT_SUBMITTED("현금영수증 파일 제출"),
    CASH_RECEIPT_CONFIRMED("현금영수증 확인"),
    CASH_RECEIPT_REJECTED("현금영수증 반려"),
    PAYOUT_REQUESTED("지급 지시"),
    PAYOUT_PAID("지급 완료"),
    PAYOUT_FAILED("지급 실패"),
    PAYOUT_RETRIED("재지급"),
    PAYOUT_DEFERRED("지급 연기 · 잔액 부족"),
    /** PG 셀러 등록 실패 · 본인인증 · KYC 대기로 수취자 행 보류(44 토스 설계서 4-3). */
    PAYOUT_BLOCKED("지급 보류"),
    /** 계정 정지 해제로 브랜드 몫 지급 보류가 풀림 — 해제 다음 영업일 지급(52 설계서 6-2). */
    PAYOUT_HOLD_RELEASED("지급 보류 해제"),
    /** 결과 조회에서 사람이 봐야 할 것 — PG 보류 · 지급액 불일치 · 지급 미실행(5-4 · 9-2). */
    PAYOUT_CHECK_REQUIRED("지급 확인 필요"),
    WITHHOLDING_RECEIPT_GENERATED("원천징수영수증 생성"),
    /** 비사업자 주민등록번호 미등록 — 지급은 진행하고 영수증 생성만 미룬다(1021 기-12). */
    WITHHOLDING_RECEIPT_SKIPPED("원천징수영수증 생성 보류"),
    CLAWBACK_REGISTERED("차감 발생"),
    CLAWBACK_APPLIED("차감 반영"),
    CLAWBACK_UNRECOVERABLE("차감 미회수"),
    /** 확인 기간 중 환불 — 클로백 대신 재계산 · 확인 기간 재시작(1021 기-13 【잠정】). */
    RECALCULATED("재계산 · 확인 기간 재시작");

    private final String label;
}
