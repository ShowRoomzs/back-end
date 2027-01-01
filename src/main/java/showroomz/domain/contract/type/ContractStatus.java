package showroomz.domain.contract.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Set;

/**
 * 계약 상태 9종 — 파트너·스튜디오·어드민 3서피스 공통(§25-2).
 *
 * <p>「서명 진행중」을 쪼개지 않는다. B4 · B4a · B4c는 전부 {@link #SIGNING}이고 화면 분기는
 * brandSignedAt · creatorSignedAt 두 값의 조합으로 FE가 고른다. 서버가 SIGNING_MY_TURN 같은
 * 값을 만들면 조합 4개가 상태값으로 폭발한다.
 *
 * <p>1021 결정 노트 기-05 【잠정】 — 계약은 <b>양측 서명 완료 순간 성립</b>하고(established_at), 운영자는 「공구 생성」만 한다.
 * 성립 뒤 · 공구 오픈 전에는 {@link #TERMINATED 해지}로 종결할 수 있다(1021 설계서 1-4). 취소({@link #CANCELED})는 성립 전
 * ({@link #SIGNING})에만 남긴다 — 성립된 계약을 「취소」하는 길을 닫아 두 종결이 겹치지 않게 한다.
 */
@Getter
@RequiredArgsConstructor
public enum ContractStatus {

    DRAFT("작성중", ContractStatusTone.NEUTRAL, false),
    REVIEW_PENDING("검토 대기", ContractStatusTone.INFO, false),
    REVIEW_REJECTED("검토 반려", ContractStatusTone.WARNING, false),
    SIGNING("서명 대기", ContractStatusTone.INFO, false),
    CONCLUSION_PENDING("공구 생성 대기", ContractStatusTone.INFO, false),
    CONCLUDED("계약 성립", ContractStatusTone.SUCCESS, true),
    DECLINED("거절", ContractStatusTone.DANGER, true),
    EXPIRED("만료", ContractStatusTone.NEUTRAL, true),
    CANCELED("취소", ContractStatusTone.NEUTRAL, true),
    /** 해지 — 성립 뒤 · 공구 오픈 전 종결(기-05). 생성된 공구도 함께 종결된다. */
    TERMINATED("해지", ContractStatusTone.NEUTRAL, true);

    private final String label;
    private final ContractStatusTone tone;
    /** 종료 상태(성공·실패 불문) — 진행 중이 아니다. */
    private final boolean closed;

    /**
     * 편집 허용 집합. §25-4의 잠금 구간(검토 대기 이후 전 구간, 검토 반려만 예외)을
     * FE 비활성이 아니라 서버 권한으로 집행한다(설계서 0-4).
     */
    public static final Set<ContractStatus> EDITABLE = Set.of(DRAFT, REVIEW_REJECTED);

    /**
     * 브랜드 삭제 허용 집합 — 아직 상대에게 나가지 않은 계약({@link #RECEIVED_BY_CREATOR} 밖)만.
     * 검토 대기는 어드민이 보고 있는 중이라 [요청 취소]로 먼저 되돌려야 한다.
     */
    public static final Set<ContractStatus> DELETABLE = Set.of(DRAFT, REVIEW_REJECTED);

    /**
     * 운영자의 [계약 취소]가 허용되는 구간 — 서명 요청 발송 이후 체결 전까지다.
     *
     * <p><b>브랜드에게는 계약 취소가 없다.</b> 발송 전의 되돌림은 [요청 취소](검토 대기 → 작성중)뿐이고,
     * 발송 이후는 모두싸인에 양측 서명 요청이 나가 있어 요청을 거둘 수 있는 운영자만 취소한다.
     *
     * <p>성립 전({@link #SIGNING})만 — 양측 서명이 끝나 성립한 뒤({@link #CONCLUSION_PENDING} 이후)는 {@link #TERMINABLE 해지}다
     * (1021 설계서 1-0 ③ · Q2).
     */
    public static final Set<ContractStatus> ADMIN_CANCELABLE = Set.of(SIGNING);

    /** 해지 허용 구간 — 성립 뒤(공구 생성 대기 · 체결완료). 공구가 오픈 전(준비중 · 준비완료)인지는 서비스가 본다(1021 설계서 1-4). */
    public static final Set<ContractStatus> TERMINABLE = Set.of(CONCLUSION_PENDING, CONCLUDED);

    /** 재작성(이 조건으로 새 계약 작성) 허용 구간 — 진행 중 계약의 복제는 기획이 다룬 적 없다(설계서 4-3). */
    public static final Set<ContractStatus> DUPLICABLE = Set.of(CONCLUDED, DECLINED, EXPIRED, CANCELED, TERMINATED);

    /**
     * 인플루언서에게 <b>도착한</b> 계약의 상태 집합(§27 설계서 1-1).
     *
     * <p>DRAFT · REVIEW_PENDING · REVIEW_REJECTED는 브랜드 전용이다. 이 계약들도 creator_id가
     * 이미 채워져 있으므로(§25-5-1) creator_id만으로 조회하면 브랜드가 보내지도 않은 계약이,
     * 운영자가 반려한 계약까지 인플루언서 목록에 뜬다.
     *
     * <p>가시성은 필터가 아니라 권한이다 — 이 집합을 탭 enum이 아니라 상태 enum에 두는 이유는
     * 탭이 늘거나 바뀌어도 「무엇이 도착한 계약인가」의 정의는 한 곳에 남아야 하기 때문이다.
     */
    public static final Set<ContractStatus> RECEIVED_BY_CREATOR =
            Set.of(SIGNING, CONCLUSION_PENDING, CONCLUDED, DECLINED, EXPIRED, CANCELED, TERMINATED);

    /** 스튜디오 대화 헤더의 [계약 보기] — 서명 대기 · 성립(공구 생성 대기 포함). 거절 · 만료 · 취소 · 해지는 넣지 않는다. */
    public static final Set<ContractStatus> SHOWN_IN_THREAD_HEADER = Set.of(SIGNING, CONCLUSION_PENDING, CONCLUDED);

    /**
     * 체결 전 진행 구간 — 아직 종결되지 않았고 체결도 되지 않은 계약. 이 계약들의 상품 옵션은 곧 계약서에
     * 박히거나(검토·서명) 브랜드가 다시 고칠 것이라 상품 관리에서 옵션 구조를 바꾸면 안 된다(옵션 계획서 6-1).
     */
    public static final Set<ContractStatus> BEFORE_CONCLUSION =
            Set.of(DRAFT, REVIEW_PENDING, REVIEW_REJECTED, SIGNING, CONCLUSION_PENDING);

    /**
     * 브랜드 손을 떠난 체결 전 계약(운영팀 검토 · 서명 · 공구 생성 대기) — 담긴 상품을 삭제할 수 없다(1220 수정계획 6-1).
     * 작성 중 · 검토 반려는 막지 않는다 — 다음 검토 요청에서 「진열 상품 아님」으로 걸린다.
     */
    public static final Set<ContractStatus> SUBMITTED_BEFORE_CONCLUSION =
            Set.of(REVIEW_PENDING, SIGNING, CONCLUSION_PENDING);

    public boolean isEditable() {
        return EDITABLE.contains(this);
    }

    public boolean isDeletable() {
        return DELETABLE.contains(this);
    }
}
