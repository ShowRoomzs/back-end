package showroomz.domain.settlement.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import showroomz.domain.settlement.type.SettlementPayee;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.function.Supplier;

/**
 * 같은 수취자의 지급 전송을 앱 여러 대 사이에서도 한 번에 하나로 — MySQL {@code GET_LOCK}(66 매뉴얼 3-2).
 * 무중단 배포 동안 새 앱의 어드민 지급 보류와 옛 앱의 지급 배치가 겹쳐도 PG 금액과 우리 기록이 어긋나지 않게 한다.
 * 마이그레이션이 필요 없고, 서버가 죽으면 커넥션이 끊겨 DB 가 잠금을 푼다.
 *
 * <p>{@code settlement.payout.db-lock-enabled=false} 면 잠그지 않는다 — H2 통합 테스트(GET_LOCK 없음).
 * 같은 JVM 안의 직렬화는 {@link SettlementPayoutGroupService} 의 줄무늬 잠금이 그대로 맡는다.
 */
@Component
public class PayoutPayeeDbLock {

    private final DataSource dataSource;
    private final boolean enabled;

    public PayoutPayeeDbLock(DataSource dataSource,
                             @Value("${settlement.payout.db-lock-enabled:true}") boolean enabled) {
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    public <T> T call(SettlementPayee payee, Long payeeRefId, long waitSeconds, Supplier<T> body, Supplier<T> onBusy) {
        if (!enabled) {
            return body.get();
        }
        String name = "payout:" + payee.name() + ":" + payeeRefId;
        try (Connection connection = dataSource.getConnection()) {
            if (!query(connection, "SELECT GET_LOCK(?, " + waitSeconds + ")", name)) {
                return onBusy.get();
            }
            try {
                return body.get();
            } finally {
                query(connection, "SELECT RELEASE_LOCK(?)", name);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("지급 수취자 잠금 실패 - " + name, e);
        }
    }

    private boolean query(Connection connection, String sql, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }
}
