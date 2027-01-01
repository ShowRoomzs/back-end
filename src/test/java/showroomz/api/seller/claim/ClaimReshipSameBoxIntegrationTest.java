package showroomz.api.seller.claim;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.service.OrderClaimService.Item;
import showroomz.domain.order.type.ClaimReason;
import showroomz.domain.order.type.ClaimType;
import showroomz.support.IntegrationTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 같은 박스의 신청을 한 송장으로 다시 보낸다(1220 수정계획 4-3 · 요청 O · P · Q). 다른 박스끼리 같은 송장은 그대로 막는다. */
@IntegrationTest
class ClaimReshipSameBoxIntegrationTest extends ClaimTestSupport {

    private static final String[] HEADER = {"접수번호", "택배사", "송장번호"};

    @Test
    @DisplayName("등록 — 같은 박스 두 건은 같은 송장으로 함께 · 따로 등록해도 된다. 다른 박스는 중복이다")
    void sameInvoiceWithinBox() throws Exception {
        List<Long> together = reshipReadyBox();
        List<Long> oneByOne = reshipReadyBox();
        Long outsider = passed(exchangeClaim(deliveredGroup(creamVariant, 1), creamVariant));
        String first = newInvoice();
        String second = newInvoice();

        sellerPost(SELLER_CLAIMS + "/reshipments", Map.of("items", List.of(
                reshipRow(together.get(0), "CJ", first), reshipRow(together.get(1), "CJ", first))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeeded").value(2));
        registerReship(oneByOne.get(0), "CJ", second).andExpect(jsonPath("$.succeeded").value(1));
        registerReship(oneByOne.get(1), "CJ", second).andExpect(jsonPath("$.succeeded").value(1));

        registerReship(outsider, "CJ", first).andExpect(jsonPath("$.succeeded").value(0))
                .andExpect(jsonPath("$.skipped[0].code").value("INVOICE_DUPLICATE"));
    }

    @Test
    @DisplayName("업로드 — 같은 박스 같은 송장은 「함께 발송」 · 같은 박스의 빈 행은 건너뜀 · 다른 박스가 같은 송장이면 묶음 칸을 고쳐도 중복")
    void upload() throws Exception {
        List<Long> box = reshipReadyBox();
        List<Long> halfFilled = reshipReadyBox();
        Long outsider = passed(exchangeClaim(deliveredGroup(creamVariant, 1), creamVariant));

        uploadReshipments(xlsx(List.of(new String[]{"접수번호", "묶음", "택배사", "송장번호"},
                new String[]{"CLM-" + box.get(0), "CLM-" + box.get(0), "CJ", "640012345678"},
                new String[]{"CLM-" + box.get(1), "CLM-" + box.get(0), "CJ", "640012345678"},
                new String[]{"CLM-" + halfFilled.get(0), "CLM-" + halfFilled.get(0), "CJ", "640099998888"},
                new String[]{"CLM-" + halfFilled.get(1), "CLM-" + halfFilled.get(0), "", ""},
                new String[]{"CLM-" + outsider, "CLM-" + box.get(0), "CJ", "640012345678"})))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(4))
                .andExpect(jsonPath("$.validRows").value(3))
                .andExpect(jsonPath("$.rows[0].message").value("함께 발송"))
                .andExpect(jsonPath("$.rows[1].representativeClaimNumber").value(org.hamcrest.Matchers.startsWith("CLM-")))
                .andExpect(jsonPath("$.rows[1].valid").value(true))
                .andExpect(jsonPath("$.rows[1].message").value("함께 발송"))
                .andExpect(jsonPath("$.rows[2].valid").value(true))
                .andExpect(jsonPath("$.rows[2].message").value(nullValue()))
                .andExpect(jsonPath("$.rows[3].errorCode").value("INVOICE_DUPLICATE"));

        // 박스에 송장이 하나도 없으면 빈 행은 여전히 오류다.
        uploadReshipments(xlsx(List.of(HEADER, new String[]{"CLM-" + box.get(0), "CJ", ""},
                new String[]{"CLM-" + box.get(1), "", ""})))
                .andExpect(jsonPath("$.validRows").value(0)).andExpect(jsonPath("$.totalRows").value(2));
    }

    @Test
    @DisplayName("다운로드 — 묶음 칸은 박스의 첫 접수번호이고 같은 박스는 붙어서 나온다 · 상세에 함께 보낸 신청이 보인다")
    void exportBundle() throws Exception {
        List<Long> box = reshipReadyBox();
        Long alone = passed(exchangeClaim(deliveredGroup(creamVariant, 1), creamVariant));

        List<List<String>> sheet = readSheet(sellerPost(SELLER_CLAIMS + "/reshipments/export",
                Map.of("columns", List.of("CLAIM_NUMBER", "BUNDLE"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray());

        assertThat(sheet.get(0).subList(0, 2)).containsExactly("접수번호", "묶음");
        String lead = "CLM-" + Math.min(box.get(0), box.get(1));
        assertThat(sheet.subList(1, 4)).extracting(row -> row.get(0) + "|" + row.get(1)).containsExactlyInAnyOrder(
                "CLM-" + box.get(0) + "|" + lead, "CLM-" + box.get(1) + "|" + lead, "CLM-" + alone + "|CLM-" + alone);
        List<String> bundles = sheet.subList(1, 4).stream().map(row -> row.get(1)).toList();
        assertThat(bundles.lastIndexOf(lead) - bundles.indexOf(lead)).isEqualTo(1);

        sellerGet(SELLER_CLAIMS + "/" + box.get(0)).andExpect(jsonPath("$.sameBoxClaims.length()").value(1))
                .andExpect(jsonPath("$.sameBoxClaims[0].claimNumber").value("CLM-" + box.get(1)));
        sellerGet(SELLER_CLAIMS + "/" + alone).andExpect(jsonPath("$.sameBoxClaims.length()").value(0));
    }

    @Test
    @DisplayName("Q-1 현재 동작 — 같은 박스에서 한 건이 사유 번복으로 결제를 기다려도 통과한 건은 먼저 재발송 대기가 된다")
    void passedClaimShipsBeforeOverturnPayment() throws Exception {
        List<Long> box = exchangeBox();
        received(box.get(0));
        received(box.get(1));
        sellerPost(SELLER_CLAIMS + "/" + box.get(0) + "/inspection/overturn", Map.of(
                "explanation", "단순 변심으로 확인", "evidenceImageUrls", List.of("https://img.test/o1.jpg")))
                .andExpect(status().isOk());
        sellerPost(SELLER_CLAIMS + "/" + box.get(1) + "/inspection/pass", Map.of()).andExpect(status().isOk());

        assertThat(claimStatus(box.get(0))).isEqualTo("REJECT_HOLD");
        assertThat(claimStatus(box.get(1))).isEqualTo("RESHIP_READY");
        registerReship(box.get(1), "CJ", newInvoice()).andExpect(jsonPath("$.succeeded").value(1));
    }

    /** 한 박스 · 교환 2건 · 둘 다 재발송 대기. */
    private List<Long> reshipReadyBox() throws Exception {
        List<Long> claimIds = exchangeBox();
        for (Long claimId : claimIds) {
            passed(claimId);
        }
        assertThat(claimIds).allSatisfy(claimId -> assertThat(claimStatus(claimId)).isEqualTo("RESHIP_READY"));
        return claimIds;
    }

    private List<Long> exchangeBox() throws Exception {
        OrderDeliveryGroup group = deliveredTwoItemGroup();
        List<Item> items = List.of(
                new Item(itemOf(group, creamVariant).getId(), 1, creamVariant.getVariantId()),
                new Item(itemOf(group, serumVariant).getId(), 1, serumVariant.getVariantId()));
        List<Long> claimIds = requestClaim(group, ClaimType.EXCHANGE, ClaimReason.DAMAGED_OR_DEFECTIVE, items, newInvoice()).claimIds();
        assertThat(claimIds).hasSize(2);
        return claimIds;
    }
}
