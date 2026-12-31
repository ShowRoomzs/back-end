package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 차감 상태(44 어드민 설계서 1-1 · 6절) — 라벨 · 톤을 enum 이 든다. */
@Getter
@RequiredArgsConstructor
public enum ClawbackStatus {
    PENDING("차감 예정", SettlementTone.NEUTRAL),
    APPLIED("차감 반영", SettlementTone.INFO),
    /**
     * 차감할 다음 정산이 없다(상대 탈퇴 등) — 「청구 전」(68 계획 · AI-5). 브랜드 측은 운영자가 따로 청구한다([청구 완료 처리] → {@link #CLAIMED}).
     * 인플루언서에게는 청구하지 않아 인플루언서 측은 이 값에 머문다. 저장 값은 옛 이름 그대로 둔다(이관 없음).
     */
    UNRECOVERABLE("청구 전", SettlementTone.WARNING),
    /** 청구 완료 — 입금을 기다린다(할 일에서 빠지고 14일 지나면 「입금 확인」으로 다시 나온다 · AI-27 ②). */
    CLAIMED("입금 대기", SettlementTone.INFO),
    /** 입금 완료. */
    RECOVERED("입금 완료", SettlementTone.SUCCESS);

    private final String label;
    private final SettlementTone tone;
}
