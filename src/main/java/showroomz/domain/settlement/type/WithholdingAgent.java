package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 원천징수의무자(개편정리 업데이트 2026-12-10 1 · 2-2) — 리워드 지급 의무자인 브랜드다(소득세법 127조②). SHOWROOMZ 는 위임받아 계산 · 공제 ·
 * 영수증 발급을 한다. 실제 신고 주체는 자문 대기라 신고 자료 생성까지만 개발한다.
 */
@Getter
@RequiredArgsConstructor
public enum WithholdingAgent {
    BRAND("브랜드");

    private final String label;
}
