package showroomz.domain.post.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.post.type.PostHandledResult;
import showroomz.domain.post.type.PostMonitoringSort;
import showroomz.domain.post.type.PostMonitoringStatus;
import showroomz.domain.post.type.PostMonitoringTab;
import showroomz.domain.post.type.PostStatus;
import showroomz.domain.post.type.PostType;
import showroomz.domain.post.vo.PostMonitoringCounts;
import showroomz.domain.post.vo.PostMonitoringNeighbors;
import showroomz.domain.post.vo.PostMonitoringRow;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 어드민 게시물 모니터링 목록 · 탭 건수 (§54-2 · 54 설계 4-1 · 4-2 · 68 계획 AJ-38 · 39).
 *
 * <p><b>네이티브 SQL인 이유</b> — 탭과 정렬이 <b>파생 상태</b>(대기 신고 수 · 열린 조치 기한 · 심사 대기 시각)에 걸린다.
 * 셋 다 자식 테이블 집계라 JPQL로 쓰면 ORDER BY 안에 상관 서브쿼리가 들어가고, 그 지원 범위가 Hibernate 버전에 달려 있다.
 * 파생 테이블로 한 번 감싸 계산 열을 만들고 바깥에서 그 열로 거르고 정렬한다 — MySQL과 테스트 H2(MySQL 모드)가 같은 문장을 받는다.
 *
 * <p>SQL에 사용자 입력을 이어 붙이지 않는다. 바뀌는 조각은 enum으로 고른 고정 문자열뿐이고 값은 전부 바인딩이다.
 *
 * <p>대상은 일반 게시물(작성중 제외 — 노출된 적이 없다)과, <b>한 번이라도 소비자에게 보인</b> 공구 게시물이다. 작성 중 · 오픈 승인 대기 ·
 * 반려 · 오픈 전 공구 게시물은 {@code published_at}이 비어 있어 빠진다.
 */
@Repository
@RequiredArgsConstructor
public class PostMonitoringQueryRepository {

    /** 게시물별 집계 열 — 바깥 쿼리가 이 이름으로 거르고 정렬한다. 끝의 조건 자리에 필터를 덧붙인다 */
    private static final String BASE_SELECT = """
            SELECT p.post_id      AS post_id,
                   p.post_type    AS post_type,
                   p.status       AS status,
                   p.published_at AS published_at,
                   p.deleted_at   AS deleted_at,
                   g.status       AS group_buy_status,
                   CASE WHEN gp.hidden_at IS NOT NULL
                             AND (gp.unhidden_at IS NULL OR gp.unhidden_at < gp.hidden_at) THEN 1 ELSE 0 END AS hidden,
                   (SELECT COUNT(*) FROM post_report r WHERE r.post_id = p.post_id) AS report_total,
                   (SELECT COUNT(*) FROM post_appeal a WHERE a.post_id = p.post_id) AS appeal_total,
                   (SELECT MAX(r.handled_at) FROM post_report r
                     WHERE r.post_id = p.post_id AND r.status = 'DISMISSED') AS reports_closed_at,
                   CASE WHEN p.post_type = 'GROUP_BUY' THEN gp.hidden_at
                        ELSE (SELECT MAX(s.suspended_at) FROM post_suspension s WHERE s.post_id = p.post_id)
                         END AS last_suspended_at,
                   CASE WHEN p.post_type = 'GROUP_BUY' THEN gp.unhidden_at
                        ELSE (SELECT MAX(s.resolved_at) FROM post_suspension s
                               WHERE s.post_id = p.post_id AND s.resolution IN ('CANCELED_BY_ADMIN', 'REPUBLISHED'))
                         END AS restored_at,
                   (SELECT COUNT(*) FROM post_report r
                     WHERE r.post_id = p.post_id AND r.status = 'PENDING') AS pending_cnt,
                   (SELECT COUNT(*) FROM post_report r
                     WHERE r.post_id = p.post_id AND r.status IN ('PENDING', 'ACCEPTED')) AS report_cnt,
                   (SELECT MIN(r.reported_at) FROM post_report r
                     WHERE r.post_id = p.post_id AND r.status = 'PENDING') AS first_pending_at,
                   (SELECT MAX(s.appeal_deadline) FROM post_suspension s
                     WHERE s.post_id = p.post_id AND s.resolution IS NULL) AS open_deadline,
                   (SELECT MAX(a.submitted_at) FROM post_appeal a
                     WHERE a.post_id = p.post_id AND a.status = 'PENDING') AS appeal_submitted_at
              FROM post p
              JOIN creator c ON c.creator_id = p.creator_id
              JOIN users u ON u.user_id = c.user_id
              LEFT JOIN group_buy_post gp ON gp.post_id = p.post_id
              LEFT JOIN group_buy g ON g.group_buy_id = gp.group_buy_id
              LEFT JOIN contract ct ON ct.contract_id = g.contract_id
              LEFT JOIN market m ON m.market_id = g.market_id
             WHERE (p.post_type = 'GENERAL' OR (gp.post_id IS NOT NULL AND p.published_at IS NOT NULL))
            """;

    /** 작성중 일반 게시물을 뺀다 — 공구 게시물의 DRAFT는 「보였다가 내려간」 투영이라 남긴다 */
    private static final String EXCLUDE_DRAFT = " AND (p.post_type = 'GROUP_BUY' OR p.status <> 'DRAFT')";

    /** 처리한 적 없음 — {@code GREATEST}에 NULL이 섞이면 결과가 NULL이라 이 값으로 채운다 */
    private static final String NEVER = "TIMESTAMP '1970-01-02 00:00:00'";

    /** 파생 상태 — {@link PostMonitoringStatus#of} · {@link PostMonitoringStatus#ofGroupBuy}와 같은 식이다. {@code CONCAT}은 H2 ENUM 열을 문자열로 바꾼다 */
    private static final String STATUSED = """
            SELECT t.*,
                   CASE WHEN t.status = 'PRIVATE' THEN 'PRIVATE'
                        WHEN t.post_type = 'GROUP_BUY' THEN
                             CASE WHEN t.pending_cnt > 0 THEN 'REPORTED'
                                  WHEN t.group_buy_status IN (%s) THEN 'ENDED'
                                  WHEN t.hidden = 1 THEN 'SUSPENDED'
                                  ELSE 'PUBLISHED' END
                        WHEN t.status = 'PUBLISHED' AND t.pending_cnt > 0 THEN 'REPORTED'
                        WHEN t.status = 'DELETED' THEN 'CLOSED'
                        ELSE CONCAT(t.status, '') END AS mstatus,
                   GREATEST(COALESCE(t.reports_closed_at, NEVER), COALESCE(t.last_suspended_at, NEVER),
                            COALESCE(t.restored_at, NEVER), COALESCE(t.deleted_at, NEVER)) AS handled_at
              FROM (BASE) t
            """.formatted(GroupBuyStatus.TERMINAL.stream().map(status -> "'" + status.name() + "'").sorted()
            .collect(Collectors.joining(", "))).replace("NEVER", NEVER);

    /** 조치 필요 우선 순위 — 0: 심사 중 · 신고 접수 / 1: 노출 중지 / 2: 게시중 / 3: 종료 · 비공개 · 영구 삭제 */
    private static final String RANKED = """
            SELECT v.*,
                   CASE WHEN v.mstatus IN ('UNDER_REVIEW', 'REPORTED') THEN 0
                        WHEN v.mstatus = 'SUSPENDED' THEN 1
                        WHEN v.mstatus = 'PUBLISHED' THEN 2
                        ELSE 3 END AS rnk,
                   COALESCE(v.appeal_submitted_at, v.first_pending_at) AS waiting_since
              FROM (%s) v
            """.formatted(STATUSED);

    /** 처리한 게시물 — 신고나 이의가 있었고, 지금은 처리할 것이 없고, 처리한 기록이 있다 */
    private static final String HANDLED = "x.report_total + x.appeal_total > 0 AND x.rnk <> 0 AND x.handled_at > " + NEVER;

    private final NamedParameterJdbcTemplate jdbc;

    /** @param postType 종류(일반 · 공구) — null 이면 둘 다 */
    public Page<PostMonitoringRow> findPage(PostMonitoringTab tab, PostType postType, PostMonitoringSort sort,
                                            String keyword, Long creatorId, Pageable pageable) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String ranked = ranked(EXCLUDE_DRAFT + filters(postType, keyword, creatorId, params));
        String where = tabCondition(tab == null ? PostMonitoringTab.ALL : tab);

        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM (" + ranked + ") x WHERE " + where, params, Long.class);
        if (total == null || total == 0) {
            return Page.empty(pageable);
        }

        params.addValue("limit", pageable.getPageSize());
        params.addValue("offset", pageable.getOffset());
        String sql = "SELECT * FROM (" + ranked + ") x WHERE " + where
                + " ORDER BY " + orderBy(tab, sort)
                + " LIMIT :limit OFFSET :offset";
        List<PostMonitoringRow> rows = jdbc.query(sql, params, PostMonitoringQueryRepository::toRow);
        return new PageImpl<>(rows, pageable, total);
    }

    /** 탭 건수 — 탭 하나씩 부르면 요청이 다섯 배고 탭을 옮길 때마다 숫자가 흔들린다. 검색어와 무관한 전체 기준이다 */
    public PostMonitoringCounts countByTab() {
        String sql = "SELECT COUNT(*) AS all_cnt, "
                + Stream.of(PostMonitoringTab.REPORTED, PostMonitoringTab.SUSPENDED, PostMonitoringTab.UNDER_REVIEW,
                                PostMonitoringTab.CLOSED, PostMonitoringTab.PUBLISHED, PostMonitoringTab.ENDED,
                                PostMonitoringTab.PRIVATE, PostMonitoringTab.HANDLED)
                        .map(tab -> "COALESCE(SUM(CASE WHEN " + tabCondition(tab) + " THEN 1 ELSE 0 END), 0) AS "
                                + tab.name().toLowerCase() + "_cnt")
                        .collect(Collectors.joining(", "))
                + " FROM (" + ranked(EXCLUDE_DRAFT) + ") x";
        PostMonitoringCounts counts = jdbc.queryForObject(sql, new MapSqlParameterSource(),
                (rs, rowNum) -> new PostMonitoringCounts(rs.getLong("all_cnt"), rs.getLong("reported_cnt"),
                        rs.getLong("suspended_cnt"), rs.getLong("under_review_cnt"), rs.getLong("closed_cnt"),
                        rs.getLong("published_cnt"), rs.getLong("ended_cnt"), rs.getLong("private_cnt"),
                        rs.getLong("handled_cnt")));
        return counts == null ? PostMonitoringCounts.EMPTY : counts;
    }

    /**
     * 조치 필요(신고 접수 + 이의 신청 심사 중 = {@link PostMonitoringCounts#actionRequired()}) 전부, 오래 기다린 순 — 어드민 홈 「신고 게시물
     * 검토」. 「조치 필요 우선」 정렬의 순위 0과 같은 식이라 목록 맨 위와 같은 게시물이다.
     */
    public List<PostMonitoringRow> findActionRequired() {
        String sql = "SELECT * FROM (" + ranked(EXCLUDE_DRAFT)
                + ") x WHERE x.rnk = 0 ORDER BY x.waiting_since, x.post_id";
        return jdbc.query(sql, new MapSqlParameterSource(), PostMonitoringQueryRepository::toRow);
    }

    /**
     * 상세의 이전 · 다음(55 계획서 A7) — 목록은 탭 · 정렬 · 검색어마다 순서가 달라 id 순으로 셀 수 없다.
     * {@link #findPage}와 같은 순위 · 탭 조건 · 정렬로 줄을 세우고 {@code LAG} · {@code LEAD}로 앞뒤 id를 읽는다 —
     * 정렬 끝에 {@code post_id}가 있어 순서가 하나로 정해진다. 그 목록에 없는 게시물(탭 밖 · 작성중)이면 {@link PostMonitoringNeighbors#NONE}.
     * 창 함수는 MySQL 8 · H2가 같은 문장을 받는다.
     */
    public PostMonitoringNeighbors findNeighbors(Long postId, PostMonitoringTab tab, PostType postType,
                                                 PostMonitoringSort sort, String keyword, Long creatorId) {
        MapSqlParameterSource params = new MapSqlParameterSource("postId", postId);
        String ranked = ranked(EXCLUDE_DRAFT + filters(postType, keyword, creatorId, params));
        String where = tabCondition(tab == null ? PostMonitoringTab.ALL : tab);
        String order = orderBy(tab, sort);
        String sql = "SELECT n.prev_id, n.next_id FROM ("
                + "SELECT x.post_id, LAG(x.post_id) OVER (ORDER BY " + order + ") AS prev_id,"
                + " LEAD(x.post_id) OVER (ORDER BY " + order + ") AS next_id"
                + " FROM (" + ranked + ") x WHERE " + where
                + ") n WHERE n.post_id = :postId";
        List<PostMonitoringNeighbors> rows = jdbc.query(sql, params, (rs, rowNum) -> new PostMonitoringNeighbors(
                rs.getObject("prev_id", Long.class), rs.getObject("next_id", Long.class)));
        return rows.isEmpty() ? PostMonitoringNeighbors.NONE : rows.get(0);
    }

    /**
     * 상세 한 건의 집계 — 목록과 같은 정의를 써야 상세의 상태 배지가 목록과 어긋나지 않는다.
     * 작성중 일반 게시물도 돌려준다(상세는 직접 열면 보인다). 한 번도 보인 적 없는 공구 게시물이면 null.
     */
    public PostMonitoringRow findRow(Long postId) {
        MapSqlParameterSource params = new MapSqlParameterSource("postId", postId);
        String sql = ranked(" AND p.post_id = :postId");
        List<PostMonitoringRow> rows = jdbc.query(sql, params, PostMonitoringQueryRepository::toRow);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // ------------------------------------------------------------------ 내부

    private static String ranked(String conditions) {
        return RANKED.replace("BASE", BASE_SELECT + conditions);
    }

    /** 쇼룸명(없으면 닉네임 — 화면 표기와 같은 대체 규칙) · 공구명 · 공구 게시물 제목 · 브랜드명 · 본문 OR 검색 */
    private static String filters(PostType postType, String keyword, Long creatorId, MapSqlParameterSource params) {
        StringBuilder sql = new StringBuilder();
        if (postType != null) {
            sql.append(" AND p.post_type = :postType");
            params.addValue("postType", postType.name());
        }
        if (creatorId != null) {
            sql.append(" AND p.creator_id = :creatorId");
            params.addValue("creatorId", creatorId);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (c.showroom_name LIKE :kw OR (c.showroom_name IS NULL AND u.nickname LIKE :kw)")
                    .append(" OR p.content LIKE :kw OR gp.title LIKE :kw OR ct.title LIKE :kw OR m.market_name LIKE :kw)");
            params.addValue("kw", "%" + escapeLike(keyword.trim()) + "%");
        }
        return sql.toString();
    }

    private static String tabCondition(PostMonitoringTab tab) {
        return switch (tab) {
            case ALL -> "1 = 1";
            case REPORTED, SUSPENDED, UNDER_REVIEW, CLOSED, PUBLISHED, ENDED, PRIVATE ->
                    "x.mstatus = '" + tab.name() + "'"; // 탭 이름 = 상태 이름
            case TODO -> "x.rnk = 0";
            case HANDLED -> HANDLED;
        };
    }

    /**
     * 순위 안의 2차 키는 순위마다 다르다 — 해당하지 않는 순위에서는 NULL이 되어 영향이 없다.
     * 각 순위의 키는 그 순위 행에서 항상 값이 있다(심사 중 = 접수 시각 · 신고 접수 = 최초 대기 신고 · 중지 = 기한 · …).
     */
    private static String orderBy(PostMonitoringTab tab, PostMonitoringSort sort) {
        if (tab == PostMonitoringTab.HANDLED && (sort == null || sort == PostMonitoringSort.ACTION_FIRST)) {
            return "x.handled_at DESC, x.post_id DESC"; // 최근 처리한 순(AJ-39)
        }
        return switch (sort == null ? PostMonitoringSort.ACTION_FIRST : sort) {
            case ACTION_FIRST -> "x.rnk ASC,"
                    + " CASE WHEN x.rnk = 0 THEN x.waiting_since END ASC,"
                    + " CASE WHEN x.rnk = 1 THEN x.open_deadline END ASC,"
                    + " CASE WHEN x.rnk = 2 THEN x.published_at END DESC,"
                    + " CASE WHEN x.rnk = 3 THEN COALESCE(x.deleted_at, x.published_at) END DESC,"
                    + " x.post_id DESC";
            case LATEST -> "x.published_at DESC, x.post_id DESC";
            case MOST_REPORTED -> "x.report_cnt DESC, x.published_at DESC, x.post_id DESC";
        };
    }

    /** MySQL · H2 모두 기본 이스케이프 문자가 역슬래시다 */
    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static PostMonitoringRow toRow(ResultSet rs, int rowNum) throws SQLException {
        return new PostMonitoringRow(
                rs.getLong("post_id"),
                PostType.valueOf(rs.getString("post_type")),
                PostStatus.valueOf(rs.getString("status")),
                PostMonitoringStatus.valueOf(rs.getString("mstatus")),
                rs.getLong("pending_cnt"),
                rs.getLong("report_cnt"),
                rs.getObject("first_pending_at", LocalDateTime.class),
                rs.getObject("open_deadline", LocalDateTime.class),
                rs.getObject("appeal_submitted_at", LocalDateTime.class),
                handled(rs));
    }

    /** 마지막 처리 — 시각이 가장 늦은 것. 같은 시각이면 {@link PostHandledResult} 선언 순서가 이긴다 */
    private static PostMonitoringRow.Handled handled(ResultSet rs) throws SQLException {
        if (rs.getInt("rnk") == 0 || rs.getLong("report_total") + rs.getLong("appeal_total") == 0) {
            return null;
        }
        PostMonitoringRow.Handled last = null;
        for (PostHandledResult result : PostHandledResult.values()) {
            LocalDateTime at = rs.getObject(switch (result) {
                case DELETED -> "deleted_at";
                case RESTORED -> "restored_at";
                case SUSPENDED -> "last_suspended_at";
                case REPORTS_CLOSED -> "reports_closed_at";
            }, LocalDateTime.class);
            if (at != null && (last == null || at.isAfter(last.at()))) {
                last = new PostMonitoringRow.Handled(result, at);
            }
        }
        return last;
    }
}
