package showroomz.domain.connection.type;

/** 연결 요청이 생긴 길(61 설계서 2-6). */
public enum ConnectionRequestOrigin {
    /** 브랜드가 쇼룸 검색 · 제안 보내기에서 보냄. */
    BRAND,
    /** 미가입 초대 링크로 들어온 사람이 승인 · 로그인할 때 생김(P3). */
    INVITE
}
