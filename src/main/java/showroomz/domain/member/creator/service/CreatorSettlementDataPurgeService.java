package showroomz.domain.member.creator.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.creator.repository.CreatorSettlementAccountHistoryRepository;
import showroomz.domain.member.creator.type.CreatorStatus;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.global.config.properties.MemberProperties;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 인플루언서 정산 정보 보존 기간 경과 파기(2026-11-29 수정 요청 4 · 개인정보 처리방침 4장) — 탈퇴 승인 + 5년이 지나면 주민등록번호 ·
 * 정산 계좌 · 통장 사본을 지운다.
 *
 * <p>탈퇴 승인 때 회원 행의 계좌 · 서류는 분리 보관소로 옮겼고(AF-1) 주민등록번호 암호문만 원천세 기록 식별자로 남겼다. 여기서 남은 곳을
 * 모두 비운다: 회원 행 · 분리 보관분 · 정산 계좌 변경 기록 · 지급 행의 계좌 스냅샷 · 변경 요청 · 올린 파일 원본(S3). 기산점은 탈퇴 승인
 * 시각이다 — 활동 중인 회원은 건드리지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreatorSettlementDataPurgeService {

    private final CreatorRepository creatorRepository;
    private final CreatorSettlementAccountHistoryRepository accountHistoryRepository;
    private final SettlementPayoutRepository payoutRepository;
    private final ChangeRequestRepository changeRequestRepository;
    private final MemberProperties properties;
    private final showroomz.domain.member.common.service.WithdrawnMemberArchiver archiver;
    private final showroomz.global.service.StoredFileRemover fileRemover;

    @Transactional(readOnly = true)
    public List<Long> findIdsToPurge(LocalDateTime now, int limit) {
        return creatorRepository.findIdsToPurgeSettlementData(withdrawnBefore(now), PageRequest.of(0, limit));
    }

    /** @return 파기했으면 true — 기간 전 · 이미 파기 · 탈퇴가 아니면 false */
    @Transactional
    public boolean purge(Long creatorId, LocalDateTime now) {
        Creator creator = creatorRepository.findById(creatorId).orElse(null);
        if (creator == null || creator.getStatus() != CreatorStatus.WITHDRAWN || creator.getWithdrawnAt() == null
                || creator.getSettlementDataPurgedAt() != null || creator.getWithdrawnAt().isAfter(withdrawnBefore(now))) {
            return false;
        }
        List<String> files = new java.util.ArrayList<>(archiver.purge(
                showroomz.domain.member.common.type.MemberType.CREATOR, creatorId, now));
        files.add(creator.getBankbookImageUrl());
        files.addAll(changeRequestRepository.findEvidenceUrlsByCreatorId(creatorId));
        creator.purgeSettlementData(now);
        creatorRepository.saveAndFlush(creator);
        // 벌크 UPDATE 는 영속성 컨텍스트를 비운다 — 회원 행 변경을 먼저 플러시했다.
        accountHistoryRepository.purgeAccounts(creatorId);
        payoutRepository.purgeCreatorAccountSnapshots(creatorId);
        changeRequestRepository.purgeCreatorSettlementData(creatorId);
        changeRequestRepository.purgeCreatorItemValues(creatorId);
        showroomz.domain.settlement.service.AfterCommit.run(() -> fileRemover.removeAll(files));
        log.info("인플루언서 정산 정보 파기 - creatorId: {}", creatorId);
        return true;
    }

    private LocalDateTime withdrawnBefore(LocalDateTime now) {
        return now.minusYears(properties.getCreatorSettlementPurge().getRetentionYears());
    }
}
