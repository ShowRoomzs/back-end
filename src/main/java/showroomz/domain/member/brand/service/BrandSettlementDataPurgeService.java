package showroomz.domain.member.brand.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.changerequest.repository.ChangeRequestRepository;
import showroomz.domain.member.common.entity.WithdrawnMemberArchive;
import showroomz.domain.member.common.repository.WithdrawnMemberArchiveRepository;
import showroomz.domain.member.common.service.WithdrawnMemberArchiver;
import showroomz.domain.member.common.type.MemberType;
import showroomz.domain.settlement.repository.SettlementPayoutRepository;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.global.service.StoredFileRemover;
import showroomz.global.utils.KstDates;

/**
 * 탈퇴한 브랜드의 사업자 · 정산 정보 파기(AF-1 · 탈퇴 승인일 + 5년) — 분리 보관분 · 지급 행의 계좌 스냅샷 · 변경 요청 값 · 서류 원본(S3).
 * 대상은 보관 행이 정한다: 이 기능 전에 탈퇴한 브랜드도 값 없는 행이 있어(V257) 지급 기록의 계좌가 같은 날 지워진다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BrandSettlementDataPurgeService {

    private final WithdrawnMemberArchiveRepository archiveRepository;
    private final WithdrawnMemberArchiver archiver;
    private final SettlementPayoutRepository payoutRepository;
    private final ChangeRequestRepository changeRequestRepository;
    private final StoredFileRemover fileRemover;

    @Transactional(readOnly = true)
    public List<Long> findIdsToPurge(LocalDateTime now, int limit) {
        return archiveRepository.findMemberIdsToPurge(MemberType.BRAND, KstDates.toKstDate(now), PageRequest.of(0, limit));
    }

    /** @return 파기했으면 true — 보관 행이 없거나 기한 전이면 false */
    @Transactional
    public boolean purge(Long marketId, LocalDateTime now) {
        List<WithdrawnMemberArchive> archives =
                archiveRepository.findByMemberTypeAndMemberIdAndPurgedAtIsNull(MemberType.BRAND, marketId);
        if (archives.isEmpty() || archives.stream().anyMatch(a -> a.getPurgeDueDate().isAfter(KstDates.toKstDate(now)))) {
            return false;
        }
        List<String> files = new ArrayList<>(archiver.purge(MemberType.BRAND, marketId, now));
        files.addAll(changeRequestRepository.findEvidenceUrlsByMarketId(marketId));
        files.addAll(changeRequestRepository.findExtraEvidenceUrlsByMarketId(marketId));
        archiveRepository.flush();
        payoutRepository.purgeBrandAccountSnapshots(marketId);
        changeRequestRepository.purgeBrandSettlementData(marketId);
        changeRequestRepository.purgeBrandItemValues(marketId);
        AfterCommit.run(() -> fileRemover.removeAll(files));
        log.info("브랜드 정산 정보 파기 - marketId: {}", marketId);
        return true;
    }
}
