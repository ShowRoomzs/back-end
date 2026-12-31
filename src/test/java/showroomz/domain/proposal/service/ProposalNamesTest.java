package showroomz.domain.proposal.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProposalNamesTest {

    @Test
    @DisplayName("제안서 이름 — 상품 1개 · 3개")
    void proposalName() {
        assertThat(ProposalNames.proposalName(List.of("글로우 세럼 50ml"))).isEqualTo("글로우 세럼 50ml 공구 제안");
        assertThat(ProposalNames.proposalName(List.of("수분 크림 60ml", "b", "c"))).isEqualTo("수분 크림 60ml 외 2종 공구 제안");
    }

    @Test
    @DisplayName("계약 공구명 — 40자를 넘으면 상품명만 줄이고 「외 N종 공구」는 남긴다")
    void groupBuyTitle() {
        assertThat(ProposalNames.groupBuyTitle(List.of("수분 크림 60ml", "b"))).isEqualTo("수분 크림 60ml 외 1종 공구");
        String cut = ProposalNames.groupBuyTitle(List.of("가".repeat(50), "b", "c"));
        assertThat(cut).hasSize(ProposalNames.GROUP_BUY_TITLE_MAX).endsWith("… 외 2종 공구");
        // 이모지를 반으로 자르지 않는다
        String emoji = ProposalNames.groupBuyTitle(List.of("😀".repeat(30)));
        assertThat(emoji.length()).isLessThanOrEqualTo(ProposalNames.GROUP_BUY_TITLE_MAX);
        assertThat(new String(emoji.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo(emoji);
    }
}
