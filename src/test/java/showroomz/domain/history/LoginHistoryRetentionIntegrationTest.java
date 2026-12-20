package showroomz.domain.history;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import showroomz.domain.history.service.LoginHistoryRetentionService;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 로그인 기록 3개월 삭제(12-03new 수정요청 I-1) — 처리방침 「로그인 기록 3개월」. */
@DisplayName("로그인 기록 보관 기간 — 로그인 시각 + 3개월이 지난 행만 지운다")
class LoginHistoryRetentionIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private LoginHistoryRetentionService retentionService;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("3개월 + 1분 전 행은 지우고 3개월 - 1분 전 · 오늘 행은 남긴다")
    void purgesOnlyRowsOlderThanThreeMonths() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 16, 4, 50);
        insert("old-ip", now.minusMonths(3).minusMinutes(1));
        insert("edge-ip", now.minusMonths(3).plusMinutes(1));
        insert("today-ip", now.minusHours(1));

        int deleted = retentionService.purge(now);

        assertThat(deleted).isEqualTo(1);
        List<String> remaining = jdbc.queryForList("SELECT client_ip FROM login_history ORDER BY client_ip", String.class);
        assertThat(remaining).containsExactly("edge-ip", "today-ip");
    }

    private void insert(String ip, LocalDateTime loginAt) {
        jdbc.update("INSERT INTO login_history (client_ip, user_agent, status, login_at) VALUES (?, 'UA', 'SUCCESS', ?)",
                ip, loginAt);
    }
}
