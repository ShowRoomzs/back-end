-- 쇼룸 스튜디오 로그인에서 이어진 본인 인증(68 계획 3-5 · 요청서 AF-61 · 결정 7-65) — STUDIO 면 완료할 때 만 19세 미만을
-- 만 14세 미만과 같은 방법으로 개인정보 없이 닫는다(fail_reason = UNDER_CREATOR_AGE).
ALTER TABLE `identity_verification`
    ADD COLUMN `origin` VARCHAR(20) NULL COMMENT 'STUDIO = 쇼룸 스튜디오에서 온 가입 · NULL = 소비자 앱' AFTER `expires_at`;
