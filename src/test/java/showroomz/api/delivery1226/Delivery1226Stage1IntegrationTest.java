package showroomz.api.delivery1226;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestTemplate;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.api.creator.auth.service.CreatorApplicationService;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.service.CreatorRejectionPurgeService;
import showroomz.domain.member.creator.type.CreatorApplicationStatus;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.product.entity.Product;
import showroomz.global.service.OnboardingMail;
import showroomz.support.BrandFixture;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 개발전달 1226 1단계 — 입점 심사(AF-19 · 24 ~ 27) · 상품 진열(AG-1 · 3 · 5) · 상품 설명(AF-57). 67 수정계획. */
@DisplayName("개발전달 1226 1단계 — 입점 심사 메일 · 바로 재신청 · 진열 규칙 · 상품 설명 정리")
class Delivery1226Stage1IntegrationTest extends SettlementTestSupport {

    private static final String KAKAO_ID = "9901226001";

    @Autowired private CreatorApplicationRepository applications;
    @Autowired private CreatorApplicationService applicationService;
    @Autowired private CreatorRejectionPurgeService rejectionPurgeService;
    @Autowired private SellerApplicationRepository sellerApplications;
    @Autowired private RestTemplate restTemplate;

    @Nested
    @DisplayName("인플루언서 심사")
    class CreatorReview {

        @Test
        @DisplayName("AF-24 — 「기타」는 신청자에게 보낼 사유 필수(100자) · 정형 사유와 함께 보내면 400 · 막힌 요청은 신청을 바꾸지 않는다")
        void applicantNoticeRule() throws Exception {
            Long id = pendingApplication("notice-rule");
            String reject = "/v1/admin/creator/applications/" + id + "/reject";

            adminPost(reject, Map.of("rejectReasonType", "OTHER")).andExpect(status().isBadRequest());
            adminPost(reject, Map.of("rejectReasonType", "OTHER", "applicantNotice", "  ")).andExpect(status().isBadRequest());
            adminPost(reject, Map.of("rejectReasonType", "OTHER", "applicantNotice", "가".repeat(101))).andExpect(status().isBadRequest());
            adminPost(reject, Map.of("rejectReasonType", "IDENTITY_INFO_MISMATCH", "applicantNotice", "글")).andExpect(status().isBadRequest());
            assertThat(applications.findById(id).orElseThrow().getStatus()).isEqualTo(CreatorApplicationStatus.PENDING);
            verifyNoInteractions(mailService);

            adminPost(reject, Map.of("rejectReasonType", "OTHER", "applicantNotice", "모집 분야와 맞지 않습니다.",
                    "rejectReasonDetail", "내부 메모")).andExpect(status().isNoContent());
            assertThat(sentMail("notice-rule@biz.test").plainBody()).contains("모집 분야와 맞지 않습니다.").doesNotContain("내부 메모");
            adminGet("/v1/admin/creator/applications/" + id).andExpect(jsonPath("$.applicantNotice").value("모집 분야와 맞지 않습니다."))
                    .andExpect(jsonPath("$.rejectReasonDetail").value("내부 메모"));
        }

        @Test
        @DisplayName("AF-25 · 27 — 반려 직후 다시 신청 · 앞 신청의 파기가 새 신청을 건드리지 않는다")
        void reapplyImmediately() throws Exception {
            Long first = pendingApplication("again");
            Users applicant = inTransaction(() -> userRepository.findByUsername("again").orElseThrow());
            adminPost("/v1/admin/creator/applications/" + first + "/reject", Map.of("rejectReasonType", "IDENTITY_INFO_MISMATCH"))
                    .andExpect(status().isNoContent());

            applicationService.apply(applicant.getId(), request("again"));
            Long second = applications.findTopByUser_IdOrderByCreatedAtDesc(applicant.getId()).orElseThrow().getId();
            assertThat(second).isNotEqualTo(first);

            LocalDateTime due = applications.findById(first).orElseThrow().getPersonalDataPurgeDueAt();
            assertThat(rejectionPurgeService.purge(first, due.plusMinutes(1))).isTrue();
            CreatorApplication renewed = applications.findById(second).orElseThrow();
            assertThat(renewed.getStatus()).isEqualTo(CreatorApplicationStatus.PENDING);
            assertThat(renewed.getBusinessEmail()).isEqualTo("again@biz.test");
        }

        @Test
        @DisplayName("AF-25 — 반려된 사람이 스튜디오에 로그인하면 신청서 작성용 토큰과 신청자용 사유를 함께 받는다")
        void rejectedLoginGetsToken() throws Exception {
            LocalDateTime now = LocalDateTime.now();
            Users user = userRepository.save(new Users(KAKAO_ID, "반려된사람", "kakao1226@showroomz.test", "Y", null,
                    ProviderType.KAKAO, RoleType.USER, now, now));
            Long id = pendingApplication(user, "kakao1226");
            adminPost("/v1/admin/creator/applications/" + id + "/reject", Map.of("rejectReasonType", "OTHER",
                    "applicantNotice", "모집 분야와 맞지 않습니다.", "rejectReasonDetail", "내부 메모")).andExpect(status().isNoContent());

            ClientHttpRequestFactory original = restTemplate.getRequestFactory();
            try {
                MockRestServiceServer.bindTo(restTemplate).build().expect(requestTo("https://kapi.kakao.com/v2/user/me"))
                        .andRespond(withSuccess("{\"id\": " + KAKAO_ID + "}", MediaType.APPLICATION_JSON));
                String body = mockMvc.perform(post("/v1/creator/auth/social/login").contentType(MediaType.APPLICATION_JSON)
                                .content(toJson(Map.of("providerType", "KAKAO", "token", "t"))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.accessToken").isNotEmpty())
                        .andExpect(jsonPath("$.role").value("USER"))
                        .andExpect(jsonPath("$.code").value("ACCOUNT_REJECTED"))
                        .andExpect(jsonPath("$.rejectReasonLabel").value("모집 분야와 맞지 않습니다."))
                        .andReturn().getResponse().getContentAsString();
                assertThat(body).doesNotContain("내부 메모", "reapplyAvailableAt");
            } finally {
                restTemplate.setRequestFactory(original);
            }
        }

        @Test
        @DisplayName("AF-26 — 승인 메일은 이름 · 스튜디오 버튼 · 제안이 없으면 「도착한 제안」 없음 · 발송 결과가 남는다")
        void approvalMail() throws Exception {
            when(mailService.sendOnboardingResult(anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));
            Long id = pendingApplication("approve-me");
            adminPost("/v1/admin/creator/applications/" + id + "/approve", Map.of()).andExpect(status().is2xxSuccessful());

            OnboardingMail mail = sentMail("approve-me@biz.test");
            assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 김신청님, 쇼룸 스튜디오 이용이 승인되었습니다");
            assertThat(mail.plainBody()).contains("[쇼룸 스튜디오 시작하기]").doesNotContain("수락한 제안", "도착한 제안");
            assertThat(mail.htmlBody()).contains("href=\"https://studio.showroomz.co.kr/login\"");
            adminGet("/v1/admin/creator/applications/" + id).andExpect(jsonPath("$.noticeSent").value(true));
        }
    }

    @Nested
    @DisplayName("브랜드 심사 메일")
    class BrandReview {

        @Test
        @DisplayName("AF-26 — 승인: 파트너센터 버튼 · 실패하면 상세 noticeSent=false · 심사는 그대로")
        void approved() throws Exception {
            when(mailService.sendOnboardingResult(anyString(), any()))
                    .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("smtp down")));
            SellerApplication application = pendingBrand("glow@brand.test", "라온스킨");
            String detail = "/v1/admin/sellers/applications/" + application.getId();
            adminGet(detail).andExpect(status().isOk()).andExpect(jsonPath("$.noticeSent").value(nullValue()));

            review(application, Map.of("status", "APPROVED")).andExpect(status().isNoContent());

            OnboardingMail mail = sentMail("glow@brand.test");
            assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 라온스킨의 입점을 환영합니다");
            assertThat(mail.htmlBody()).contains("href=\"https://seller.showroomz.co.kr/login\"");
            adminGet(detail).andExpect(jsonPath("$.noticeSent").value(false)).andExpect(jsonPath("$.status").value("APPROVED"));
        }

        @Test
        @DisplayName("AF-26 — 반려: 계정 정보를 지운 뒤에도 신청 때 메일로 사유 · 상세 사유 · [다시 신청하기]")
        void rejected() throws Exception {
            when(mailService.sendOnboardingResult(anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));
            SellerApplication application = pendingBrand("pure@brand.test", "퓨어스킨");

            review(application, Map.of("status", "REJECTED", "rejectionReasonType", "INSUFFICIENT_DOCUMENTS",
                    "rejectionReasonDetail", "통장 사본이 흐립니다.")).andExpect(status().isNoContent());

            OnboardingMail mail = sentMail("pure@brand.test");
            assertThat(mail.subject()).isEqualTo("[SHOWROOMZ] 퓨어스킨 입점 심사 결과를 안내드립니다");
            assertThat(mail.plainBody()).contains("반려 사유\n첨부 서류 불량·누락\n통장 사본이 흐립니다.", "[다시 신청하기]");
            assertThat(mail.htmlBody()).contains("href=\"https://seller.showroomz.co.kr/register/market\"");
            adminGet("/v1/admin/sellers/applications/" + application.getId()).andExpect(jsonPath("$.noticeSent").value(true));
        }
    }

    @Nested
    @DisplayName("상품 진열")
    class Display {

        @Test
        @DisplayName("AG-1 — 운영자가 내린 상품은 브랜드가 일괄 · 수정 화면 어느 쪽으로도 못 바꾼다(409) · 운영자는 다시 진열한다")
        void operatorHiddenIsLockedForBrand() throws Exception {
            Long id = createProduct(brand, "시즌 핸드크림", 18_000).getProductId();
            adminDisplay(id, Map.of("displayStatus", "HIDDEN", "hideReasonType", "AD_DISPLAY_VIOLATION", "hideDetail", "효능 과장 표현"))
                    .andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("HIDDEN");

            for (String target : List.of("DISPLAY", "HIDE_REQUEST")) {
                batch(id, target).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_DISPLAY_LOCKED"));
                edit(id, Map.of("displayStatus", target)).andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("PRODUCT_DISPLAY_LOCKED"));
            }
            assertThat(displayOf(id)).isEqualTo("HIDDEN");

            // 정보를 고치면 재검토 대기 — 그 상태도 브랜드가 풀 수 없다
            edit(id, Map.of("name", "시즌 핸드크림 50ml")).andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("PENDING_REVIEW");
            batch(id, "DISPLAY").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_DISPLAY_LOCKED"));

            adminDisplay(id, Map.of("displayStatus", "DISPLAY")).andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("DISPLAY");
        }

        @Test
        @DisplayName("AG-3 — 브랜드가 내린 상품은 어느 길로든 HIDE_REQUEST · 정보를 고쳐도 재검토로 가지 않고 · 스스로 다시 진열한다")
        void brandHideIsOneValue() throws Exception {
            Long id = createProduct(brand, "데일리 선크림", 21_000).getProductId();
            batch(id, "HIDDEN").andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("HIDE_REQUEST");
            edit(id, Map.of("name", "데일리 선크림 SPF50")).andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("HIDE_REQUEST");
            batch(id, "DISPLAY").andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("DISPLAY");

            adminDisplay(id, Map.of("displayStatus", "HIDDEN", "hideReasonType", "BRAND_REQUEST")).andExpect(status().isOk());
            assertThat(displayOf(id)).isEqualTo("HIDE_REQUEST");
            batch(id, "DISPLAY").andExpect(status().isOk());
        }

        @Test
        @DisplayName("AG-1 — 정지 중인 브랜드의 상품은 운영자도 다시 진열하지 못한다")
        void suspendedBrandBlocksOperator() throws Exception {
            Long id = createProduct(brand, "수분 앰플", 32_000).getProductId();
            adminDisplay(id, Map.of("displayStatus", "HIDDEN", "hideReasonType", "PRODUCT_NOTICE_ERROR")).andExpect(status().isOk());
            adminPost("/v1/admin/brands/" + brand.marketId() + "/suspend", Map.of("reason", "REPEATED_SHIPPING_DELAY"))
                    .andExpect(status().isOk());

            adminDisplay(id, Map.of("displayStatus", "DISPLAY")).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("BRAND_SUSPENDED"));
            assertThat(displayOf(id)).isEqualTo("HIDDEN");
        }

        @Test
        @DisplayName("AG-5 — 알림에 사유 · 상세 사유 · 상태가 그대로면 다시 보내지 않는다")
        void hideNoticeCarriesReason() throws Exception {
            Long id = createProduct(brand, "콜라겐 크림", 45_000).getProductId();
            Map<String, Object> hide = Map.of("displayStatus", "HIDDEN", "hideReasonType", "AD_DISPLAY_VIOLATION", "hideDetail", "효능 과장 표현");
            adminDisplay(id, hide).andExpect(status().isOk());
            adminDisplay(id, hide).andExpect(status().isOk());

            assertThat(jdbc.queryForList("SELECT body FROM notification WHERE type = 'PRODUCT_UNLISTED_BY_ADMIN'", String.class))
                    .containsExactly("콜라겐 크림 · 사유: 표시/광고 위반 의심 — 효능 과장 표현");
        }

        @Test
        @DisplayName("AF-57 — 저장할 때도, 예전에 저장된 값을 읽을 때도 스크립트가 없다 · 어드민 검색은 자체 상품코드로도 찾는다")
        void descriptionIsCleaned() throws Exception {
            Long id = createProduct(brand, "약산성 클렌저", 15_000).getProductId();
            edit(id, Map.of("description", "<p onclick=\"x()\">순한 <b>세안</b></p><script>alert(1)</script>",
                    "sellerProductCode", "CLN-1226")).andExpect(status().isOk());
            assertThat(jdbc.queryForObject("SELECT description FROM product WHERE product_id = ?", String.class, id))
                    .isEqualTo("<p>순한 <b>세안</b></p>");

            jdbc.update("UPDATE product SET description = ? WHERE product_id = ?", "<img src=x onerror=alert(1)>옛 글", id);
            JsonNode detail = json(adminGet("/v1/admin/products/" + id));
            assertThat(detail.get("description").asText()).contains("옛 글").doesNotContain("onerror");

            assertThat(json(adminGet("/v1/admin/products?keyword=CLN-1226")).toString()).contains("약산성 클렌저");
        }
    }

    // ------------------------------------------------------------------ 도우미

    private Long pendingApplication(String key) {
        return pendingApplication(createConsumer(key, key), key);
    }

    private Long pendingApplication(Users user, String key) {
        return inTransaction(() -> applications.save(CreatorApplication.createApplication(user, SnsType.INSTAGRAM,
                "https://instagram.com/" + key, key, 3_000, key + "@biz.test", "김신청", "1995-01-01", "01011112222"))).getId();
    }

    private static showroomz.api.creator.auth.DTO.CreatorApplicationRequest request(String key) {
        var r = new showroomz.api.creator.auth.DTO.CreatorApplicationRequest();
        r.setSnsType(SnsType.INSTAGRAM);
        r.setChannelUrl("https://instagram.com/" + key);
        r.setAccountId(key);
        r.setFollowerCount(3_000);
        r.setBusinessEmail(key + "@biz.test");
        r.setAgreeTermsOfService(true);
        r.setAgreeOperationalPolicy(true);
        r.setAgreePrivacyPolicy(true);
        r.setAgreeMarketingPolicy(false);
        return r;
    }

    private SellerApplication pendingBrand(String email, String name) {
        BrandFixture.Brand applicant = fixture.createBrand(email, name);
        jdbc.update("UPDATE seller SET status = 'PENDING' WHERE seller_id = ?", applicant.seller().getId());
        return inTransaction(() -> sellerApplications.save(SellerApplication.createFrom(
                sellerRepository.findById(applicant.seller().getId()).orElseThrow(), name, "02-1234-5678")));
    }

    private ResultActions review(SellerApplication application, Map<String, Object> body) throws Exception {
        return adminPatch("/v1/admin/sellers/" + application.getSeller().getId() + "/status", body);
    }

    private OnboardingMail sentMail(String to) {
        ArgumentCaptor<OnboardingMail> mail = ArgumentCaptor.forClass(OnboardingMail.class);
        verify(mailService).sendOnboardingResult(eq(to), mail.capture());
        return mail.getValue();
    }

    private String displayOf(Long productId) {
        return jdbc.queryForObject("SELECT display_status FROM product WHERE product_id = ?", String.class, productId);
    }

    private ResultActions batch(Long productId, String displayStatus) throws Exception {
        return sellerPost("/v1/seller/products/batch/display-status",
                Map.of("productIds", List.of(productId), "displayStatus", displayStatus));
    }

    private ResultActions edit(Long productId, Map<String, Object> body) throws Exception {
        return mockMvc.perform(put("/v1/seller/products/" + productId).header(HttpHeaders.AUTHORIZATION, brandToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(new HashMap<>(body))));
    }

    private ResultActions adminDisplay(Long productId, Map<String, Object> body) throws Exception {
        return adminPatch("/v1/admin/products/" + productId + "/display-status", body);
    }

    private ResultActions adminPatch(String url, Map<String, Object> body) throws Exception {
        return mockMvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
