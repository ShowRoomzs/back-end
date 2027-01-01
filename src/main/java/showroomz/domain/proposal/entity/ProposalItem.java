package showroomz.domain.proposal.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import showroomz.domain.proposal.service.ProposalForm;


/** 제안서 상품 행(61 설계서 2-2) — 옵션 행은 1개당 리워드만 든다({@link ProposalItemOption}). 옵션 이름 · 정가는 상품의 지금 값을 읽는다. */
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

    /** 상품 소개 — 줄바꿈 허용. */
    @Column(name = "introduction", length = 100)
    private String introduction;

    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @BatchSize(size = 100)
    private List<ProposalItemOption> options = new ArrayList<>();

    static ProposalItem of(Proposal proposal, Long productId) {
        ProposalItem item = new ProposalItem();
        item.proposal = proposal;
        item.productId = productId;
        return item;
    }

    void update(int sortOrder, Integer groupBuyPrice, String introduction, List<ProposalForm.Option> optionForms) {
        this.sortOrder = sortOrder;
        this.groupBuyPrice = groupBuyPrice;
        this.introduction = introduction;
        replaceOptions(optionForms);
    }

    /** 옵션의 1개당 리워드 — 행이 없거나(저장 뒤 생긴 옵션) 비어 있으면 null. */
    public Integer unitRewardOf(Long variantId) {
        return options.stream().filter(o -> variantId.equals(o.getVariantId())).map(ProposalItemOption::getUnitReward)
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** 상품 행과 같은 까닭으로 같은 옵션은 행을 고쳐 쓴다({@code uk_proposal_item_option_variant}). */
    private void replaceOptions(List<ProposalForm.Option> forms) {
        options.removeIf(o -> forms.stream().noneMatch(f -> f.variantId().equals(o.getVariantId())));
        for (int i = 0; i < forms.size(); i++) {
            ProposalForm.Option f = forms.get(i);
            ProposalItemOption option = options.stream().filter(o -> f.variantId().equals(o.getVariantId())).findFirst().orElse(null);
            if (option == null) {
                option = ProposalItemOption.of(this, f.variantId());
                options.add(option);
            }
            option.update(i, f.unitReward());
        }
        options.sort(Comparator.comparing(ProposalItemOption::getSortOrder));
    }
}
