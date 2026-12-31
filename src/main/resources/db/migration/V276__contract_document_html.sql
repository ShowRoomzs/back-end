-- 68 계획 7단계 AG-25 — 계약서 생성본 PDF와 같은 글의 HTML. 어드민 계약 상세가 계약서를 펼쳐 보인다. 계약 1건에 1행(PDF를 다시 만들면 바꾼다).
CREATE TABLE `contract_document_html` (
    `contract_id`                BIGINT      NOT NULL,
    `html`                       MEDIUMTEXT  NOT NULL COMMENT '치환 값마다 <span data-k="변수 이름">으로 감싼 글',
    `source_review_requested_at` DATETIME(6) NOT NULL COMMENT '어느 제출본의 글인가',
    `template_version`           VARCHAR(16) NOT NULL COMMENT '계약서 양식 버전',
    `created_at`                 DATETIME(6) NOT NULL,
    PRIMARY KEY (`contract_id`),
    CONSTRAINT `fk_contract_document_html_contract` FOREIGN KEY (`contract_id`) REFERENCES `contract` (`contract_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
