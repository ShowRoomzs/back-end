package showroomz.domain.proposal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 제안서 상품 행(61 설계서 2-2) — 옵션은 저장하지 않는다(사본을 만들 때 상품 관리의 옵션을 읽는다). */
@Entity
@Table(name = "proposal_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "proposal_item_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proposal_id", nullable = false)
    private Proposal proposal;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;

    @Column(name = "group_buy_price", nullable = false)
    private Integer groupBuyPrice;

    @Column(name = "reward_rate", nullable = false, precision = 4, scale = 1)
    private BigDecimal rewardRate;

    @Column(name = "feature1", length = 30)
    private String feature1;

    @Column(name = "feature2", length = 30)
    private String feature2;

    @Column(name = "feature3", length = 30)
    private String feature3;

    static ProposalItem of(Proposal proposal, Long productId) {
        ProposalItem item = new ProposalItem();
        item.proposal = proposal;
        item.productId = productId;
        return item;
    }

    void update(int sortOrder, Integer groupBuyPrice, BigDecimal rewardRate, List<String> features) {
        this.sortOrder = sortOrder;
        this.groupBuyPrice = groupBuyPrice;
        this.rewardRate = rewardRate;
        List<String> f = features == null ? List.of() : features;
        this.feature1 = f.size() > 0 ? f.get(0) : null;
        this.feature2 = f.size() > 1 ? f.get(1) : null;
        this.feature3 = f.size() > 2 ? f.get(2) : null;
    }

    public List<String> getFeatures() {
        List<String> out = new ArrayList<>();
        for (String s : new String[]{feature1, feature2, feature3}) {
            if (s != null && !s.isBlank()) {
                out.add(s);
            }
        }
        return out;
    }
}
