-- 67 수정계획 3-11(개발전달 1226 AF-22 · AF-46)

-- AF-22 — 간이과세자 → 일반과세자 요청은 사업자등록증과 함께 통신판매업 신고증을 받는다. 두 번째 증빙은 없을 수 있다.
ALTER TABLE `brand_change_request`
    ADD COLUMN `extra_evidence_file_url`  VARCHAR(1024) NULL COMMENT '두 번째 증빙(통신판매업 신고증)' AFTER `evidence_file_size`,
    ADD COLUMN `extra_evidence_file_name` VARCHAR(255) NULL AFTER `extra_evidence_file_url`,
    ADD COLUMN `extra_evidence_file_size` BIGINT NULL AFTER `extra_evidence_file_name`;

-- AF-46 — 과세유형 반려를 없앴다. 반려 상태로 남은 인플루언서는 운영팀이 다시 확인한다(반려 사유 컬럼과 값은 남긴다).
UPDATE `creator` SET `tax_type_status` = 'PENDING' WHERE `tax_type_status` = 'REJECTED';
