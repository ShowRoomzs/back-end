-- 계약 샘플 비용(69 계획 · 요청서 AK-91) — 원, 배송비와 부가가치세 포함. 0 = 무료 · NULL = 샘플을 주지 않거나 유료 금액을 아직 적지 않음.
-- 이미 있는 계약은 모두 무료다.
ALTER TABLE `contract`
    ADD COLUMN `sample_fee` INT NULL COMMENT '샘플 비용(원) — 0 무료 · 샘플 제공 안 함이면 NULL' AFTER `sample_composition`;

UPDATE `contract` SET `sample_fee` = 0 WHERE `sample_provided` = b'1';
