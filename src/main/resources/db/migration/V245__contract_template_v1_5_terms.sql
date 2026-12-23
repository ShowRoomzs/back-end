-- 계약서 양식 v1.5(dev/61_개발전달_1220_수정계획.md 2-1 · 2-3 · 2-5 · 수정요청 AC · K-2).
--
-- ① 계약 새 칸 — 제8조③ 게시 유지 · 제12조 샘플 · 제9조 2차 활용 범위.
--    기존 행은 NULL 로 둔다(D14). 샘플 「제공」을 기본값으로 채우면 브랜드가 고른 적 없는 무상 제공 의무가 계약서에 찍힌다.
--    작성 중 계약은 검토 요청 때 게시 유지 · 샘플 제공 여부가 필수가 되고, 체결된 계약은 NULL 그대로 둔다(PDF 를 다시 만들지 않는다).
-- ② 생성본 양식 버전 — 검토 대기 건의 v0.3 생성본 캐시를 다음 다운로드 때 v1.5 로 다시 만들게 한다(기존 행 NULL = 옛 양식).
-- ③ 공구 종료 시각 HH:59 → HH:59:59(K-2) — 그 분의 마지막 초까지 판다. 아직 끝나지 않은 공구 · 계약만 맞춘다.
--    분(59)은 UTC · KST 가 같아 저장 시각 그대로 본다.

ALTER TABLE contract
    ADD COLUMN secondary_use_scope VARCHAR(200) NULL COMMENT '2차 활용 범위(제9조) — 불허면 NULL · 비면 「따로 정하지 않음」',
    ADD COLUMN post_retention_days INT          NULL COMMENT '게시 유지 기간(일) 30 · 60 · 90(제8조③) — 배포 전 계약 NULL',
    ADD COLUMN sample_provided     BIT(1)       NULL COMMENT '샘플 제공 여부(제12조) — 배포 전 계약 NULL',
    ADD COLUMN sample_composition  VARCHAR(40)  NULL COMMENT '샘플 구성 — 제공 안 함이면 NULL';

ALTER TABLE contract_document
    ADD COLUMN template_version VARCHAR(16) NULL COMMENT '생성본을 만든 계약서 양식 버전(v1.5 …) — 업로드 문서 · 배포 전 생성본 NULL';

UPDATE contract
SET group_buy_end_at = DATE_ADD(group_buy_end_at, INTERVAL 59 SECOND)
WHERE group_buy_end_at IS NOT NULL
  AND group_buy_end_at > UTC_TIMESTAMP()
  AND MINUTE(group_buy_end_at) = 59
  AND SECOND(group_buy_end_at) = 0;

UPDATE group_buy
SET end_at = DATE_ADD(end_at, INTERVAL 59 SECOND)
WHERE end_at > UTC_TIMESTAMP()
  AND MINUTE(end_at) = 59
  AND SECOND(end_at) = 0;
