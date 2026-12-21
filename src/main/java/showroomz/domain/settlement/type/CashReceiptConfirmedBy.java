package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 현금영수증 확인 주체(개편정리 업데이트 2026-12-10 2-2) — 세금계산서(운영팀 확인)와 주체가 다르다. */
@Getter
@RequiredArgsConstructor
public enum CashReceiptConfirmedBy {
    /** 브랜드가 파트너센터에서 확인. */
    BRAND("브랜드 확인"),
    /** 제출 + 2영업일 동안 반려가 없어 자동 확인. */
    AUTO("자동 확인");

    private final String label;
}
