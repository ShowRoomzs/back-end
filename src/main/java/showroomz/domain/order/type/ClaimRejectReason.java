package showroomz.domain.order.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 검수 거절 사유(35 설계서 1-6) — 상세 설명은 사유와 무관하게 전부 필수다. 법적 근거는 사유에서 정해진다(1220 수정계획 4-1) —
 * 「상품 불일치」 · 「기타」는 청약철회 제한 사유가 아니라 근거가 없다(null).
 */
@Getter
@RequiredArgsConstructor
public enum ClaimRejectReason {
    USED("개봉·사용 흔적", ClaimRejectLegalBasis.ART17_2_2, true),
    /** 고를 수 없다(제17조②1호 단서 — 내용을 확인하려고 포장을 훼손한 것은 제한 사유가 아니다). 이미 반려된 행을 읽으려고 남긴다. */
    PACKAGE_DAMAGED("포장 훼손", null, false),
    PRODUCT_MISMATCH("상품 불일치", null, true),
    PERIOD_EXPIRED("기간 경과", ClaimRejectLegalBasis.ART17_1, true),
    ETC("기타", null, true);

    private final String label;
    private final ClaimRejectLegalBasis legalBasis;
    /** 지금 반려할 때 고를 수 있는가. */
    private final boolean selectable;
}
