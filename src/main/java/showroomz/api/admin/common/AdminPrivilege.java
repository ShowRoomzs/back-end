package showroomz.api.admin.common;

import org.springframework.stereotype.Component;

/**
 * 운영자 권한 판정의 단일 지점(53 설계서 0-12 · 2-1). 기획의 「최고관리자」는 {@code RoleType.ADMIN} 이다(2026-12-29 결정 · 등급을 따로 만들지
 * 않는다). 등급이 생기면 이 클래스만 고친다 — 호출부에서 역할을 직접 비교하지 않는다.
 */
@Component
public class AdminPrivilege {

    /** 본인확인 정보 · 계좌번호 마스킹 해제. */
    public boolean canUnmaskPrivacy(Long operatorId) {
        return operatorId != null;
    }
}
