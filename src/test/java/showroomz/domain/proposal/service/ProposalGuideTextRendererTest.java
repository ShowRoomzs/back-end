package showroomz.domain.proposal.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.common.proposal.service.ProposalPdfTemplateTestAccess;
import showroomz.domain.proposal.type.ProposalSaleMethod;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ProposalGuideTextRendererTest {

    private static final String LINK = "https://studio.test/invite/AAAA2222";

    @Test
    @DisplayName("안내문 — 시안 05c P3a 의 글 그대로 · 링크의 https:// 를 뗀다 · 회신 기한은 KST 날짜")
    void golden() {
        var g = ProposalGuideTextRenderer.render(ProposalPdfTemplateTestAccess.content(null, false), LINK,
                LocalDateTime.of(2026, 12, 29, 14, 59, 59));
        assertThat(g.text()).isEqualTo("""
                안녕하세요.
                퓨어랩 MD 김민지입니다.

                [공구 제안 내용]
                - 상품: 수분 크림 60ml 외 1종
                - 공구가: 13,600원부터 (정가 대비 최대 20% 할인)
                - 리워드: 1개당 1,630원 ~ 12,720원 + 원고료(고정 지급) 30만 원
                - 희망 공구 기간: 1월 12일 ~ 1월 18일 (7일), 조율 가능
                - 샘플: 수분 크림 60ml 본품 1개를 제안 수락 후 무료로 보내 드려요
                - 배송: 무료배송, 공구 종료 후 2영업일 이내 발송

                판매는 쇼룸에서 하시면 돼요.

                상품 소개와 자세한 조건은 아래 제안서에서 보실 수 있어요.
                studio.test/invite/AAAA2222

                12월 29일까지 편하게 회신 주세요. 궁금한 점은 이 메시지로 물어보셔도 돼요.
                감사합니다.""");
        assertThat(g.overLimit()).isFalse();
        assertThat(g.length()).isEqualTo(g.text().codePointCount(0, g.text().length()));
    }

    @Test
    @DisplayName("공구 전용 링크로 판매 · 유료 샘플 · 링크를 닫을 때까지")
    void externalLinkPaidSampleUntilClosed() {
        var c = ProposalPdfTemplateTestAccess.content(ProposalSaleMethod.EXTERNAL_LINK,
                new ProposalSnapshotContent.Sample("ADVANCE", "진정 토너", 30000));
        assertThat(ProposalGuideTextRenderer.render(c, LINK, null).text())
                .contains("- 샘플: 진정 토너를 제안 수락 후 보내 드려요 (샘플 비용 30,000원, 배송비 포함)\n")
                .contains("판매는 저희 자사몰이나 스마트스토어의 공구 전용 링크로 하시면 돼요.")
                .contains("마감 전까지 편하게 회신 주세요.");
    }

    @Test
    @DisplayName("샘플을 주지 않으면 샘플 줄을 뺀다")
    void noSample() {
        var c = ProposalPdfTemplateTestAccess.content(ProposalSaleMethod.SHOWROOM, new ProposalSnapshotContent.Sample("NONE", null, null));
        assertThat(ProposalGuideTextRenderer.render(c, "(제안 링크)", null).text()).doesNotContain("샘플").contains("\n(제안 링크)\n");
    }
}
