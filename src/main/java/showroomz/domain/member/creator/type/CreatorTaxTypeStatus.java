package showroomz.domain.member.creator.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 과세유형 운영팀 확인 상태(개편정리 업데이트 2026-12-10 2-1). 온보딩에서 고른 값은 확인 전에도 저장한다({@code PENDING}) — 증빙 판정은
 * 확인 여부와 무관하게 저장된 값을 쓴다. 반려는 없다 — 홈택스와 다르면 운영팀이 바로 바꾼다(1226 AF-46). 변경 요청 승인으로 바뀐 값은 운영자가 이미 확인한 것이라 바로 {@code VERIFIED}다.
 */
@Getter
@RequiredArgsConstructor
public enum CreatorTaxTypeStatus {
    PENDING("확인 중"),
    VERIFIED("확인 완료");

    private final String label;
}
