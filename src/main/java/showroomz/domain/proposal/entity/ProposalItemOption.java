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

/**
 * 제안서 상품의 옵션 행 — 1개당 리워드(71 계획 3-2 · AK-116). 옵션 이름 · 정가는 상품의 지금 값을 읽으므로 두지 않는다.
 * 저장한 뒤 상품에 옵션이 생기면 행이 없고, 옵션이 지워지면 {@code variantId} 가 빈다.
 */
@Entity
@Table(name = "proposal_item_option")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProposalItemOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "proposal_item_option_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proposal_item_id", nullable = false)
    private ProposalItem item;

    @Column(name = "variant_id")
    private Long variantId;

    /** 1개당 리워드(원) — % 에서 옮겨 온 행은 비어 있을 수 있다. */
    @Column(name = "unit_reward")
    private Integer unitReward;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;

    static ProposalItemOption of(ProposalItem item, Long variantId) {
        ProposalItemOption option = new ProposalItemOption();
        option.item = item;
        option.variantId = variantId;
        return option;
    }

    void update(int sortOrder, Integer unitReward) {
        this.sortOrder = sortOrder;
        this.unitReward = unitReward;
    }
}
