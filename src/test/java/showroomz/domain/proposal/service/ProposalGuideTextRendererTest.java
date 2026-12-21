package showroomz.domain.proposal.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.api.common.proposal.service.ProposalPdfTemplateTestAccess;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ProposalGuideTextRendererTest {

    @Test
    @DisplayName("안내문 — 받는 사람 · 메시지 · 조건 줄 · 링크 · 기한(KST) · 서명")
    void render() {
        ProposalSnapshotContent c = ProposalPdfTemplateTestAccess.content(null, false);
        var g = ProposalGuideTextRenderer.render(c, "mint.haru", "꼭 같이 해요", "https://studio.test/invite/AAAA2222",
                LocalDateTime.of(2026, 12, 29, 14, 59, 59));
        assertThat(g.text()).startsWith("안녕하세요, mint.haru님.\n퓨어랩 김민지입니다.\n\n꼭 같이 해요\n")
                .contains("- 상품: 수분 크림 60ml 외 1종")
                .contains("- 공구가: 13,600원부터 (정가 대비 최대 20% 할인)")
                .contains("- 리워드: 판매 금액의 12~15% + 고정 지급비 300,000원")
                .contains("- 기간: 1월 12일(화) ~ 18일(월), 7일 (조율 가능)")
                .contains("- 샘플: 수분 크림 60ml 본품 1개를 먼저 보내 드려요")
                .contains("- 배송: 무료배송, 공구 마감 후 2영업일 이내 발송")
                .contains("https://studio.test/invite/AAAA2222")
                .contains("12월 29일까지 편하게 회신 주세요.")
                .endsWith("퓨어랩 김민지 드림");
        assertThat(g.overLimit()).isFalse();
        assertThat(g.length()).isEqualTo(g.text().length());
    }

    @Test
    @DisplayName("받는 사람 · 메시지 없음 · 공용 링크 — 「안녕하세요.」 · 「받은 날부터 N일 안에」")
    void publicPreview() {
        var g = ProposalGuideTextRenderer.render(ProposalPdfTemplateTestAccess.content(null, false), null, null, "(제안 링크)", null);
        assertThat(g.text()).startsWith("안녕하세요.\n퓨어랩 김민지입니다.\n\n[공구 제안 내용]").contains("받은 날부터 14일 안에 편하게 회신 주세요.");
    }
}
