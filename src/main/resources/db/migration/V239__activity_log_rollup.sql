-- 활동 로그 1년 보관 · 집계값 보존(12-03new 수정요청 I-3 · I-5 · 개인정보 처리방침 「방문자 식별값 · 노출 · 방문 · 상품 조회 기록 1년」).
--
-- 원본 로그(post_impression · SHOWROOM_VISIT · product_detail_view)는 수집일 + 1년이 지나면 지운다(ActivityLogRetentionScheduler).
-- 지우기 전에 1년 넘은 기간을 읽는 화면의 숫자를 아래 테이블에 옮긴다. 회원 ID · 방문자 식별값은 넣지 않는다.
--   · 공구 성과 — 공구 기간이 끝나면 방문 · 상품 조회 · 게시물 노출 숫자를 확정값으로 저장(group_buy_traffic_snapshot · group_buy_product_view_snapshot)
--   · 게시물 — 일자별 노출 · 조회자 · 귀속 방문 · 연령/성별 조회자(post_daily_metric · post_daily_viewer_segment)
--   · 쇼룸 통계는 가장 긴 기간이 「최근 1년」이라 집계가 필요 없다.

CREATE TABLE group_buy_traffic_snapshot
(
    group_buy_id               BIGINT      NOT NULL PRIMARY KEY COMMENT '공구 id',
    window_from                DATETIME(6) NOT NULL COMMENT '집계 기간 시작 — 공구 시작',
    window_to                  DATETIME(6) NOT NULL COMMENT '집계 기간 끝 — 실제 종결 시각(없으면 종료 예정 시각)',
    visitor_count              BIGINT      NOT NULL COMMENT '쇼룸 방문(명)',
    visit_count                BIGINT      NOT NULL COMMENT '쇼룸 방문(회)',
    visitor_follower_count     BIGINT      NOT NULL COMMENT '방문자 중 첫 방문 시각 팔로워(명)',
    internal_visitor_count     BIGINT      NOT NULL COMMENT '첫 방문 유입 — 쇼룸 내부 탐색(명)',
    profile_link_visitor_count BIGINT      NOT NULL COMMENT '첫 방문 유입 — 프로필 쇼룸 링크(명)',
    post_link_visitor_count    BIGINT      NOT NULL COMMENT '첫 방문 유입 — 공구 게시물 링크(명)',
    product_link_visitor_count BIGINT      NOT NULL COMMENT '첫 방문 유입 — 상품 상세 직접 링크(명)',
    product_view_count         BIGINT      NOT NULL COMMENT '상품 상세 조회(회)',
    product_viewer_count       BIGINT      NOT NULL COMMENT '상품 상세 고유 조회자(명) — 상품 간 중복 제거',
    post_id                    BIGINT      NULL COMMENT '연결 게시물 id — 없으면 게시물 숫자도 null',
    post_impression_count      BIGINT      NULL COMMENT '게시물 노출(회)',
    post_viewer_count          BIGINT      NULL COMMENT '게시물 고유 조회자(명)',
    post_follower_viewer_count BIGINT      NULL COMMENT '게시물 조회자 중 첫 조회 시각 팔로워(명)',
    post_product_view_count    BIGINT      NULL COMMENT '게시물 → 상품 상세 이동(회) · 라스트 터치 귀속',
    captured_at                DATETIME(6) NOT NULL COMMENT '저장 시각'
) COMMENT '공구 성과 유입 확정값 — 원본 로그 1년 삭제 뒤에도 성과 화면이 읽는다';

CREATE TABLE group_buy_product_view_snapshot
(
    snapshot_id  BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_buy_id BIGINT NOT NULL COMMENT '공구 id',
    product_id   BIGINT NOT NULL COMMENT '상품 id',
    view_count   BIGINT NOT NULL COMMENT '상세 조회(회)',
    viewer_count BIGINT NOT NULL COMMENT '고유 조회자(명)',
    CONSTRAINT uk_group_buy_product_view_snapshot UNIQUE (group_buy_id, product_id)
) COMMENT '공구 상품별 상세 조회 확정값';

CREATE TABLE post_daily_metric
(
    post_daily_metric_id   BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id                BIGINT NOT NULL COMMENT '게시물 id — 게시물 파기 때 함께 지운다',
    metric_date            DATE   NOT NULL COMMENT '집계일',
    impression_count       BIGINT NOT NULL COMMENT '노출(회)',
    viewer_count           BIGINT NOT NULL COMMENT '그날 고유 조회자(명)',
    attributed_visit_count BIGINT NOT NULL COMMENT '이 게시물에 귀속된 쇼룸 방문(회)',
    CONSTRAINT uk_post_daily_metric UNIQUE (post_id, metric_date)
) COMMENT '게시물 일자별 지표 — 원본 로그 1년 삭제 뒤 1년 넘은 구간을 읽는다';

CREATE TABLE post_daily_viewer_segment
(
    segment_id   BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_id      BIGINT      NOT NULL COMMENT '게시물 id',
    metric_date  DATE        NOT NULL COMMENT '집계일',
    segment_type VARCHAR(10) NOT NULL COMMENT 'AGE | GENDER',
    label        VARCHAR(20) NOT NULL COMMENT '구간 라벨 — 18–24세 · 여성 · 미확인 등(연령은 집계일 기준)',
    viewer_count BIGINT      NOT NULL COMMENT '그날 고유 조회자(명)',
    CONSTRAINT uk_post_daily_viewer_segment UNIQUE (post_id, metric_date, segment_type, label)
) COMMENT '게시물 일자별 조회자 연령 · 성별 인원';

CREATE TABLE activity_log_retention_state
(
    state_key  VARCHAR(40) NOT NULL PRIMARY KEY,
    raw_floor  DATETIME(6) NOT NULL COMMENT '이 시각 이전 원본 로그는 지워졌고 집계 테이블에 옮겨졌다',
    updated_at DATETIME(6) NOT NULL
) COMMENT '활동 로그 보관 정리 진행 상태';
