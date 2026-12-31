-- 68 수정계획 8단계
-- AJ-29: 소비자가 1:1 문의 내용을 고친 시각 — 답변 등록 때 운영자가 읽은 판과 견준다. 지금까지의 수정 시각은 남아 있지 않아 비워 둔다.
ALTER TABLE `one_to_one_inquiry`
    ADD COLUMN `content_modified_at` DATETIME(6) NULL COMMENT '소비자가 내용을 고친 시각';

-- AJ-35: 공지 본문 — 약 64KB 에서 끊기지 않게 MEDIUMTEXT, 검색은 태그와 사진 주소를 뺀 글자에서 찾는다.
ALTER TABLE `notice`
    MODIFY COLUMN `content` MEDIUMTEXT NOT NULL,
    ADD COLUMN `content_text` MEDIUMTEXT NULL COMMENT '본문의 글자만 — 검색용' AFTER `content`;

-- 수정일(modified_at)은 그대로 둔다.
UPDATE `notice`
SET `content_text` = REPLACE(REPLACE(REPLACE(REPLACE(REGEXP_REPLACE(`content`, '<[^>]*>', ' '),
        '&nbsp;', ' '), '&lt;', '<'), '&gt;', '>'), '&amp;', '&');
