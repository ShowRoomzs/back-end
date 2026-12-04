-- 12-03 수정요청 D-2 — 약관 본문 형식. 본문은 수정할 수 없어(updatable=false) 기존 버전을 HTML 로 옮기지 않고 TEXT 로 표시한다.
-- 이후 어드민 등록은 허용 태그만 남긴 HTML(TermsContentSanitizer)이다.
ALTER TABLE terms_version
    ADD COLUMN content_format VARCHAR(10) NOT NULL DEFAULT 'TEXT' COMMENT '본문 형식 — TEXT(일반 텍스트 · V238 이전) · HTML(허용 태그만)' AFTER CONTENT;
