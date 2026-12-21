package showroomz.domain.settlement.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Set;

/**
 * 수취자 화면의 지급 실패 사유(수정요청 Y-14 · Z-8 「실패 사유 값을 응답에 담아 주세요」). 저장 값은 수취자 행의 {@code fail_code}
 * — {@link PayoutBlockReason} 이름 · 어댑터 코드({@code BANK_REJECTED} · {@code REJECTED_BY_PG} · {@code INICIS_xx})다. 화면에는 셋으로 묶는다.
 */
@Getter
@RequiredArgsConstructor
public enum PayoutFailureReason {
    ACCOUNT_HOLDER_MISMATCH("예금주와 계좌가 맞지 않음"),
    /** 계좌가 없거나 쓸 수 없다 — 해지 · 형식 오류 · 미지원 은행 · 은행 반송. 계좌를 바꿔야 다시 보낼 수 있다. */
    ACCOUNT_UNAVAILABLE("계좌를 사용할 수 없음"),
    OTHER("은행에서 입금이 돌아옴");

    private static final Set<String> ACCOUNT_UNAVAILABLE_CODES = Set.of(PayoutBlockReason.ACCOUNT_MISSING.name(),
            PayoutBlockReason.ACCOUNT_INVALID.name(), PayoutBlockReason.UNSUPPORTED_BANK.name(), "BANK_REJECTED");

    private final String label;

    public static PayoutFailureReason of(String failCode) {
        if (PayoutBlockReason.ACCOUNT_HOLDER_MISMATCH.name().equals(failCode)) {
            return ACCOUNT_HOLDER_MISMATCH;
        }
        return failCode != null && ACCOUNT_UNAVAILABLE_CODES.contains(failCode) ? ACCOUNT_UNAVAILABLE : OTHER;
    }
}
