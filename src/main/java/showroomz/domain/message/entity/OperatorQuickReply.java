package showroomz.domain.message.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 운영팀 채널의 자주 쓰는 답변(68 계획 · AJ-53) — 운영자 모두가 함께 쓰는 목록 하나. */
@Entity
@Table(name = "operator_quick_reply")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperatorQuickReply {

    public static final int NAME_MAX = 100;
    public static final int CONTENT_MAX = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "quick_reply_id")
    private Long id;

    @Column(name = "name", nullable = false, length = NAME_MAX)
    private String name;

    @Column(name = "content", nullable = false, length = CONTENT_MAX)
    private String content;

    @Column(name = "updated_by", nullable = false)
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static OperatorQuickReply of(String name, String content, Long operatorId, LocalDateTime now) {
        OperatorQuickReply reply = new OperatorQuickReply();
        reply.change(name, content, operatorId, now);
        return reply;
    }

    public void change(String name, String content, Long operatorId, LocalDateTime now) {
        this.name = name;
        this.content = content;
        this.updatedBy = operatorId;
        this.updatedAt = now;
    }
}
