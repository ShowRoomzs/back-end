package showroomz.api.creator.basicinfo;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.changerequest.type.ChangeRequestStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorAdminHistoryRepository;
import showroomz.domain.member.creator.service.CreatorWithdrawalService;
import showroomz.domain.member.creator.type.CreatorAccountVerificationStatus;
import showroomz.domain.member.creator.type.CreatorAdminEventType;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.PayoutStatus;
import showroomz.domain.settlement.type.SettlementPayee;
import showroomz.domain.settlement.type.SettlementStatus;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 인플루언서 사업자 구분 변경 — 스튜디오 요청(T4 ~ T10) → 어드민 변경 요청 큐(rev.7 C1 · C3a · C3b · C5b · C7b · C8b) → 승인 · 반려 반영
 * (16 설계서 8절 · 50 설계서 14절 BT · 구현 계획서 S5). 브랜드 경로 회귀 차단(셀러 API 의 인플루언서 유형 · 인플루언서 요청 id)도 여기서 본다.
 */
@DisplayName("사업자 구분 변경 — 스튜디오 요청 · 어드민 큐 · 대조 · 승인 반영 · 반려 · 브랜드 경로 회귀 차단")
class CreatorBusinessTypeChangeIntegrationTest extends SettlementTestSupport {

    private static final String STUDIO = "/v1/creator/basic-info";
    private static final String QUEUE = "/v1/admin/change-requests";
    private static final String RESIDENT = "950812-2345678";

    @Autowired private CreatorAdminHistoryRepository adminHistories;
    @Autowired private ChangeRequestRepository brandChangeRequests;
    @Autowired private CreatorWithdrawalService withdrawalService;

    @Test
    @DisplayName("[BT-01 · BT-09] 사업자 전환 요청 — 큐 행(요청자 = 인플루언서 · 쇼룸명) · 배지 합산 · 쇼룸명 검색 · 스튜디오 배너 · 인플루언서 상세 연계")
    void requestToBusinessShowsInQueue() throws Exception {
        long requestId = toBusiness("123-45-67890").andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TO_BUSINESS"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.requestCode").isNotEmpty())
                .andReturn().getResponse().getContentAsString().transform(this::idOf);

        adminGet(QUEUE + "?status=PENDING").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].requester.type").value("CREATOR"))
                .andExpect(jsonPath("$.content[0].requester.id").value(creator.getId()))
                .andExpect(jsonPath("$.content[0].requester.name").value("글로우_지민"))
                .andExpect(jsonPath("$.content[0].brandName").doesNotExist())
                .andExpect(jsonPath("$.content[0].type").value("TO_BUSINESS"))
                .andExpect(jsonPath("$.statusCounts.pending").value(1));
        adminGet(QUEUE + "/summary").andExpect(jsonPath("$.pendingCount").value(1));
        adminGet(QUEUE + "?status=ALL&keyword=지민").andExpect(jsonPath("$.content.length()").value(1));

        creatorGet(STUDIO + "/settlement").andExpect(status().isOk())
                .andExpect(jsonPath("$.businessTypeChange.requestId").value(requestId))
                .andExpect(jsonPath("$.businessTypeChange.status").value("PENDING"))
                .andExpect(jsonPath("$.businessTypeChange.businessRegistrationNumber").value("123-45-67890"))
                .andExpect(jsonPath("$.businessTypeChange.evidence.fileName").value("사업자등록증.pdf"))
                .andExpect(jsonPath("$.actions.businessTypeChange").value("CANCEL"));

        adminGet("/v1/admin/creators/" + creator.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.settlementAccount.pendingBusinessTypeChange.changeRequestId").value(requestId))
                .andExpect(jsonPath("$.settlementAccount.pendingBusinessTypeChange.type").value("TO_BUSINESS"));
    }

    @Test
    @DisplayName("[BT-02] 열린 요청 중복 409 · 현재 구분과 같은 방향 409 · 등록번호 형식 400 · 증빙 누락 400")
    void createValidation() throws Exception {
        Map<String, Object> sameDirection = body("INDIVIDUAL");
        sameDirection.put("residentRegistrationNumber", RESIDENT);
        create(sameDirection).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_BUSINESS_TYPE_MISMATCH"));
        toBusiness("1234567890").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("올바른 사업자등록번호 형식으로 입력해 주세요. (예: 000-00-00000)"));
        Map<String, Object> noEvidence = body("BUSINESS");
        noEvidence.put("businessRegistrationNumber", "123-45-67890");
        noEvidence.remove("evidenceFileUrl");
        create(noEvidence).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_EVIDENCE_REQUIRED"));

        toBusiness("123-45-67890").andExpect(status().isCreated());
        toBusiness("123-45-67890").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_PROFILE_PENDING"));
    }

    @Test
    @DisplayName("[BT-03 · BT-04] 비사업자 전환 — 항목은 마스킹만 · 원문은 암호문으로만 · 응답에 원문 없음 → 취소하면 암호문도 지운다")
    void toIndividualStoresOnlyCipher() throws Exception {
        makeBusinessCreator();
        String response = toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("2345678");
        long requestId = idOf(response);

        ChangeRequest stored = request(requestId);
        assertThat(stored.getResidentNumberEnc()).isNotNull().doesNotContain("2345678");
        assertThat(personalDataCipher.decrypt(stored.getResidentNumberEnc())).isEqualTo("9508122345678");
        assertThat(inTransaction(() -> request(requestId).getItems().stream()
                .map(i -> i.getRequestedValue()).toList())).contains("INDIVIDUAL", "950812-*******");
        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.businessTypeChange.maskedResidentNumber").value("950812-*******"));

        studioPost(STUDIO + "/business-type-change-requests/" + requestId + "/cancel").andExpect(status().isNoContent());
        assertThat(request(requestId).getStatus()).isEqualTo(ChangeRequestStatus.CANCELED);
        assertThat(request(requestId).getResidentNumberEnc()).isNull();
        creatorGet(STUDIO + "/settlement").andExpect(jsonPath("$.businessTypeChange").doesNotExist())
                .andExpect(jsonPath("$.actions.businessTypeChange").value("REQUEST_TO_INDIVIDUAL"));
    }

    @Test
    @DisplayName("[C3a] 어드민 상세(사업자 전환) — 대조표 6행 source · 계좌 마스킹 · 실명은 대기 중에만 · 대조 값 · 「승인하면」(기존 구분 유지 정산)")
    void adminDetailToBusiness() throws Exception {
        registerCreatorAccount();
        Settlement retained = seedSettlement("가을 공구", 1_000_000, SettlementStatus.PAYOUT_SCHEDULED);
        // 이미 확정된 정산만 기존 구분으로 끝난다(확정일 스냅샷 · 12-10 2-3).
        jdbc.update("UPDATE settlement SET confirmed_at = ? WHERE settlement_id = ?",
                java.time.LocalDateTime.now().minusDays(1), retained.getId());
        seedSettlement("겨울 공구", 1_000_000, SettlementStatus.REVIEWING);   // 확정 전 — 새 구분으로 확정된다
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        JsonNode body = json(adminGet(QUEUE + "/" + requestId).andExpect(status().isOk())
                .andExpect(jsonPath("$.requester.type").value("CREATOR"))
                .andExpect(jsonPath("$.requesterName").doesNotExist())
                .andExpect(jsonPath("$.diff.length()").value(7))
                .andExpect(jsonPath("$.diff[0].fieldKey").value("CREATOR_BUSINESS_TYPE"))
                .andExpect(jsonPath("$.diff[0].currentValue").value("개인 (비사업자)"))
                .andExpect(jsonPath("$.diff[0].requestedValue").value("개인사업자"))
                .andExpect(jsonPath("$.diff[0].source").value("REQUEST"))
                .andExpect(jsonPath("$.diff[1].requestedValue").value("214-37-55120"))
                .andExpect(jsonPath("$.diff[2].source").value("DOCUMENT"))
                // 과세유형(12-10 2-1) — 사업자 전환과 함께 받는다.
                .andExpect(jsonPath("$.diff[3].fieldKey").value("CREATOR_TAX_TYPE"))
                .andExpect(jsonPath("$.diff[3].requestedValue").value("일반과세자"))
                .andExpect(jsonPath("$.diff[4].fieldKey").value("PAYOUT_METHOD"))
                .andExpect(jsonPath("$.diff[4].source").value("DERIVED"))
                .andExpect(jsonPath("$.diff[5].source").value("CHECK"))
                .andExpect(jsonPath("$.diff[6].source").value("LIVE"))
                .andExpect(jsonPath("$.evidence.documentLabel").value("사업자등록증"))
                .andExpect(jsonPath("$.holderCheck.currentHolder").value("김지민"))
                .andExpect(jsonPath("$.holderCheck.rule").value("REPRESENTATIVE_NAME"))
                .andExpect(jsonPath("$.holderCheck.mismatch").value(false))
                .andExpect(jsonPath("$.compareItems[0].value").value("김지민"))
                .andExpect(jsonPath("$.approvalImpact.appliesFrom").value("NEXT_CONFIRMATION"))
                .andExpect(jsonPath("$.approvalImpact.payoutMethodBefore").value("WITHHOLDING_3_3"))
                .andExpect(jsonPath("$.approvalImpact.payoutMethodAfter").value("TAX_INVOICE"))
                .andExpect(jsonPath("$.approvalImpact.retainedSettlements.length()").value(1))
                .andExpect(jsonPath("$.approvalImpact.retainedSettlements[0].settlementId").value(retained.getId()))
                .andExpect(jsonPath("$.approvalImpact.accountChangeRequired").value(false))
                .andExpect(jsonPath("$.history[0].actorLabel").value("쇼룸 스튜디오")));
        assertThat(body.toString()).doesNotContain("123456789012");

        adminPost(QUEUE + "/" + requestId + "/reject", Map.of("reasonType", "LICENSE_UNREADABLE")).andExpect(status().isOk());
        adminGet(QUEUE + "/" + requestId + "?status=ALL")
                .andExpect(jsonPath("$.holderCheck.currentHolder").value("김*민"))
                .andExpect(jsonPath("$.approvalImpact").doesNotExist());
    }

    @Test
    @DisplayName("[C5b] 어드민 상세(비사업자 전환) — 폐업사실증명원 · 등록번호 「폐업」(DERIVED) · 생년월일 서버 대조 MATCH / MISMATCH")
    void adminDetailToIndividualBirthdayCheck() throws Exception {
        makeBusinessCreator();
        jdbc.update("UPDATE creator SET birthday = '1995-08-12' WHERE creator_id = ?", creator.getId());
        long matching = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        adminGet(QUEUE + "/" + matching).andExpect(status().isOk())
                .andExpect(jsonPath("$.evidence.documentLabel").value("폐업사실증명원"))
                .andExpect(jsonPath("$.diff[1].requestedValue").value("폐업"))
                .andExpect(jsonPath("$.diff[1].source").value("DERIVED"))
                .andExpect(jsonPath("$.diff[2].fieldKey").value("CREATOR_RESIDENT_NUMBER"))
                .andExpect(jsonPath("$.diff[2].requestedValue").value("등록됨"))
                .andExpect(jsonPath("$.compareItems[1].key").value("BIRTHDAY"))
                .andExpect(jsonPath("$.compareItems[1].serverCheck").value("MATCH"))
                .andExpect(jsonPath("$.referenceItems[0].value").value("등록됨"));

        studioPost(STUDIO + "/business-type-change-requests/" + matching + "/cancel").andExpect(status().isNoContent());
        // AK-42 — 본인인증 생년월일과 다른 번호는 저장하지 않는다.
        toIndividual("950813-2345678").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CREATOR_RESIDENT_NUMBER_BIRTHDAY_MISMATCH"));
        // 요청 뒤 본인인증이 바뀌면 어드민 대조가 MISMATCH 로 보인다.
        long other = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        jdbc.update("UPDATE creator SET birthday = '1995-08-13' WHERE creator_id = ?", creator.getId());
        adminGet(QUEUE + "/" + other).andExpect(jsonPath("$.compareItems[1].serverCheck").value("MISMATCH"));
    }

    @Test
    @DisplayName("[BT-05] 사업자 전환 승인 — 구분 · 등록번호 · 등록증(증빙) 반영 · 주민번호 암호문은 남는다 · 이력 · 배너 승인 → 확인하면 사라짐 · 정산 정보 확정일")
    void approveToBusiness() throws Exception {
        registerCreatorResidentNumber();
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.requester.type").value("CREATOR"));
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_NOT_PENDING"));

        Creator converted = reloadCreator();
        assertThat(converted.getBusinessType()).isEqualTo(CreatorBusinessType.BUSINESS);
        assertThat(converted.getBusinessRegistrationNumber()).isEqualTo("214-37-55120");
        assertThat(converted.getBusinessLicenseImageUrl()).isEqualTo("https://cdn.showroomz.test/creator-document/evidence.pdf");
        assertThat(converted.getResidentRegistrationNumberEnc()).isNotNull();
        assertThat(events()).contains(CreatorAdminEventType.BUSINESS_TYPE_CHANGE_APPROVED);

        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.businessType.value").value("BUSINESS"))
                .andExpect(jsonPath("$.businessType.confirmedAt").isNotEmpty())
                .andExpect(jsonPath("$.business.license.fileName").value("사업자등록증.pdf"))
                .andExpect(jsonPath("$.businessTypeChange.status").value("APPROVED"))
                .andExpect(jsonPath("$.actions.businessTypeChange").value("REQUEST_TO_INDIVIDUAL"));
        studioPost(STUDIO + "/business-type-change-requests/" + requestId + "/acknowledge").andExpect(status().isNoContent());
        studioPost(STUDIO + "/business-type-change-requests/" + requestId + "/acknowledge").andExpect(status().isNoContent());
        creatorGet(STUDIO + "/settlement").andExpect(jsonPath("$.businessTypeChange").doesNotExist());
        adminGet("/v1/admin/creators/" + creator.getId())
                .andExpect(jsonPath("$.settlementAccount.pendingBusinessTypeChange").doesNotExist());
    }

    @Test
    @DisplayName("[BT-06] 비사업자 전환 승인 — 주민번호(요청 암호문 그대로) · 등록 시각 반영 · 등록번호는 남는다 · 요청 행 암호문은 지운다")
    void approveToIndividual() throws Exception {
        makeBusinessCreator();
        long requestId = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isOk());

        Creator converted = reloadCreator();
        assertThat(converted.getBusinessType()).isEqualTo(CreatorBusinessType.INDIVIDUAL);
        assertThat(personalDataCipher.decrypt(converted.getResidentRegistrationNumberEnc())).isEqualTo("9508122345678");
        assertThat(converted.getResidentRegistrationNumberMasked()).isEqualTo("950812-*******");
        assertThat(converted.getResidentNumberRegisteredAt()).isNotNull();
        assertThat(converted.getBusinessRegistrationNumber()).isEqualTo("312-81-40177");
        assertThat(request(requestId).getResidentNumberEnc()).isNull();
    }

    @Test
    @DisplayName("[BT-07] 반려 — 브랜드 사유 400 · 기타 상세 없음 400 · 정형 사유 → 배너 사유 문장 그대로 · 이력 · 즉시 재요청 가능")
    void reject() throws Exception {
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String reject = QUEUE + "/" + requestId + "/reject";

        adminPost(reject, Map.of("reasonType", "EVIDENCE_MISSING")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_REJECT_REASON_TYPE_MISMATCH"));
        adminPost(reject, Map.of("reasonType", "OTHER")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_REJECT_DETAIL_REQUIRED"));
        // 등록증 사유 3종 · 휴폐업 · 과세유형 2종 · 기타 — 받지 않는 서류의 사유는 뺐다(1226 AF-23 ⑤).
        adminGet(QUEUE + "/reject-reasons?type=TO_BUSINESS").andExpect(jsonPath("$.length()").value(7));

        adminPost(reject, Map.of("reasonType", "LICENSE_OWNER_NAME_MISMATCH")).andExpect(status().isOk())
                .andExpect(jsonPath("$.rejectReason").value("등록증의 대표자명이 본인 실명과 다름"));
        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.businessTypeChange.status").value("REJECTED"))
                .andExpect(jsonPath("$.businessTypeChange.rejectReason.label").value("등록증의 대표자명이 본인 실명과 다름"));
        assertThat(events()).contains(CreatorAdminEventType.BUSINESS_TYPE_CHANGE_REJECTED);
        assertThat(reloadCreator().getBusinessType()).isEqualTo(CreatorBusinessType.INDIVIDUAL);

        // 반려 배너를 닫지 않고 다시 요청 — 새 요청이 옛 배너를 대신한다.
        toBusiness("214-37-55120").andExpect(status().isCreated());
        assertThat(request(requestId).getResultAcknowledgedAt()).isNotNull();
    }

    @Test
    @DisplayName("[BT-08] 승인 직전 다른 경로로 구분이 바뀜 409 · PG 셀러가 연결된 인플루언서 409(재등록 대기) — 요청은 대기 그대로")
    void approveGuards() throws Exception {
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        jdbc.update("UPDATE creator SET pg_partner_id = 'FAKE-SELLER-1' WHERE creator_id = ?", creator.getId());
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_PG_RESYNC_PENDING"));

        jdbc.update("UPDATE creator SET pg_partner_id = NULL, business_type = 'BUSINESS' WHERE creator_id = ?", creator.getId());
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_BUSINESS_TYPE_MISMATCH"));
        assertThat(request(requestId).getStatus()).isEqualTo(ChangeRequestStatus.PENDING);
    }

    @Test
    @DisplayName("[회귀] 셀러 API 는 인플루언서 유형 400 · 셀러가 인플루언서 요청 id 로 취소 · 확인하면 403(500 아님)")
    void brandPathGuards() throws Exception {
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/v1/seller/change-requests").header(HttpHeaders.AUTHORIZATION, brandToken)
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of(
                                "type", "TO_BUSINESS", "reason", "전환",
                                "items", List.of(Map.of("fieldKey", "CREATOR_BUSINESS_TYPE", "requestedValue", "BUSINESS")),
                                "evidenceFileUrl", "https://x", "evidenceFileName", "a.pdf", "evidenceFileSize", 10))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_TYPE_NOT_ALLOWED"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/v1/seller/change-requests/latest?type=TO_INDIVIDUAL").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/v1/seller/change-requests/" + requestId + "/cancel").header(HttpHeaders.AUTHORIZATION, brandToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_ACCESS_DENIED"));
    }

    // ------------------------------------------------------------------ 시나리오 보완(50 테스트 시나리오 14-2) — 스튜디오 접수
    // 접수 경계 · 취소 · 확인 거절 · 요청 코드 순번은 CreatorBusinessTypeChangeScenarioIntegrationTest(06-16 시나리오)가 본다.

    @Test
    @DisplayName("[BX-04 · BX-05] 증빙 크기 없음 400 · 파일명 공백 400 / 열린 요청이 있어도 형식 오류가 먼저(400) — 열린 요청 검사(409)는 마지막")
    void evidenceRulesAndValidationOrder() throws Exception {
        Map<String, Object> blankName = businessBody();
        blankName.put("evidenceFileName", " ");
        create(blankName).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHANGE_REQUEST_EVIDENCE_REQUIRED"));
        Map<String, Object> noSize = businessBody();
        noSize.remove("evidenceFileSize");
        create(noSize).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHANGE_REQUEST_EVIDENCE_REQUIRED"));

        create(businessBody()).andExpect(status().isCreated());
        toBusiness("1234567890").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        create(noSize).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHANGE_REQUEST_EVIDENCE_REQUIRED"));
        toBusiness("214-37-55120").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_PROFILE_PENDING"));
    }

    @Test
    @DisplayName("[BX-06] 계좌 확인 중 · 확인 실패 · 정지 · 탈퇴 심사 중에도 접수한다(버튼은 모든 상태에서 같은 자리)")
    void requestAllowedInEveryState() throws Exception {
        moveTo(groupBuy.getId(), showroomz.domain.groupbuy.type.GroupBuyStatus.ENDED);
        List<Runnable> states = List.of(
                () -> jdbc.update("UPDATE creator SET account_verification_status = 'VERIFYING' WHERE creator_id = ?", creator.getId()),
                () -> jdbc.update("UPDATE creator SET account_verification_status = 'FAILED' WHERE creator_id = ?", creator.getId()),
                () -> jdbc.update("UPDATE creator SET status = 'SUSPENDED' WHERE creator_id = ?", creator.getId()),
                () -> withdrawalService.request(creator.getId(), "활동 중단", java.time.LocalDateTime.now()));
        for (Runnable state : states) {
            state.run();
            long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
            studioPost(STUDIO + "/business-type-change-requests/" + requestId + "/cancel").andExpect(status().isNoContent());
        }
    }

    // ------------------------------------------------------------------ 시나리오 보완 — 어드민 처리 → 스튜디오 반영

    @Test
    @DisplayName("[BT-05 정산] 사업자 전환 승인 — 승인 전 생성 · 승인 뒤 확정된 정산은 확정일 값(사업자 · 세금계산서 보류 · 12-10 2-3) · "
            + "주민번호 사유로 막히지 않는다")
    void approvalAppliesAtConfirmation() throws Exception {
        registerCreatorAccount();
        registerCreatorResidentNumber();
        Settlement before = seedSettlement("가을 공구", 1_000_000, SettlementStatus.REVIEWING);
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isOk());
        Settlement confirmed = confirm(before);

        assertThat(confirmed.getCreatorBusinessType()).isEqualTo(CreatorBusinessType.BUSINESS);
        assertThat(confirmed.getCreatorTaxType()).isEqualTo(showroomz.domain.member.creator.type.CreatorTaxType.GENERAL);
        assertThat(confirmed.getEvidenceType()).isEqualTo(showroomz.domain.settlement.type.SettlementEvidenceType.TAX_INVOICE);
        assertThat(confirmed.getWithholdingAmount()).isZero();
        assertThat(confirmed.getTaxProfileSnapshotAt()).isNotNull();
        // 세금계산서 확인 전 — 주민번호가 아니라 증빙 사유로 보류된다.
        assertThat(payout(before.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);
        assertThat(payout(before.getId(), SettlementPayee.CREATOR).getAmount()).isEqualTo(confirmed.getCreatorPayoutAmount());
        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.residentNumber").doesNotExist())
                .andExpect(jsonPath("$.taxInvoiceRecipient").exists())
                .andExpect(jsonPath("$.business.license.fileSize").value(1_258_291));
    }

    @Test
    @DisplayName("[BT-06 정산 · T10] 비사업자 전환 승인 — 승인 전 확정된 사업자 정산은 세금계산서 사유 보류 유지 · 계좌 확인 상태는 그대로 · 배너 승인")
    void approvalToIndividualKeepsBusinessHold() throws Exception {
        registerCreatorAccount();
        makeBusinessCreator();
        jdbc.update("UPDATE creator SET account_verification_status = 'VERIFIED' WHERE creator_id = ?", creator.getId());
        Settlement before = seedSettlement("가을 공구", 1_000_000, SettlementStatus.REVIEWING);
        jdbc.update("UPDATE settlement SET creator_business_type = 'BUSINESS' WHERE settlement_id = ?", before.getId());
        confirm(before);
        assertThat(payout(before.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);
        // 확정이 PG 셀러를 연결한다 — 셀러 연결 인플루언서의 승인은 S6(재등록) 전까지 임시 가드가 막으므로 연결만 걷어 낸다.
        jdbc.update("UPDATE creator SET pg_partner_id = NULL WHERE creator_id = ?", creator.getId());
        long requestId = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isOk());
        payoutService.releaseBlocked(java.time.LocalDate.now());

        assertThat(payout(before.getId(), SettlementPayee.CREATOR).getStatus()).isEqualTo(PayoutStatus.BLOCKED);
        assertThat(reloadCreator().getAccountVerificationStatus()).isEqualTo(CreatorAccountVerificationStatus.VERIFIED);
        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.businessType.value").value("INDIVIDUAL"))
                .andExpect(jsonPath("$.residentNumber.masked").value("950812-*******"))
                .andExpect(jsonPath("$.residentNumber.registeredAt").isNotEmpty())
                .andExpect(jsonPath("$.business").doesNotExist())
                .andExpect(jsonPath("$.businessTypeChange.type").value("TO_INDIVIDUAL"))
                .andExpect(jsonPath("$.businessTypeChange.status").value("APPROVED"))
                .andExpect(jsonPath("$.account.verification.status").value("VERIFIED"))
                .andExpect(jsonPath("$.actions.businessTypeChange").value("REQUEST_TO_BUSINESS"));
    }

    @Test
    @DisplayName("[BA-01 · BA-02] 탈퇴 회원 승인 409(요청 대기 유지) · 정지 회원 승인은 허용")
    void approveWithdrawnAndSuspended() throws Exception {
        long requestId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        jdbc.update("UPDATE creator SET status = 'WITHDRAWN' WHERE creator_id = ?", creator.getId());
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CREATOR_WITHDRAWN"));
        assertThat(request(requestId).getStatus()).isEqualTo(ChangeRequestStatus.PENDING);
        assertThat(reloadCreator().getBusinessType()).isEqualTo(CreatorBusinessType.INDIVIDUAL);

        jdbc.update("UPDATE creator SET status = 'SUSPENDED' WHERE creator_id = ?", creator.getId());
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isOk());
        assertThat(reloadCreator().getBusinessType()).isEqualTo(CreatorBusinessType.BUSINESS);
    }

    @Test
    @DisplayName("[BA-03 · BA-04 · BA-05] 기타 사유 — 상세 501자 400 · 500자는 배너에 그대로 / 비사업자 전환 사유 4종 / 처리된 건 재반려 400")
    void otherReasonAndReasonList() throws Exception {
        makeBusinessCreator();
        long requestId = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        adminGet(QUEUE + "/reject-reasons?type=TO_INDIVIDUAL").andExpect(jsonPath("$.length()").value(4));

        String reject = QUEUE + "/" + requestId + "/reject";
        adminPost(reject, Map.of("reasonType", "OTHER", "reasonDetail", "가".repeat(501))).andExpect(status().isBadRequest());
        String detail = "폐업사실증명원 발급일이 요청일 이후입니다. " + "가".repeat(470);
        adminPost(reject, Map.of("reasonType", "OTHER", "reasonDetail", detail)).andExpect(status().isOk());

        creatorGet(STUDIO + "/settlement")
                .andExpect(jsonPath("$.businessTypeChange.status").value("REJECTED"))
                .andExpect(jsonPath("$.businessTypeChange.rejectReason.code").value("OTHER"))
                .andExpect(jsonPath("$.businessTypeChange.rejectReason.label").value("기타"))
                .andExpect(jsonPath("$.businessTypeChange.rejectReasonDetail").value(detail));
        assertThat(request(requestId).getResidentNumberEnc()).isNull();

        adminPost(reject, Map.of("reasonType", "CLOSURE_NOT_CONFIRMED")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_NOT_PENDING"));
        adminPost(QUEUE + "/" + requestId + "/approve", Map.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHANGE_REQUEST_NOT_PENDING"));
        assertThat(events()).containsOnlyOnce(CreatorAdminEventType.BUSINESS_TYPE_CHANGE_REJECTED);
    }

    @Test
    @DisplayName("[BA-08 · BX-08] 승인 배너를 닫지 않고 반대 방향 요청 — 옛 배너 자동 확인 · 다시 승인되면 확정일은 가장 최근 승인 · 주민번호는 새 요청 값")
    void oppositeDirectionAfterApproval() throws Exception {
        registerCreatorResidentNumber();
        long toBusinessId = idOf(toBusiness("214-37-55120").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        adminPost(QUEUE + "/" + toBusinessId + "/approve", Map.of()).andExpect(status().isOk());
        java.time.LocalDateTime firstApproval = request(toBusinessId).getProcessedAt();

        long toIndividualId = idOf(toIndividual(RESIDENT).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(request(toBusinessId).getResultAcknowledgedAt()).isNotNull();
        creatorGet(STUDIO + "/settlement").andExpect(jsonPath("$.businessTypeChange.requestId").value(toIndividualId));

        adminPost(QUEUE + "/" + toIndividualId + "/approve", Map.of()).andExpect(status().isOk());

        Creator converted = reloadCreator();
        assertThat(converted.getBusinessType()).isEqualTo(CreatorBusinessType.INDIVIDUAL);
        assertThat(personalDataCipher.decrypt(converted.getResidentRegistrationNumberEnc())).isEqualTo("9508122345678");
        assertThat(converted.getBusinessRegistrationNumber()).isEqualTo("214-37-55120");
        java.time.LocalDateTime secondApproval = request(toIndividualId).getProcessedAt();
        assertThat(secondApproval).isAfterOrEqualTo(firstApproval);
        // 응답 시각은 초 단위 + 'Z' 표기다.
        String confirmedAt = json(creatorGet(STUDIO + "/settlement")).at("/businessType/confirmedAt").asText();
        assertThat(java.time.LocalDateTime.parse(confirmedAt.replace("Z", "")))
                .isEqualTo(secondApproval.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> businessBody() {
        Map<String, Object> body = body("BUSINESS");
        body.put("businessRegistrationNumber", "214-37-55120");
        return body;
    }

    private void makeBusinessCreator() {
        makeCreatorBusiness();
        jdbc.update("UPDATE creator SET business_registration_number = ? WHERE creator_id = ?", "312-81-40177", creator.getId());
    }

    private ResultActions toBusiness(String businessRegistrationNumber) throws Exception {
        Map<String, Object> body = body("BUSINESS");
        body.put("businessRegistrationNumber", businessRegistrationNumber);
        return create(body);
    }

    private ResultActions toIndividual(String residentNumber) throws Exception {
        Map<String, Object> body = body("INDIVIDUAL");
        body.put("residentRegistrationNumber", residentNumber);
        body.put("evidenceFileName", "폐업사실증명원.pdf");
        return create(body);
    }

    private Map<String, Object> body(String targetType) {
        Map<String, Object> body = new HashMap<>();
        body.put("targetType", targetType);
        body.put("taxType", "GENERAL");   // 사업자 전환은 과세유형 필수(12-10 2-1) — 비사업자 전환은 무시
        body.put("evidenceFileUrl", "https://cdn.showroomz.test/creator-document/evidence.pdf");
        body.put("evidenceFileName", "사업자등록증.pdf");
        body.put("evidenceFileSize", 1_258_291);
        return body;
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return mockMvc.perform(post(STUDIO + "/business-type-change-requests").header(HttpHeaders.AUTHORIZATION, creatorToken)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions studioPost(String url) throws Exception {
        return mockMvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, creatorToken));
    }

    private long idOf(String json) {
        try {
            return objectMapper.readTree(json).path("requestId").asLong();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private ChangeRequest request(long requestId) {
        return brandChangeRequests.findById(requestId).orElseThrow();
    }

    private Creator reloadCreator() {
        return creatorRepository.findById(creator.getId()).orElseThrow();
    }

    /**
     * 어드민 처리 이력 API 가 보여 주는 사건 — 사업자 구분 변경 승인 · 반려는 요청 행에서 파생되고 저장되지 않는다(정합 계획서 R1-8). 저장 이력에
     * 변경 요청 행이 새로 생기지 않는 것도 함께 본다(같은 사건이 두 줄이 되지 않게).
     */
    private List<CreatorAdminEventType> events() throws Exception {
        assertThat(adminHistories.findByCreatorIdOrderByCreatedAtDescIdDesc(creator.getId()))
                .noneMatch(h -> "CHANGE_REQUEST".equals(h.getRefType()));
        List<CreatorAdminEventType> types = new java.util.ArrayList<>();
        json(adminGet("/v1/admin/creators/" + creator.getId() + "/histories?page=1&size=100"))
                .path("content").forEach(item -> types.add(CreatorAdminEventType.valueOf(item.path("eventType").asText())));
        return types;
    }
}
