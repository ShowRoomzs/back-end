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

    /** 상품 소개 — 줄바꿈 허용. */
    @Column(name = "introduction", length = 100)
    private String introduction;

    static ProposalItem of(Proposal proposal, Long productId) {
        ProposalItem item = new ProposalItem();
        item.proposal = proposal;
        item.productId = productId;
        return item;
    }

    void update(int sortOrder, Integer groupBuyPrice, BigDecimal rewardRate, String introduction) {
        this.sortOrder = sortOrder;
        this.groupBuyPrice = groupBuyPrice;
        this.rewardRate = rewardRate;
        this.introduction = introduction;
    }
}
