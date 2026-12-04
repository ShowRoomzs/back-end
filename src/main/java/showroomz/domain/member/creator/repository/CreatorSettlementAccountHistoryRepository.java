package showroomz.domain.member.creator.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import showroomz.domain.member.creator.entity.CreatorSettlementAccountHistory;

import java.util.Optional;

public interface CreatorSettlementAccountHistoryRepository extends JpaRepository<CreatorSettlementAccountHistory, Long> {

    Optional<CreatorSettlementAccountHistory> findFirstByCreatorIdOrderByChangedAtDescIdDesc(Long creatorId);

    /** 정산 정보 보존 기간 경과 파기(탈퇴 + 5년) — 계좌 암호문 · 뒤 4자리를 지운다. 은행명 · 변경 시각은 남긴다(account_enc 는 NOT NULL 이라 빈 값). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE CreatorSettlementAccountHistory h SET h.accountEnc = '', h.previousAccountEnc = NULL, h.last4 = NULL, "
            + "h.previousLast4 = NULL WHERE h.creatorId = :creatorId")
    int purgeAccounts(@Param("creatorId") Long creatorId);
}
