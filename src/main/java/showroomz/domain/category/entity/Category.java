package showroomz.domain.category.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import showroomz.domain.product.type.ProductNoticeExtraRule;
import showroomz.domain.product.type.ProductNoticeType;

import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "category")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "category_id")
    private Long categoryId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Category parent;

    @OneToMany(mappedBy = "parent", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Category> children = new ArrayList<>();

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "`order`")
    private Integer order;

    @Column(name = "icon_url", length = 2048)
    private String iconUrl;

    /** 기본 목록 코드(대×10000 + 중×100 + 소) — 운영팀이 추가한 카테고리는 null. */
    @Column(name = "catalog_code", unique = true)
    private Integer catalogCode;

    /** 새 목록 전의 옛 카테고리 — 이미 쓰는 상품은 그대로지만 새로 고를 수 없다(64 설계서 2-2). */
    @Column(name = "legacy", nullable = false)
    private boolean legacy;

    /** 기본 고시 양식 — 소분류에만 있다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "default_notice_type", length = 40)
    private ProductNoticeType defaultNoticeType;

    /** 품목에 따라 바뀔 수 있는 양식 · 안내 — 「이 품목은 양식이 바뀔 수 있어요」. */
    @Enumerated(EnumType.STRING)
    @Column(name = "alternative_notice_type", length = 40)
    private ProductNoticeType alternativeNoticeType;

    @Column(name = "notice_guide", length = 200)
    private String noticeGuide;

    @Enumerated(EnumType.STRING)
    @Column(name = "notice_extra_rule", length = 30)
    private ProductNoticeExtraRule noticeExtraRule;

    /** 이 카테고리의 기본 양식 — 정하지 않은 카테고리(옛 목록 · 운영팀 추가)는 예전처럼 화장품이다. */
    public ProductNoticeType noticeTypeOrDefault() {
        return defaultNoticeType != null ? defaultNoticeType : ProductNoticeType.COSMETICS;
    }
}

