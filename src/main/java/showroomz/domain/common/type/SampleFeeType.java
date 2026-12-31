package showroomz.domain.common.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 샘플 비용(결정 7-111 · 69 계획 3-1) — 제안서와 계약이 같은 규칙을 쓴다. 저장은 금액 하나로 한다: 무료 0 · 유료 1원 이상 ·
 * 샘플을 주지 않으면 비움. 인플루언서가 브랜드에 직접 보내는 돈이라 결제 · 정산에는 넣지 않는다.
 */
@Getter
@AllArgsConstructor
public enum SampleFeeType {
    FREE("무료"),
    PAID("유료");

    private final String label;

    /**
     * 저장할 금액. 종류를 보내지 않으면 금액으로 본다(금액도 없으면 무료). 유료인데 1원보다 작으면 비운다 — 「금액을 적지 않은 유료」로 남아
     * 검사에 걸린다.
     */
    public static Integer feeToStore(SampleFeeType type, Integer fee) {
        if (type == FREE) {
            return 0;
        }
        if (type == null && fee == null) {
            return 0;
        }
        if (type == null && fee == 0) {
            return 0;
        }
        return fee == null || fee < 1 ? null : fee;
    }

    /** 샘플을 주는 건의 종류 — 금액이 비었으면 「금액을 적지 않은 유료」. */
    public static SampleFeeType of(Integer storedFee) {
        return storedFee != null && storedFee == 0 ? FREE : PAID;
    }
}
