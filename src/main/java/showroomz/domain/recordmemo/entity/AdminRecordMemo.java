package showroomz.domain.recordmemo.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.member.common.entity.AdminMemo;
import showroomz.domain.member.common.service.AdminMemoPolicy;
import showroomz.domain.recordmemo.type.RecordMemoTarget;

import java.time.LocalDateTime;

/**
 * 거래 기록 운영자 메모(68 계획 3-10) — 주문 · 반품·교환 · 환불 · 정산이 한 테이블. 300자 · 쌓이기만 하고 고치거나 지울 수 없다(AF-59) ·
 * 운영자만 본다. 여러 건 화면에서 쓴 메모는 대상마다 한 행씩 같은 글로 저장한다.
 */
@Entity
@Table(name = "admin_record_memo",
        indexes = @Index(name = "idx_admin_record_memo_target", columnList = "target_type, target_id, memo_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminRecordMemo implements AdminMemo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "memo_id")
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 16)
    private RecordMemoTarget targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    /** 작성 당시 운영자 이름 — 이름이 바뀌어도 그때 이름으로 보인다. */
    @Column(name = "author_name", nullable = false, length = 64)
    private String authorName;

    @Column(name = "content", nullable = false, length = AdminMemoPolicy.MAX_LENGTH)
    private String content;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static AdminRecordMemo write(RecordMemoTarget targetType, Long targetId, Long authorId, String authorName,
                                        String content, LocalDateTime now) {
        AdminRecordMemo memo = new AdminRecordMemo();
        memo.targetType = targetType;
        memo.targetId = targetId;
        memo.authorId = authorId;
        memo.authorName = authorName;
        memo.content = content;
        memo.createdAt = now;
        return memo;
    }
}
