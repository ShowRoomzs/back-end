package showroomz.domain.order.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 검수 반려의 법적 근거 — 전자상거래법 제17조① · ②(1009 기획 수정본 5-b · 파트너 11 B1r · 소비자 C10-5).
 * 브랜드가 고르지 않고 반려 사유에서 정해진다({@link ClaimRejectReason#getLegalBasis()} · 1220 수정계획 4-1). 반려 사유와 함께 소비자에게
 * 그대로 보인다. 지금 쓰는 값은 {@link #ART17_1} · {@link #ART17_2_2}뿐이고 나머지는 이미 반려된 행을 읽으려고 남긴다.
 */
@Getter
@RequiredArgsConstructor
public enum ClaimRejectLegalBasis {
    ART17_1("전자상거래법 제17조① · 청약철회 기간 경과"),
    ART17_2_1("전자상거래법 제17조②1호 · 소비자 책임으로 멸실·훼손"),
    ART17_2_2("전자상거래법 제17조②2호 · 사용·소비로 가치 현저히 감소"),
    ART17_2_3("전자상거래법 제17조②3호 · 시간 경과로 재판매 곤란"),
    ART17_2_5("전자상거래법 제17조②5호 · 복제 가능 상품 포장 훼손");

    private final String label;
}
