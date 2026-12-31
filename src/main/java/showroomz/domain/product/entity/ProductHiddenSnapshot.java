package showroomz.domain.product.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 운영자가 미진열한 순간의 상품 정보(1226 AF-55) — 상품마다 최신 1건. 다시 진열하면 지운다. */
@Entity
@Table(name = "product_hidden_snapshot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductHiddenSnapshot {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "snapshot_json", nullable = false, columnDefinition = "mediumtext")
    private String snapshotJson;

    @Column(name = "taken_at", nullable = false)
    private LocalDateTime takenAt;

    public ProductHiddenSnapshot(Long productId, String snapshotJson, LocalDateTime takenAt) {
        this.productId = productId;
        this.snapshotJson = snapshotJson;
        this.takenAt = takenAt;
    }
}
