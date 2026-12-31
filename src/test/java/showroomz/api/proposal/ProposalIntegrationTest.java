package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 제안서 작성(61 설계서 P1) — 저장 · 검증 · 버전 · 브랜드 소개는 프로필과 따로 · 10개 한도 · 복제 폼 · 작성 재료. */
class ProposalIntegrationTest extends ProposalTestSupport {

    @Test
    @DisplayName("만들기 → 목록 · 상세(원본 · 상품 · 보낼 수 있음) · 고치기(버전 올라감) · 옛 버전으로 고치면 409")
    void createUpdateAndVersion() throws Exception {
        var created = postJson(PROPOSALS, brandToken, form("겨울 보습 라인 공구 제안"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.version").exists());
        long id = longAt(created, "proposalId");
        long version = longAt(created, "version");

        getAs(PROPOSALS, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.limit").value(10))
                .andExpect(jsonPath("$.items[0].productCount").value(2))
                .andExpect(jsonPath("$.items[0].acceptCount").value(0))
                .andExpect(jsonPath("$.items[0].sendability.code").value("OK"));
        getAs(PROPOSALS + "/" + id, brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.form.title").value("겨울 보습 라인 공구 제안"))
                .andExpect(jsonPath("$.form.items[0].introduction").value("세라마이드 5종 보습 크림\n피부 자극 테스트 완료"))
                .andExpect(jsonPath("$.form.periodText").value("1월 셋째 주부터 7일"))
                .andExpect(jsonPath("$.form.saleMethod").value("SHOWROOM"))
                .andExpect(jsonPath("$.form.replyDeadlineType").value("DAYS"))
                .andExpect(jsonPath("$.products[0].regularPrice").value(28000))
                .andExpect(jsonPath("$.brand.name").value("퓨어랩"))
                .andExpect(jsonPath("$.publicLink.status").value("NONE"))
                .andExpect(jsonPath("$.recipientCount").value(0));

        Map<String, Object> edit = form("겨울 보습 라인 공구 제안(수정)");
        edit.put("version", version);
        edit.put("items", List.of(Map.of("productId", cream.getProductId(), "groupBuyPrice", 21000, "rewardRate", 14.5)));
        var updated = putJson(PROPOSALS + "/" + id, brandToken, edit).andExpect(status().isOk());
        assertThat(longAt(updated, "version")).isGreaterThan(version);
        getAs(PROPOSALS + "/" + id, brandToken)
                .andExpect(jsonPath("$.form.items.length()").value(1))
                .andExpect(jsonPath("$.form.items[0].groupBuyPrice").value(21000));

        // 같은 옛 버전으로 다시 → 409
        putJson(PROPOSALS + "/" + id, brandToken, edit)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("검증 실패는 칸 단위로 한 번에 · 비고 연락처만이면 전용 코드 · 정가보다 비싼 공구가 · 희망 공구 기간은 글로 필수")
    void validation() throws Exception {
        Map<String, Object> bad = form("x");
        bad.put("replyDays", 10);
        bad.put("items", List.of(Map.of("productId", cream.getProductId(), "groupBuyPrice", 30000, "rewardRate", 15.0)));
        postJson(PROPOSALS, brandToken, bad)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PROPOSAL_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[?(@.field == 'title')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field == 'replyDays')]").exists())
                .andExpect(jsonPath("$.violations[?(@.code == 'PRICE_ABOVE_REGULAR')]").exists());

        Map<String, Object> note = form("연락처 비고");
        note.put("note", "궁금하면 010-1234-5678 로 연락 주세요");
        postJson(PROPOSALS, brandToken, note)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PROPOSAL_NOTE_CONTACT_NOT_ALLOWED"));

        Map<String, Object> period = form("기간");
        period.put("periodText", "  ");
        period.remove("saleMethod");
        postJson(PROPOSALS, brandToken, period).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[?(@.field == 'periodText')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field == 'saleMethod')]").exists());
        period.put("saleMethod", "SHOWROOM");
        period.put("periodText", "가".repeat(31));
        postJson(PROPOSALS, brandToken, period).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("periodText"));
        period.put("periodText", "가".repeat(30));
        // 더 받지 않는 옛 칸은 와도 무시한다
        period.put("periodType", "DAYS");
        period.put("contentReelsCount", 3);
        postJson(PROPOSALS, brandToken, period).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("브랜드 소개 — 이 제안서에만 저장되고 프로필은 그대로다 · 300자까지")
    void brandIntro() throws Exception {
        transactionTemplate.executeWithoutResult(s -> marketRepository.findById(brand.marketId()).orElseThrow()
                .setMarketDescription("프로필 소개"));
        getAs(PROPOSALS + "/form-sources", brandToken).andExpect(jsonPath("$.draft.brandIntro").value("프로필 소개"));
        Map<String, Object> f = form("소개 고침");
        f.put("brandIntro", "  세라마이드 보습 전문 브랜드  ");
        long id = longAt(postJson(PROPOSALS, brandToken, f).andExpect(status().isCreated()), "proposalId");
        getAs(PROPOSALS + "/" + id, brandToken).andExpect(jsonPath("$.form.brandIntro").value("세라마이드 보습 전문 브랜드"));
        assertThat(marketRepository.findById(brand.marketId()).orElseThrow().getMarketDescription()).isEqualTo("프로필 소개");

        f.put("brandIntro", "가".repeat(301));
        postJson(PROPOSALS, brandToken, f).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("brandIntro"));
    }

    @Test
    @DisplayName("살아 있는 제안서는 10개까지 · 복제 폼은 저장하지 않고 「사본」 제목 · 기간 비움 · 새 제안서는 빈 칸으로 시작")
    void limitAndDuplicate() throws Exception {
        long first = createProposal("제안서 0");
        for (int i = 1; i < 10; i++) {
            createProposal("제안서 " + i);
        }
        postJson(PROPOSALS, brandToken, form("열한 번째"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_LIMIT_EXCEEDED"));

        getAs(PROPOSALS + "/" + first + "/duplicate-form", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("제안서 0 사본"))
                .andExpect(jsonPath("$.version").doesNotExist())
                .andExpect(jsonPath("$.periodText").doesNotExist())
                .andExpect(jsonPath("$.items.length()").value(2));
        getAs(PROPOSALS + "/form-sources", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.liveCount").value(10))
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.draft.items.length()").value(0))
                .andExpect(jsonPath("$.draft.replyDays").value(14))
                .andExpect(jsonPath("$.draft.contactEmail").value("proposal-brand@showroomz.test"))
                .andExpect(jsonPath("$.draft.title").doesNotExist())
                .andExpect(jsonPath("$.draft.fixedFeeAmount").doesNotExist())
                .andExpect(jsonPath("$.draft.saleMethod").doesNotExist())
                .andExpect(jsonPath("$.draft.sampleType").doesNotExist())
                .andExpect(jsonPath("$.contactDefaults.email").value("proposal-brand@showroomz.test"));
    }

    @Test
    @DisplayName("남의 제안서는 404")
    void ownership() throws Exception {
        long id = createProposal("내 제안서");
        var other = fixture.createBrand("other-brand@showroomz.test", "다른브랜드");
        getAs(PROPOSALS + "/" + id, sellerToken(other.seller()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROPOSAL_NOT_FOUND"));
    }
}
