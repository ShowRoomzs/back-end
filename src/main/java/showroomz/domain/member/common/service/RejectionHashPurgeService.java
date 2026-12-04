package showroomz.domain.member.common.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;

import java.time.LocalDateTime;

/**
 * 입점 반려 해시 삭제(12-03 수정요청 A-3) — 반려일 + 1년이 지나면 이전 반려 비교(A-1)에 쓰던 해시를 지운다.
 * 인플루언서는 신청의 연락처 해시, 브랜드는 신청 · 계정의 사업자등록번호 해시다. 반려 사유 · 처리일은 개인정보가 아니라 남긴다.
 * 처리방침의 「반려 후 1년 보관」과 같은 기간이다.
 */
@Service
@RequiredArgsConstructor
public class RejectionHashPurgeService {

    /** 보관 기간 — 반려일 + 1년. */
    public static final int RETENTION_YEARS = 1;

    private final CreatorApplicationRepository creatorApplicationRepository;
    private final SellerApplicationRepository sellerApplicationRepository;
    private final SellerRepository sellerRepository;

    public record Result(int creatorApplications, int sellerApplications, int sellers) {
        public int total() {
            return creatorApplications + sellerApplications + sellers;
        }
    }

    @Transactional
    public Result purge(LocalDateTime now) {
        LocalDateTime cutoff = now.minusYears(RETENTION_YEARS);
        return new Result(
                creatorApplicationRepository.clearRejectionHashesBefore(cutoff),
                sellerApplicationRepository.clearRejectionHashesBefore(cutoff),
                sellerRepository.clearRejectionHashesBefore(cutoff));
    }
}
