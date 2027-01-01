package showroomz.domain.inquiry.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.inquiry.type.InquiryBrandCheckCloseReason;
import showroomz.domain.inquiry.type.InquiryBrandCheckState;

import java.time.LocalDateTime;

/**
 * 소비자 1:1 문의를 브랜드에 물어본 것(68 계획 · AJ-28 · AK-44) — 문의 하나에 한 번이고 브랜드의 답도 한 번이다. 답은 운영자만 보고,
 * 소비자에게 보낼 답변은 운영자가 쓴다.
 */
@Entity
@Table(name = "inquiry_brand_check",
        uniqueConstraints = @UniqueConstraint(name = "uk_inquiry_brand_check_inquiry", columnNames = "inquiry_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InquiryBrandCheck {

    /** 보낼 글 · 브랜드의 답 모두 1,000자까지. */
    public static final int MAX_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "check_id")
    private Long id;

    @Column(name = "inquiry_id", nullable = false)
    private Long inquiryId;

    @Column(name = "market_id", nullable = false)
    private Long marketId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "thread_id", nullable = false)
    private Long threadId;

    @Column(name = "message_id")
    private Long messageId;

    @Column(name = "content", nullable = false, length = MAX_LENGTH)
    private String content;

    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "answer_content", length = MAX_LENGTH)
    private String answerContent;

    @Column(name = "answer_message_id")
    private Long answerMessageId;

    @Column(name = "answered_at")
    private LocalDateTime answeredAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "close_reason", length = 20)
    private InquiryBrandCheckCloseReason closeReason;

    public static InquiryBrandCheck request(Long inquiryId, Long marketId, Long orderId, Long threadId, String content,
                                            Long operatorId, LocalDateTime now) {
        InquiryBrandCheck check = new InquiryBrandCheck();
        check.inquiryId = inquiryId;
        check.marketId = marketId;
        check.orderId = orderId;
        check.threadId = threadId;
        check.content = content;
        check.requestedBy = operatorId;
        check.requestedAt = now;
        return check;
    }

    public void attachCard(Long messageId) {
        this.messageId = messageId;
    }

    public void answer(String content, Long messageId, LocalDateTime now) {
        this.answerContent = content;
        this.answerMessageId = messageId;
        this.answeredAt = now;
    }

    /** 기다리는 동안에만 닫는다 — 브랜드가 이미 답했으면 그대로 둔다. */
    public boolean close(InquiryBrandCheckCloseReason reason, LocalDateTime now) {
        if (getState() != InquiryBrandCheckState.REQUESTED) {
            return false;
        }
        this.closeReason = reason;
        this.closedAt = now;
        return true;
    }

    public InquiryBrandCheckState getState() {
        if (answeredAt != null) {
            return InquiryBrandCheckState.ANSWERED;
        }
        return closedAt != null ? InquiryBrandCheckState.CLOSED : InquiryBrandCheckState.REQUESTED;
    }
}
