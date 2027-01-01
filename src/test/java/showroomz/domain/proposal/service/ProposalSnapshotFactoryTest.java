package showroomz.domain.proposal.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import showroomz.domain.proposal.type.ProposalSaleMethod;

import static org.assertj.core.api.Assertions.assertThat;

/** 1230 이전에 저장된 사본을 지금 모양으로 읽기(69 계획 3-2) — 저장된 JSON 은 고치지 않는다. */
class ProposalSnapshotFactoryTest {

    private static String v1(String period, String features, String sampleType) {
        return """
                {"schemaVersion":1,"proposalId":5,"title":"겨울 메모","replyDays":14,
                 "contact":{"name":"김민지","email":"md@purelab.co.kr"},"brand":{"marketId":3,"name":"퓨어랩","intro":"소개"},
                 "items":[{"productId":10,"name":"수분 크림 60ml","regularPrice":28000,"groupBuyPrice":22400,"rewardRate":15.0,"features":%s,
                           "options":[],"optionPricesDiffer":false},
                          {"productId":11,"name":"진정 토너","regularPrice":19000,"groupBuyPrice":15200,"rewardRate":12.0,"options":[]}],
                 "conditions":{"rewardRateMin":12.0,"rewardRateMax":15.0,"period":%s,"sample":{"type":"%s","composition":"본품 1개"}},
                 "schedule":{"sampleOffsetDays":3},"content":{"feedCount":0,"reelsCount":1},"shipping":{"deliveryFee":3000},"note":"비고"}
                """.formatted(features, period, sampleType);
    }

    @Test
    @DisplayName("날짜 기간은 글로 · 특장점은 줄바꿈으로 이은 소개로 · 샘플은 무료 · 쇼룸 판매 · 이름은 상품으로")
    void dates() {
        ProposalSnapshotContent c = ProposalSnapshotFactory.read(v1(
                "{\"type\":\"DATES\",\"start\":\"2027-01-12\",\"end\":\"2027-01-18\",\"negotiable\":true}", "[\"가\",\"\",\"다\"]", "ADVANCE"));
        assertThat(c.schemaVersion()).isEqualTo(ProposalSnapshotContent.CURRENT_SCHEMA);
        assertThat(c.name()).isEqualTo("수분 크림 60ml 외 1종 공구 제안");
        assertThat(c.saleMethod()).isEqualTo(ProposalSaleMethod.SHOWROOM);
        assertThat(c.replyUntilClosed()).isFalse();
        assertThat(c.conditions().period().text()).isEqualTo("1월 12일 ~ 1월 18일 (7일)");
        assertThat(c.conditions().period().negotiable()).isTrue();
        assertThat(c.conditions().sample().fee()).isZero();
        assertThat(c.items().get(0).introduction()).isEqualTo("가\n다");
        assertThat(c.items().get(1).introduction()).isNull();
        assertThat(c.brand().intro()).isEqualTo("소개");
        assertThat(c.note()).isEqualTo("비고");
    }

    @Test
    @DisplayName("일수 기간은 「7일」 · 샘플이 없으면 비용도 없다")
    void days() {
        ProposalSnapshotContent c = ProposalSnapshotFactory.read(v1("{\"type\":\"DAYS\",\"days\":7}", "[]", "NONE"));
        assertThat(c.conditions().period().text()).isEqualTo("7일");
        assertThat(c.conditions().sample().fee()).isNull();
        assertThat(c.items().get(0).introduction()).isNull();
    }

    @Test
    @DisplayName("2판 사본(상품마다 리워드율) — 옵션의 1개당 금액으로 읽고, 옵션이 없으면 상품 금액 · 리워드율은 가져오기용으로 남되 응답에는 없다")
    void rewardRateSnapshot() {
        ProposalSnapshotContent c = ProposalSnapshotFactory.read("""
                {"schemaVersion":2,"proposalId":5,"name":"수분 크림 60ml 외 1종 공구 제안","saleMethod":"SHOWROOM",
                 "items":[{"productId":10,"name":"수분 크림 60ml","groupBuyPrice":22400,"rewardRate":15.5,"unitReward":3472,
                           "options":[{"variantId":1,"unitReward":3472},{"variantId":2,"unitReward":7502}]},
                          {"productId":11,"name":"진정 토너","groupBuyPrice":15200,"rewardRate":12.0,"unitReward":1824,"options":[]}],
                 "conditions":{"rewardRateMin":12.0,"rewardRateMax":15.5,"fixedFeeAmount":300000}}
                """);
        assertThat(c.schemaVersion()).isEqualTo(3);
        assertThat(c.items().get(0).unitRewardMin()).isEqualTo(3472);
        assertThat(c.items().get(0).unitRewardMax()).isEqualTo(7502);
        assertThat(c.items().get(1).unitRewardMin()).isEqualTo(1824);
        assertThat(c.conditions().unitRewardMin()).isEqualTo(1824);
        assertThat(c.conditions().unitRewardMax()).isEqualTo(7502);
        assertThat(c.items().get(0).rewardRate()).isEqualByComparingTo("15.5");
        assertThat(ProposalSnapshotFactory.toJson(c.withoutTitle())).doesNotContain("rewardRate");
    }

    @Test
    @DisplayName("응답에 싣는 모양에는 브랜드가 적은 제목이 없다")
    void withoutTitle() {
        ProposalSnapshotContent c = ProposalSnapshotFactory.read(v1("{\"type\":\"DAYS\",\"days\":7}", "[]", "NONE")).withoutTitle();
        assertThat(ProposalSnapshotFactory.toJson(c)).doesNotContain("겨울 메모").contains("수분 크림 60ml 외 1종 공구 제안");
    }
}
