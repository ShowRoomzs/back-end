package showroomz.api.seller.claim;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.service.ClaimStorageNoticeService;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.global.error.exception.BusinessException;
import showroomz.support.IntegrationTest;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 반려 이의를 브랜드에 보이고 처리 중에는 기한을 멈춘다(1220 수정계획 4-2 · 요청 N). 문의 원문은 브랜드에 싣지 않는다.
 * 멈춤은 재발송비 청구 단위인 박스에 걸린다.
 */
@IntegrationTest
class SellerClaimDisputePauseIntegrationTest extends ClaimTestSupport {

    private static final String INQUIRIES = "/v1/user/inquiries";
    private static final String CONTENT = "받았을 때부터 오염이 있었습니다.";

    @Autowired private ClaimStorageNoticeService storageNoticeService;

    @Test
    @DisplayName("이의 접수 → 브랜드 목록 · 상세에 이의 블록과 이력 · 원문은 없음 · 고지 멈춤 → 문의 삭제 → 멈춘 날수만큼 기한이 밀린다")
    void pausedWhileDisputedThenResumed() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        Long collectionId = collectionIdOf(claimId);
        sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.summary.dispute").value(nullValue()));

        long inquiryId = dispute(claimId);

        String detail = sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.dispute.filed").value(true))
                .andExpect(jsonPath("$.summary.dispute.accepted").value(false))
                .andExpect(jsonPath("$.summary.dispute.deadlinePaused").value(true))
                .andExpect(jsonPath("$.history[*].eventType", hasItem("DISPUTE_FILED")))
                .andReturn().getResponse().getContentAsString();
        assertThat(detail).doesNotContain(CONTENT);
        userGet(USER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.reshipFee.deadlinePaused").value(true))
                .andExpect(jsonPath("$.reshipFee.overdue").value(false));

        // 이의가 사흘 전에 걸렸고, 결제 기한은 어제였다.
        LocalDateTime dueAt = now.minusDays(1);
        jdbc.update("UPDATE order_claim_collection SET dispute_paused_at = ? WHERE collection_id = ?", now.minusDays(3), collectionId);
        jdbc.update("UPDATE order_claim_charge SET due_at = ? WHERE collection_id = ?", dueAt, collectionId);
        assertThat(storageNoticeService.findCandidateCollectionIds(now, 100)).doesNotContain(collectionId);
        assertThat(storageNoticeService.noticeCollection(collectionId, now)).isZero();

        mockMvc.perform(delete(INQUIRIES + "/" + inquiryId).header(HttpHeaders.AUTHORIZATION, consumerToken))
                .andExpect(status().is2xxSuccessful());

        assertThat(collectionRow(collectionId).get("dispute_paused_at")).isNull();
        assertThat(jdbc.queryForObject("SELECT due_at FROM order_claim_charge WHERE collection_id = ?", LocalDateTime.class,
                collectionId)).isEqualTo(dueAt.plusDays(3));
        sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.summary.dispute").value(nullValue()))
                .andExpect(jsonPath("$.history[*].eventType", hasItem("DISPUTE_WITHDRAWN")));
        userGet(USER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.reshipFee.deadlinePaused").value(false));
    }

    @Test
    @DisplayName("보관 중 이의 — 보관 기한이 지나도 폐기할 수 없고, 풀리면 멈춘 날수만큼 보관 기한이 늘어난다")
    void disposeBlockedWhileDisputed() throws Exception {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Long claimId = rejectedClaim(returnClaim(deliveredGroup(creamVariant, 1)));
        claimService.recordStorageNotice(claimId, "APP_PUSH", FulfillmentActorType.SYSTEM, null, now.minusMonths(5));
        claimService.recordStorageNotice(claimId, "APP_PUSH", FulfillmentActorType.SYSTEM, null, now.minusMonths(3).minusDays(2));
        sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.actions.canDispose").value(true));

        long inquiryId = dispute(claimId);
        sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.actions.canDispose").value(false))
                .andExpect(jsonPath("$.summary.storage.phase").value("STORING"));
        sellerPost(SELLER_CLAIMS + "/" + claimId + "/dispose", Map.of()).andExpect(status().isConflict());
        assertThatThrownBy(() -> claimService.disposeAfterStorage(claimId, claimMarketId(claimId), 1L, now.plusYears(1)))
                .isInstanceOf(BusinessException.class);
        assertThat(claimStatus(claimId)).isEqualTo("REJECT_HOLD");

        // 열흘 전에 걸린 이의였다 → 이틀 지났던 보관 기한이 여드레 남는다.
        jdbc.update("UPDATE order_claim_collection SET dispute_paused_at = ? WHERE collection_id = ?", now.minusDays(10),
                collectionIdOf(claimId));
        mockMvc.perform(delete(INQUIRIES + "/" + inquiryId).header(HttpHeaders.AUTHORIZATION, consumerToken))
                .andExpect(status().is2xxSuccessful());
        assertThat(((Number) claimRow(claimId).get("dispute_paused_days")).intValue()).isEqualTo(10);
        sellerGet(SELLER_CLAIMS + "/" + claimId).andExpect(jsonPath("$.actions.canDispose").value(false));
        claimService.disposeAfterStorage(claimId, claimMarketId(claimId), 1L, now.plusDays(9));
        assertThat(claimStatus(claimId)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("같은 박스 — 한 건의 이의가 박스 전체를 멈추고, 인용으로 끝나면 남은 건의 기한이 다시 간다 · 인용 건은 결과 라벨이 바뀐다")
    void sameBoxResumesWhenAccepted() throws Exception {
        OrderDeliveryGroup group = deliveredTwoItemGroup();
        List<Long> claims = requestClaim(group, ClaimType.RETURN, ClaimReason.CHANGE_OF_MIND, allItems(group), newInvoice()).claimIds();
        Long disputed = rejectedClaim(claims.get(0));
        Long other = rejectedClaim(claims.get(1));
        Long collectionId = collectionIdOf(disputed);
        dispute(disputed);

        // 이의가 없는 건도 청구를 같이 쓰므로 「기한 멈춤」은 보인다.
        sellerGet(SELLER_CLAIMS + "/" + other).andExpect(jsonPath("$.summary.dispute.filed").value(false))
                .andExpect(jsonPath("$.summary.dispute.deadlinePaused").value(true))
                .andExpect(jsonPath("$.sameBoxClaims.length()").value(1))
                .andExpect(jsonPath("$.sameBoxClaims[0].claimId").value(disputed));
        assertThat(collectionRow(collectionId).get("dispute_paused_at")).isNotNull();

        claimService.acceptRejectionDispute(disputed, 1L, "배송 시점 오염 확인", LocalDateTime.now());

        assertThat(collectionRow(collectionId).get("dispute_paused_at")).isNull();
        assertThat(claimStatus(other)).isEqualTo("REJECT_HOLD");
        sellerGet(SELLER_CLAIMS + "/" + other).andExpect(jsonPath("$.summary.dispute").value(nullValue()));
        sellerGet(SELLER_CLAIMS + "/" + disputed)
                .andExpect(jsonPath("$.summary.dispute.accepted").value(true))
                .andExpect(jsonPath("$.summary.dispute.deadlinePaused").value(false));
        assertThat(sellerGet(SELLER_CLAIMS + "?tab=DONE").andReturn().getResponse().getContentAsString())
                .contains("환불 완료 · 반려 이의 인용");
    }

    @Test
    @DisplayName("반려 사유 → 법적 근거 — 사용 흔적 17②2 · 기간 경과 17① · 신청 상품과 다름은 근거 없음 · 포장 훼손은 받지 않는다")
    void legalBasisFollowsReason() throws Exception {
        assertThat(rejectWith("USED")).isEqualTo("ART17_2_2");
        assertThat(rejectWith("PERIOD_EXPIRED")).isEqualTo("ART17_1");
        assertThat(rejectWith("PRODUCT_MISMATCH")).isNull();

        Long claimId = received(returnClaim(deliveredGroup(creamVariant, 1)));
        Map<String, Object> body = new HashMap<>(rejectBody());
        body.put("reasonCode", "PACKAGE_DAMAGED");
        sellerPost(SELLER_CLAIMS + "/" + claimId + "/inspection/reject", body).andExpect(status().isBadRequest());
        assertThat(claimStatus(claimId)).isEqualTo("RECEIVED");
    }

    /** 옛 화면처럼 다른 법적 근거를 보내도 사유에서 정한 값이 남는다. */
    private Object rejectWith(String reason) throws Exception {
        Long claimId = received(returnClaim(deliveredGroup(creamVariant, 1)));
        Map<String, Object> body = new HashMap<>(rejectBody());
        body.put("reasonCode", reason);
        body.put("legalBasis", "ART17_2_5");
        sellerPost(SELLER_CLAIMS + "/" + claimId + "/inspection/reject", body).andExpect(status().isOk());
        return claimRow(claimId).get("reject_legal_basis");
    }

    private long dispute(Long claimId) throws Exception {
        return json(userPost(INQUIRIES, Map.of("type", "CANCEL_EXCHANGE_RETURN", "content", CONTENT, "claimId", claimId))
                .andExpect(status().isCreated())).get("inquiryId").asLong();
    }
}
