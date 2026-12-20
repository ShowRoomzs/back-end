-- 사업자 인플루언서 세금계산서 — 승인번호 입력 폐기 · 파일 업로드 확인(쇼룸 스튜디오 개편정리 백엔드용 2026-12-09 2-1).
--
-- 인플루언서는 브랜드 앞으로 발행한 세금계산서 파일 1개(PDF · JPG · PNG · 10MB)를 올리고, 운영팀이 홈택스 「제3자 전자(세금)계산서 조회」로
-- 확인해 승인 / 반려(사유 텍스트)한다. 승인번호는 운영자가 파일에서 읽어 선택 입력한다(approval_number 그대로).
--   · file_content_type — 이미지가 들어오므로 내려줄 때의 타입. 기존 행(PDF 만 받았다)은 NULL = application/pdf.
--   · reject_note       — 반려 사유 텍스트. 기존 3종 사유(reject_reason)는 이전 행 표기에만 남는다.
--   · settlement_tax_document_file — 재제출로 교체된 이전 파일까지 남기는 제출 이력(파일 자체는 S3 에 키가 매번 새로 생겨 지워지지 않는다).
ALTER TABLE `settlement_tax_document`
    ADD COLUMN `file_content_type` VARCHAR(64)  NULL COMMENT 'application/pdf, image/jpeg, image/png — NULL 이면 PDF(V240 이전 행)' AFTER `file_name`,
    ADD COLUMN `reject_note`       VARCHAR(500) NULL COMMENT '반려 사유 텍스트(V240) — 이전 행은 reject_reason' AFTER `reject_reason`;

CREATE TABLE `settlement_tax_document_file` (
    `file_id`      BIGINT       NOT NULL AUTO_INCREMENT,
    `document_id`  BIGINT       NOT NULL,
    `file_key`     VARCHAR(512) NOT NULL COMMENT 'S3 private',
    `file_name`    VARCHAR(255) NOT NULL,
    `content_type` VARCHAR(64)  NOT NULL,
    `file_size`    BIGINT       NOT NULL,
    `uploaded_at`  DATETIME(6)  NOT NULL,
    `uploaded_by`  BIGINT       NOT NULL COMMENT '크리에이터 id',
    PRIMARY KEY (`file_id`),
    KEY `idx_settlement_tax_document_file_document` (`document_id`, `uploaded_at`),
    CONSTRAINT `fk_settlement_tax_document_file_document` FOREIGN KEY (`document_id`)
        REFERENCES `settlement_tax_document` (`document_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
