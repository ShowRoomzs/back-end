package showroomz.domain.performance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공구 상품별 상세 조회 확정값(12-03new 수정요청 I-5) — {@link GroupBuyTrafficSnapshot} 과 같은 때 저장한다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "group_buy_product_view_snapshot",
        uniqueConstraints = @UniqueConstraint(name = "uk_group_buy_product_view_snapshot", columnNames = {"group_buy_id", "product_id"}))
public class GroupBuyProductViewSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "snapshot_id")
    private Long id;

    @Column(name = "group_buy_id", nullable = false)
    private Long groupBuyId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "view_count", nullable = false)
    private long viewCount;

    @Column(name = "viewer_count", nullable = false)
    private long viewerCount;

    public GroupBuyProductViewSnapshot(Long groupBuyId, Long productId, long viewCount, long viewerCount) {
        this.groupBuyId = groupBuyId;
        this.productId = productId;
        this.viewCount = viewCount;
        this.viewerCount = viewerCount;
    }
}
