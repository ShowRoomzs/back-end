-- 68 계획 3-16 · AJ-8 — 소비자 이용약관 · 서비스 운영정책의 개정 사유(100자). 나머지 문서 · 첫 버전은 비운다.
ALTER TABLE terms_version
    ADD COLUMN revision_reason VARCHAR(100) NULL COMMENT '개정 사유 — 약관 창 맨 위에 보인다';

-- 68 계획 3-16 · AJ-9 — 시행 예정 버전의 등록 취소(status 'CANCELED'). 사유는 받지 않고 취소한 사람과 시각만 남긴다.
ALTER TABLE terms_version
    ADD COLUMN canceled_by BIGINT NULL COMMENT '등록을 취소한 운영자',
    ADD COLUMN canceled_at DATETIME(6) NULL COMMENT '등록 취소 시각',
    MODIFY COLUMN status VARCHAR(20) NOT NULL COMMENT 'SCHEDULED(시행 예정), EFFECTIVE(시행중), PAST(과거 버전), CANCELED(등록 취소)';
