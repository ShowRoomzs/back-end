-- 사업자 정보 변경 요청의 대표자 생년월일(1220 V-4) — 요청값 암호문. 항목 행에는 마스킹만 싣고, 처리(승인 · 반려 · 취소)가 끝나면 비운다.
ALTER TABLE brand_change_request
    ADD COLUMN representative_birthdate_enc VARCHAR(255) NULL COMMENT '대표자 생년월일 yyyyMMdd 암호문 — 처리 뒤 비움';
