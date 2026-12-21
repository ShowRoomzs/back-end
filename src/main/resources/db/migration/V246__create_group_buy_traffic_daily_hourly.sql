-- 공구 유입 일별 · 시간대 보존(dev/61_개발전달_1220_수정계획.md 8-2 · 수정요청 AD-A · B).
--
-- 활동 로그 1년 정리는 원본을 지우기 전에 공구 유입을 기간 합계 한 줄(group_buy_traffic_snapshot)로만 남긴다.
-- 성과 보고서의 일별 막대(A) · 시간대 그래프(B)를 1년 뒤에도 만들 수 있게, 확정값을 저장할 때 같은 트랜잭션에서 날짜 · 시간대별로도 남긴다.
-- 날짜 · 시는 KST 다. 하루 고유 인원은 시간대 인원을 더해 낼 수 없어 날짜 표에 따로 둔다.
-- 이미 확정값이 있는 공구는 원본이 남아 있는 동안 정리 배치가 채운다(ActivityLogRetentionService · breakdown_at IS NULL).
-- 원본이 이미 지워진 구간에서 시작한 공구는 채우지 않는다(일부만 남은 숫자를 확정값으로 두지 않는다).

CREATE TABLE group_buy_traffic_daily
(
    traffic_daily_id      BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_buy_id          BIGINT NOT NULL COMMENT '공구 id',
    stat_date             DATE   NOT NULL COMMENT '집계일(KST)',
    visit_count           BIGINT NOT NULL COMMENT '쇼룸 방문(회)',
    visitor_count         BIGINT NOT NULL COMMENT '그날 쇼룸 고유 방문자(명)',
    product_view_count    BIGINT NOT NULL COMMENT '공구 상품 상세 조회(회)',
    product_viewer_count  BIGINT NOT NULL COMMENT '그날 공구 상품 고유 조회자(명)',
    post_impression_count BIGINT NOT NULL COMMENT '대표 게시물 노출(회) — 게시물이 없으면 0',
    post_viewer_count     BIGINT NOT NULL COMMENT '그날 대표 게시물 고유 조회자(명)',
    CONSTRAINT uk_group_buy_traffic_daily UNIQUE (group_buy_id, stat_date)
) COMMENT '공구 유입 일별 확정값 — 원본 로그 1년 삭제 뒤 성과 보고서가 읽는다';

CREATE TABLE group_buy_traffic_hourly
(
    traffic_hourly_id     BIGINT  NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_buy_id          BIGINT  NOT NULL COMMENT '공구 id',
    stat_date             DATE    NOT NULL COMMENT '집계일(KST)',
    stat_hour             TINYINT NOT NULL COMMENT '시(KST 0 ~ 23)',
    visit_count           BIGINT  NOT NULL COMMENT '쇼룸 방문(회)',
    product_view_count    BIGINT  NOT NULL COMMENT '공구 상품 상세 조회(회)',
    post_impression_count BIGINT  NOT NULL COMMENT '대표 게시물 노출(회)',
    CONSTRAINT uk_group_buy_traffic_hourly UNIQUE (group_buy_id, stat_date, stat_hour)
) COMMENT '공구 유입 시간대 확정값 — 원본 로그 1년 삭제 뒤 성과 보고서가 읽는다';

ALTER TABLE group_buy_traffic_snapshot
    ADD COLUMN breakdown_at DATETIME(6) NULL COMMENT '일별 · 시간대 확정값 저장 시각 — NULL 이면 아직 나누지 않음(배포 전 확정값)';
