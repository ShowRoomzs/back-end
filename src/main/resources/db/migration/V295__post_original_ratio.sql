-- 게시물 사진 비율 「원본」(2027-01-01 프론트 요청 4-2 3번) — 비율 숫자만 저장해 다시 열면 4:5 로 바뀌었다. 기존 글은 알 수 없어 false.
ALTER TABLE `post`
    ADD COLUMN `original_ratio` BIT(1) NOT NULL DEFAULT b'0' COMMENT '사진 비율을 「원본」으로 골라 저장' AFTER `aspect_ratio`;
