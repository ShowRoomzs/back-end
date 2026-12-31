package showroomz.domain.product.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import showroomz.domain.category.entity.Category;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.service.ProductDescriptionSanitizer;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.domain.product.type.ProductGender;
import showroomz.domain.product.type.ProductGroupBuyStatus;
import showroomz.domain.product.type.ProductHideReasonType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "product")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_id")
    private Long productId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "market_id", nullable = false)
    private Market market;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "seller_product_code", length = 100)
    private String sellerProductCode;

    @Column(name = "thumbnail_url", length = 2048)
    private String thumbnailUrl;

    @Column(name = "regular_price", nullable = false)
    private Integer regularPrice;

    @Column(name = "sale_price", nullable = false)
    private Integer salePrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private ProductGender gender;

    @Enumerated(EnumType.STRING)
    @Column(name = "display_status", nullable = false, length = 32)
    private ProductDisplayStatus displayStatus = ProductDisplayStatus.DISPLAY;

    @Enumerated(EnumType.STRING)
    @Column(name = "group_buy_status", nullable = false, length = 32)
    private ProductGroupBuyStatus groupBuyStatus = ProductGroupBuyStatus.NOT_CONNECTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_display_status", length = 32)
    private ProductDisplayStatus previousDisplayStatus;

    @Column(name = "is_out_of_stock_forced", nullable = false)
    private Boolean isOutOfStockForced = false;

    @Column(name = "is_recommended", nullable = false)
    private Boolean isRecommended = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "hide_reason_type", length = 64)
    private ProductHideReasonType hideReasonType;

    @Column(name = "hide_detail", length = 500)
    private String hideDetail;

    /** 개봉 · 사용 시 청약철회 제한 표시(수정요청 C · 전자상거래법 제17조②) — 기본 적용. 문구는 브랜드 설정 또는 기본 문구. */
    @Column(name = "opened_withdrawal_restricted", nullable = false)
    private boolean openedWithdrawalRestricted = true;

    @Column(name = "product_notice", columnDefinition = "json")
    private String productNotice;

    /** 고시 양식(수정요청 AE · 64 설계서) — {@link #productNotice} 의 칸 구성을 정한다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "notice_type", nullable = false, length = 40)
    private showroomz.domain.product.type.ProductNoticeType noticeType = showroomz.domain.product.type.ProductNoticeType.COSMETICS;

    /** 소분류 기본과 다른 양식을 브랜드가 직접 골랐다 — 공구 전 검토에서 운영팀이 본다. */
    @Column(name = "notice_type_overridden", nullable = false)
    private boolean noticeTypeOverridden;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "modified_at")
    private Instant modifiedAt;

    /** 재검토 대기 중 브랜드가 마지막으로 고친 시각(1226 AG-2) — 재검토 기한의 기준. 재검토 대기가 아니면 null. */
    @Column(name = "brand_edited_at")
    private Instant brandEditedAt;

    /** 브랜드가 삭제한 시각(1220 수정계획 6-1). 주문 · 계약이 옵션을 참조해 행은 남기고 숨긴다. 삭제 전이면 null. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    // 상품 번호 (SRZ-YYYYMMDD-XXX 형식)
    @Column(name = "product_number", unique = true, length = 50)
    private String productNumber;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductImage> productImages = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductOptionGroup> optionGroups = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductVariant> variants = new ArrayList<>();

    /** 저장할 때 허용 태그만 남긴다(AF-57). */
    public void setDescription(String description) {
        this.description = ProductDescriptionSanitizer.sanitize(description);
    }

    /** 읽을 때도 한 번 더 거른다 — 규칙이 생기기 전에 저장된 설명까지 안전하게(응답마다 따로 부르지 않는다). */
    public String getDescription() {
        return ProductDescriptionSanitizer.sanitize(description);
    }

    /** 삭제 = 숨김. 미진열로 함께 내려 소비자 목록 · 검색 · 결제에서 바로 빠지게 한다. */
    public void markDeleted(Instant now) {
        this.deletedAt = now;
        this.displayStatus = ProductDisplayStatus.HIDDEN;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (modifiedAt == null) {
            modifiedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        modifiedAt = Instant.now();
    }
}

