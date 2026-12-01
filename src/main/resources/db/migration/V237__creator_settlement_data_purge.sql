-- 인플루언서 정산 정보 보존 기간 경과 파기(2026-11-29 수정 요청 4 · 개인정보 처리방침 4장).
--
-- 탈퇴 승인 + 5년이 지나면 주민등록번호 암호문 · 정산 계좌 · 통장 사본을 지운다(CreatorSettlementDataPurgeScheduler · 매일 04:20).
-- 파기 시각을 남겨 배치가 다시 집지 않게 한다.
ALTER TABLE creator
    ADD COLUMN settlement_data_purged_at DATETIME(6) NULL COMMENT '정산 정보 파기 시각 — 탈퇴 + 5년 · 주민번호 · 정산 계좌 · 통장 사본';

CREATE INDEX idx_creator_settlement_data_purge ON creator (status, settlement_data_purged_at, withdrawn_at);
