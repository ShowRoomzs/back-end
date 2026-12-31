package showroomz.global.scheduler;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 스케줄러를 돌릴 앱 하나를 정한다. 무중단 배포 동안 앱 두 개가 겹쳐도 DB 잠금을 쥔 쪽만 배치를 돌린다(66 매뉴얼 3-1).
 * 잠금은 커넥션에 묶여 있어 앱이 내려가거나 죽으면 DB 가 풀고, 남은 앱이 다음 회차에 이어받는다.
 *
 * <p>{@code app.scheduling.enabled=false} 면 배치를 하나도 돌리지 않는다 — 리허설 · 이전 당일에 쓴다.
 * {@code app.scheduling.leader-lock-enabled=false} 면 잠금 없이 항상 돌린다 — H2 통합 테스트(GET_LOCK 없음).
 */
@Slf4j
@Component
public class SchedulerLeadership {

    private static final String LOCK = "showroomz:scheduler";

    private final DataSource dataSource;
    private final boolean enabled;
    private final boolean lockEnabled;
    private Connection connection;

    public SchedulerLeadership(DataSource dataSource,
                               @Value("${app.scheduling.enabled:true}") boolean enabled,
                               @Value("${app.scheduling.leader-lock-enabled:true}") boolean lockEnabled) {
        this.dataSource = dataSource;
        this.enabled = enabled;
        this.lockEnabled = lockEnabled;
    }

    public synchronized boolean isLeader() {
        if (!enabled || !lockEnabled) {
            return enabled;
        }
        try {
            if (connection != null) {
                if (query(connection, "SELECT IS_USED_LOCK('" + LOCK + "') = CONNECTION_ID()")) {
                    return true;
                }
                release();
            }
            return acquire();
        } catch (SQLException e) {
            log.warn("스케줄러 잠금 확인 실패 — 이번 회차는 건너뜁니다: {}", e.getMessage());
            release();
            return false;
        }
    }

    private boolean acquire() throws SQLException {
        Connection candidate = dataSource.getConnection();
        try {
            if (query(candidate, "SELECT GET_LOCK('" + LOCK + "', 0)")) {
                connection = candidate;
                keepShortIdle(candidate);
                log.info("스케줄러 잠금 획득 — 이 앱이 배치를 돌립니다");
                return true;
            }
            return false;
        } finally {
            if (connection != candidate) {
                candidate.close();
            }
        }
    }

    /** 서버가 갑자기 죽으면 DB 는 끊긴 연결을 기본 8시간 살려 둔다 — 그동안 새 서버가 잠금을 못 잡으므로 15분으로 줄인다. */
    private static void keepShortIdle(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION wait_timeout = 900");
        }
    }

    @PreDestroy
    synchronized void release() {
        if (connection == null) {
            return;
        }
        try (Connection held = connection) {
            query(held, "SELECT RELEASE_LOCK('" + LOCK + "')");
            log.info("스케줄러 잠금 반납");
        } catch (SQLException e) {
            log.warn("스케줄러 잠금 반납 실패 — 커넥션이 끊기면 DB 가 풉니다: {}", e.getMessage());
        } finally {
            connection = null;
        }
    }

    private static boolean query(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery(sql)) {
            return rs.next() && rs.getInt(1) == 1;
        }
    }
}
