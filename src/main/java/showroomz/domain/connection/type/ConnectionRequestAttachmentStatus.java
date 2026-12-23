package showroomz.domain.connection.type;

/** 연결 요청 첨부(61 설계서 2-6). */
public enum ConnectionRequestAttachmentStatus {
    /** presign 만 받음 — 실제로 올라갔는지 모른다. */
    PENDING,
    /** HeadObject 로 실재 · 크기 · 타입을 확인함 — 요청에 붙일 수 있다. */
    UPLOADED,
    /** HeadObject 결과가 규칙 밖(크기 · 타입) — 객체는 지웠고 행만 남긴다. */
    REJECTED,
    /** 대화방 첨부로 옮김(P2 — 이미 연결된 사람에게 보낼 때). */
    MOVED
}
