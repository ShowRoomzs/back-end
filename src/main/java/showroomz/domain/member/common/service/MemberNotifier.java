package showroomz.domain.member.common.service;

import java.time.LocalDateTime;

import showroomz.domain.member.common.type.MemberType;

/**
 * 회원 조치 알림 포트(§51-2 「사유가 알림으로 발송된다」 · §51-5 반려 사유 통지 · 정합 계획서 R1-4) — 브랜드 · 인플루언서 조치가 이 한 곳을
 * 부른다. 발송 인프라가 생기면 구현체 하나만 바꾼다. 호출 지점은 전부 커밋 뒤({@code AfterCommit})다.
 *
 * <p>운영팀 채널의 시스템 카드(계정 정지 · 해제)는 알림이 아니다 — 조치와 같은 트랜잭션에서 따로 붙는다.
 */
public interface MemberNotifier {

    void suspended(MemberType type, Long memberId, String reasonLabel);

    void released(MemberType type, Long memberId);

    /**
     * 탈퇴 승인 — 수신처 · 이름은 파기 전에 읽은 값이다(브랜드 로그인 이메일 · 마켓명 / 인플루언서 업무 이메일 · 쇼룸명). 알림함은 볼 수 없으니
     * 메일로만 알린다(51 설계서 8절 D-3).
     */
    void withdrawalApproved(MemberType type, Long memberId, String recipient, String memberName, LocalDateTime processedAt);

    /** 탈퇴 반려 — 알림함 + 메일(사유 · 운영자 안내). 수신처가 없으면 메일은 건너뛴다. */
    void withdrawalRejected(MemberType type, Long memberId, String recipient, String memberName, String reasonLabel,
                            String note, LocalDateTime processedAt);

    /** 스튜디오 계좌 변경 뒤 실명 확인 실패(50 설계서 6-7). */
    void accountVerificationFailed(Long creatorId, String reasonLabel);

    /** 인플루언서 사업자 구분 변경 승인(§16-2a) — 수신은 업무 이메일. */
    void businessTypeChangeApproved(Long creatorId, String businessEmail, String requestCode);

    /** 인플루언서 사업자 구분 변경 반려(§16-5 — 정형 문구 + 상세 사유 가공 없이). */
    void businessTypeChangeRejected(Long creatorId, String businessEmail, String requestCode, String reasonLabel);

    /** 인플루언서 과세유형 변경 요청 승인(12-10 2-1) — 그날부터 확정되는 정산에 적용. */
    default void taxTypeChangeApproved(Long creatorId, String requestCode, String taxTypeLabel) {
    }

    /** 인플루언서 과세유형 변경 요청 반려(12-10 2-1). */
    default void taxTypeChangeRejected(Long creatorId, String requestCode, String reasonLabel) {
    }

    /** 온보딩에서 고른 과세유형을 운영팀이 확인했다(12-10 2-1). */
    default void taxTypeVerified(Long creatorId, String taxTypeLabel) {
    }

    /** 온보딩에서 고른 과세유형이 홈택스와 달라 반려했다(12-10 2-1) — 과세유형 변경 요청으로 고친다. */
    default void taxTypeRejected(Long creatorId, String note) {
    }

    /** 인플루언서 정산 계좌 변경 요청 승인(1021 기-22) — 새 계좌 실존 확인(PG)이 이어진다. */
    default void accountChangeApproved(Long creatorId, String requestCode) {
    }

    /** 인플루언서 정산 계좌 변경 요청 반려(1021 기-22) — 기존 계좌 그대로. */
    default void accountChangeRejected(Long creatorId, String requestCode, String reasonLabel) {
    }
}
