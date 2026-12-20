package showroomz.domain.history.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.history.repository.LoginHistoryRepository;

import java.time.LocalDateTime;

/**
 * 로그인 기록 보관 기간 정리(12-03new 수정요청 I-1) — 처리방침 「로그인 기록(일시 · 성공 · 실패 · IP · user agent · 국가 · 도시) 3개월」.
 * 로그인 시각 + 3개월이 지난 행을 지운다. 어드민 회원 상세 「최근 기기」는 가장 최근 이력만 읽으므로 3개월 넘게 접속하지 않은 회원은
 * 기기가 「—」로 보인다(최근 로그인 시각은 {@code users.last_login_at} 이라 남는다).
 */
@Service
@RequiredArgsConstructor
public class LoginHistoryRetentionService {

    /** 보관 기간 — 로그인 시각 + 3개월. */
    public static final int RETENTION_MONTHS = 3;

    private final LoginHistoryRepository loginHistoryRepository;

    @Transactional
    public int purge(LocalDateTime now) {
        return loginHistoryRepository.deleteOlderThan(now.minusMonths(RETENTION_MONTHS));
    }
}
