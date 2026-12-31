package showroomz.api.delivery1226;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.member.brand.service.BrandSettlementDataPurgeService;
import showroomz.domain.member.brand.service.BrandWithdrawalPurger;
import showroomz.domain.member.common.entity.WithdrawnMemberArchive;
import showroomz.domain.member.common.repository.WithdrawnMemberArchiveRepository;
import showroomz.domain.member.common.type.MemberType;
import showroomz.domain.member.creator.service.CreatorSettlementDataPurgeService;
import showroomz.domain.member.creator.service.CreatorWithdrawalService;
import showroomz.domain.post.entity.Post;
import showroomz.domain.post.repository.PostRepository;
import showroomz.domain.post.type.PostStatus;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.service.SettlementNotifier;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;
import showroomz.global.utils.PersonalDataCipher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 2단계 — 탈퇴 5년 분리 보관(AF-1) · 탈퇴한 인플루언서의 게시물(AF-16) · 지급 실패 알림(AI-3). 67 수정계획 3-4. */
@DisplayName("개발전달 1226 2단계 — 분리 보관 · 파기 · 게시물 비공개 · 지급 실패 알림")
class Delivery1226Stage2IntegrationTest extends SettlementTestSupport {

    private static final String BANKBOOK = "https://cdn.test/uploads/creator_document/bankbook-1.png";
    private static final String LICENSE = "https://cdn.test/uploads/creator_document/license-1.png";

    @Autowired private CreatorWithdrawalService creatorWithdrawals;
    @Autowired private CreatorSettlementDataPurgeService creatorPurge;
    @Autowired private BrandWithdrawalPurger brandPurger;
    @Autowired private BrandSettlementDataPurgeService brandPurge;
    @Autowired private WithdrawnMemberArchiveRepository archives;
    @Autowired private PersonalDataCipher cipher;
    @Autowired private PostRepository posts;
    @Autowired private SettlementNotifier settlementNotifier;

    @Test
    @DisplayName("인플루언서 탈퇴 — 계좌 · 등록번호는 암호문으로 옮기고 회원 행은 비운다 · 5년 전날까지 그대로 · 5년째에 보관분과 원본 파일까지 파기")
    void creatorArchiveThenPurge() throws Exception {
        registerCreatorAccount();
        registerCreatorResidentNumber();
        jdbc.update("UPDATE creator SET business_registration_number = '123-45-67890', bankbook_image_url = ?, "
                + "business_license_image_url = ? WHERE creator_id = ?", BANKBOOK, LICENSE, creator.getId());
        String account = jdbc.queryForObject("SELECT account_number FROM creator WHERE creator_id = ?", String.class, creator.getId());
        LocalDateTime now = LocalDateTime.now();
        withdrawCreator(now);

        WithdrawnMemberArchive archive = archive(MemberType.CREATOR, creator.getId());
        assertThat(archive.getPayloadEnc()).doesNotContain(account).doesNotContain("123-45-67890");
        JsonNode kept = new ObjectMapper().readTree(cipher.decrypt(archive.getPayloadEnc()));
        assertThat(kept.get("accountNumber").asText()).isEqualTo(account);
        assertThat(kept.get("businessRegistrationNumber").asText()).isEqualTo("123-45-67890");
        assertThat(archive.fileUrlList()).containsExactly(LICENSE, BANKBOOK);
        assertThat(jdbc.queryForMap("SELECT account_number, real_name, business_email, bankbook_image_url FROM creator WHERE creator_id = ?",
                creator.getId()).values()).containsOnlyNulls();
        String detail = adminGet("/v1/admin/creators/" + creator.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.retention.archived").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(detail).doesNotContain(account).doesNotContain("bankbook-1").doesNotContain("123-45-67890");

        assertThat(creatorPurge.purge(creator.getId(), now.plusYears(5).minusDays(1))).isFalse();
        assertThat(archive(MemberType.CREATOR, creator.getId()).isKept()).isTrue();

        assertThat(creatorPurge.purge(creator.getId(), now.plusYears(5).plusDays(1))).isTrue();
        WithdrawnMemberArchive purged = archive(MemberType.CREATOR, creator.getId());
        assertThat(purged.getPayloadEnc()).isNull();
        assertThat(purged.getFileUrls()).isNull();
        assertThat(jdbc.queryForObject("SELECT business_registration_number FROM creator WHERE creator_id = ?", String.class,
                creator.getId())).isNull();
        assertThat(removedFiles()).contains(BANKBOOK, LICENSE);
        adminGet("/v1/admin/creators/" + creator.getId()).andExpect(jsonPath("$.retention.archived").value(false));
    }

    @Test
    @DisplayName("브랜드 탈퇴 — 사업자 · 정산 정보 보관 · 5년째에 보관분 · 지급 계좌 스냅샷 · 서류 원본 파기 · 두 번 부르면 아무 일 없음")
    void brandArchiveThenPurge() {
        registerSellerAccount();
        jdbc.update("UPDATE seller SET bankbook_url = ?, company_name = '글로우랩 주식회사' WHERE seller_id = ?", BANKBOOK,
                brand.seller().getId());
        Settlement settlement = seedSettlement("보관 공구", 1_000_000, SettlementStatus.PAID);
        jdbc.update("UPDATE settlement_payout SET account_number_enc = 'enc', account_holder = '글로우랩' WHERE settlement_id = ?",
                settlement.getId());
        LocalDateTime now = LocalDateTime.now();
        inTransaction(() -> {
            var market = marketRepository.findById(brand.marketId()).orElseThrow();
            brandPurger.purge(market.getSeller(), market, now);
            return null;
        });

        WithdrawnMemberArchive archive = archive(MemberType.BRAND, brand.marketId());
        assertThat(cipher.decrypt(archive.getPayloadEnc())).contains("글로우랩 주식회사");
        assertThat(archive.getPurgeDueDate()).isEqualTo(now.toLocalDate().plusYears(5));
        assertThat(brandPurge.findIdsToPurge(now.plusYears(5).minusDays(1), 10)).isEmpty();
        assertThat(brandPurge.purge(brand.marketId(), now.plusYears(5).minusDays(1))).isFalse();

        LocalDateTime due = now.plusYears(5);
        assertThat(brandPurge.findIdsToPurge(due, 10)).containsExactly(brand.marketId());
        assertThat(brandPurge.purge(brand.marketId(), due)).isTrue();
        assertThat(brandPurge.purge(brand.marketId(), due)).isFalse();
        assertThat(archive(MemberType.BRAND, brand.marketId()).getPayloadEnc()).isNull();
        // 상대(인플루언서) 몫의 계좌는 건드리지 않는다.
        assertThat(jdbc.queryForObject("SELECT account_number_enc FROM settlement_payout WHERE settlement_id = ? AND payee = 'BRAND'",
                String.class, settlement.getId())).isNull();
        assertThat(jdbc.queryForObject("SELECT account_number_enc FROM settlement_payout WHERE settlement_id = ? AND payee = 'CREATOR'",
                String.class, settlement.getId())).isEqualTo("enc");
        assertThat(removedFiles()).contains(BANKBOOK);
    }

    @Test
    @DisplayName("AF-16 — 탈퇴 승인으로 게시중 게시물이 비공개 · 중지됐던 글은 중지 취소 뒤에도 다시 보이지 않는다 · 모니터링 「비공개」")
    void withdrawnCreatorPostsBecomePrivate() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        Long shown = posts.save(Post.published(creator, "보이던 글", BigDecimal.ONE, now)).getId();
        Post stopped = Post.published(creator, "중지된 글", BigDecimal.ONE, now);
        stopped.suspend();
        Long suspended = posts.save(stopped).getId();
        withdrawCreator(now);

        assertThat(postStatus(shown)).isEqualTo("PRIVATE");
        assertThat(postStatus(suspended)).isEqualTo("SUSPENDED");
        inTransaction(() -> {
            Post post = posts.findById(suspended).orElseThrow();
            post.republish();
            return null;
        });
        assertThat(postStatus(suspended)).isEqualTo(PostStatus.PRIVATE.name());
        adminGet("/v1/admin/posts/" + shown).andExpect(status().isOk())
                .andExpect(jsonPath("$.monitoringStatus").value("PRIVATE"));
    }

    @Test
    @DisplayName("AI-3 — 인플루언서 몫 지급 실패는 인플루언서에게도 알린다")
    void payoutFailureNotifiesCreator() {
        Settlement settlement = seedSettlement("실패 공구", 1_000_000, SettlementStatus.PAYOUT_FAILED);
        settlementNotifier.payoutFailed(settlement.getId(), SettlementPayee.CREATOR);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM notification WHERE type = 'SETTLEMENT_PAYOUT_FAILED'");
        assertThat(rows).singleElement().satisfies(row -> assertThat(row.toString()).contains("정산금을 지급하지 못했어요"));
    }

    // ------------------------------------------------------------------ 도우미

    private void withdrawCreator(LocalDateTime now) {
        moveTo(groupBuy.getId(), GroupBuyStatus.ENDED);
        Long requestId = creatorWithdrawals.request(creator.getId(), "활동 종료", now).getId();
        creatorWithdrawals.approve(creator.getId(), requestId, operator.getId(), "김운영", now);
    }

    private WithdrawnMemberArchive archive(MemberType type, Long id) {
        return archives.findFirstByMemberTypeAndMemberIdOrderByIdDesc(type, id).orElseThrow();
    }

    private String postStatus(Long postId) {
        return jdbc.queryForObject("SELECT status FROM post WHERE post_id = ?", String.class, postId);
    }

    @SuppressWarnings("unchecked")
    private List<String> removedFiles() {
        ArgumentCaptor<java.util.Collection<String>> captor = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(fileRemover, atLeastOnce()).removeAll(captor.capture());
        List<String> all = new ArrayList<>();
        captor.getAllValues().forEach(all::addAll);
        return all;
    }
}
