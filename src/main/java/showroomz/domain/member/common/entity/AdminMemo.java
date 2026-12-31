package showroomz.domain.member.common.entity;

import showroomz.domain.member.common.service.AdminMemoPolicy;

import java.time.LocalDateTime;

/**
 * 관리자 메모 한 건 — 회원 유형별 메모 엔티티(브랜드 · 인플루언서)가 구현한다. 저장하면 아무도 고치거나 지울 수 없다
 * (68 계획 · AF-59 · 결정 7-33 — 67 의 「작성자 본인 24시간」 규칙을 없앴다).
 */
public interface AdminMemo {

    Long getAuthorId();

    LocalDateTime getCreatedAt();

    default boolean isAuthor(Long operatorId) {
        return getAuthorId() != null && getAuthorId().equals(operatorId);
    }
}
