package showroomz.domain.member.creator.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import showroomz.api.common.settlement.SettlementTestSupport;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.settlement.entity.Settlement;
import showroomz.domain.settlement.type.SettlementStatus;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 인플루언서 정산 정보 파기(2026-11-29 수정 요청 4) — 탈퇴 + 5년이 지나면 주민등록번호 · 정산 계좌 · 통장 사본을 회원 행 · 계좌 변경 기록 ·
 * 지급 행 스냅샷 · 변경 요청 행에서 지운다. 5년 전 · 활동 중인 회원은 건드리지 않는다.
 */
@DisplayName("인플루언서 정산 정보 파기 — 탈퇴 + 5년")
class CreatorSettlementDataPurgeIntegrationTest extends SettlementTestSupport {

    @Autowired private CreatorSettlementDataPurgeService purgeService;
    @Autowired private CreatorRepository creators;

    @Test
    @DisplayName("탈퇴 5년 전에는 대상이 아니고 · 지나면 주민번호 · 계좌 · 통장 사본 · 계좌 이력 · 지급 스냅샷을 지운다 · 한 번만")
    void purgesAfterFiveYears() {
        registerCreatorResidentNumber();
        registerCreatorAccount();
        Settlement settlement = seedSettlement("가을 크림 공구", 1_000_000, SettlementStatus.PAID);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime withdrawnAt = now.minusYears(5).plusDays(1);
        jdbc.update("UPDATE creator SET status = 'WITHDRAWN', withdrawn_at = ?, bankbook_image_url = ?, bankbook_file_name = ? "
                + "WHERE creator_id = ?", withdrawnAt, "https://cdn.showroomz.test/bankbook.jpg", "통장사본.jpg", creator.getId());
        jdbc.update("INSERT INTO creator_settlement_account_history (creator_id, previous_bank_name, previous_last4, "
                + "previous_account_enc, bank_name, last4, account_enc, changed_by_type, changed_at) "
                + "VALUES (?, '국민은행', '9012', 'enc-prev', '신한은행', '4567', 'enc-new', 'CREATOR', ?)", creator.getId(), now);
        jdbc.update("UPDATE settlement_payout SET account_number_enc = 'enc-snap', account_holder = '김지민' "
                + "WHERE settlement_id = ? AND payee = 'CREATOR'", settlement.getId());

        assertThat(purgeService.findIdsToPurge(now, 100)).doesNotContain(creator.getId());
        assertThat(purgeService.purge(creator.getId(), now)).isFalse();

        LocalDateTime later = now.plusDays(2);
        assertThat(purgeService.findIdsToPurge(later, 100)).contains(creator.getId());
        assertThat(purgeService.purge(creator.getId(), later)).isTrue();
        assertThat(purgeService.purge(creator.getId(), later)).isFalse();
        assertThat(purgeService.findIdsToPurge(later, 100)).doesNotContain(creator.getId());

        Creator purged = creators.findById(creator.getId()).orElseThrow();
        assertThat(purged.getResidentRegistrationNumberEnc()).isNull();
        assertThat(purged.getResidentRegistrationNumberMasked()).isNull();
        assertThat(purged.getAccountNumber()).isNull();
        assertThat(purged.getBankbookImageUrl()).isNull();
        assertThat(purged.getBankbookFileName()).isNull();
        assertThat(purged.getSettlementDataPurgedAt()).isEqualTo(later);

        Map<String, Object> history = jdbc.queryForMap("SELECT previous_account_enc, account_enc, last4, previous_last4, bank_name "
                + "FROM creator_settlement_account_history WHERE creator_id = ?", creator.getId());
        assertThat(history.get("previous_account_enc")).isNull();
        assertThat(history.get("account_enc")).isEqualTo("");
        assertThat(history.get("last4")).isNull();
        assertThat(history.get("bank_name")).isEqualTo("신한은행");
        assertThat(jdbc.queryForList("SELECT account_number_enc FROM settlement_payout WHERE settlement_id = ? AND payee = 'CREATOR'",
                String.class, settlement.getId())).allSatisfy(value -> assertThat(value).isNull());
    }

    @Test
    @DisplayName("활동 중인 인플루언서는 기간과 무관하게 대상이 아니다")
    void activeCreatorUntouched() {
        registerCreatorResidentNumber();
        LocalDateTime farFuture = LocalDateTime.now().plusYears(10);
        assertThat(purgeService.findIdsToPurge(farFuture, 100)).doesNotContain(creator.getId());
        assertThat(purgeService.purge(creator.getId(), farFuture)).isFalse();
        assertThat(creators.findById(creator.getId()).orElseThrow().getResidentRegistrationNumberEnc()).isNotNull();
    }
}
