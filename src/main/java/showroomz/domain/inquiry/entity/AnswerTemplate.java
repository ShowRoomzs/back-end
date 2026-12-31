package showroomz.domain.inquiry.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import showroomz.domain.inquiry.type.ProductInquiryType;
import showroomz.domain.common.BaseTimeEntity;
import showroomz.domain.member.seller.entity.Seller;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "ANSWER_TEMPLATE")
public class AnswerTemplate extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ANSWER_TEMPLATE_ID")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "SELLER_ID", nullable = false)
    private Seller seller;

    @Column(name = "TITLE", nullable = false, length = 30)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "CATEGORY", nullable = false)
    private ProductInquiryType category;

    @Column(name = "CONTENT", nullable = false, length = 1000)
    private String content;

    /** 「사용 여부」는 없앴다(1226 U-9) — 늘 true 다. 안 쓰는 템플릿은 지운다. */
    @Column(name = "IS_ACTIVE", nullable = false)
    private boolean isActive = true;

    @Builder
    public AnswerTemplate(Seller seller, String title, ProductInquiryType category, String content) {
        this.seller = seller;
        this.title = title;
        this.category = category;
        this.content = content;
    }

    public void update(String title, ProductInquiryType category, String content) {
        this.title = title;
        this.category = category;
        this.content = content;
        this.isActive = true;
    }
}
