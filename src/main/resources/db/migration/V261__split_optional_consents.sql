-- 67 수정계획 3-12(개발전달 1226 AF-53) — 소비자 선택 동의를 「광고성 정보 수신 동의」와 「마케팅 목적의 개인정보 수집 및 이용 동의」로 나눈다.

ALTER TABLE `users`
    ADD COLUMN `marketing_privacy_agree`            BIT(1)      NOT NULL DEFAULT b'0' COMMENT '[선택] 마케팅 목적의 개인정보 수집 및 이용 동의',
    ADD COLUMN `marketing_privacy_agree_changed_at` DATETIME(6) NULL COMMENT '마지막 동의 · 철회 시각';

-- 지금까지 소비자에게 받은 MARKETING_CONSENT 는 광고성 정보 수신 동의였다(가입 화면 · 앱 설정의 문구). 받은 적 없는 개인정보 동의로 읽히지
-- 않게 소비자 문서와 소비자 동의 기록의 유형을 바꾼다. 인플루언서 문서 · 기록과 전체(ALL) 문서는 그대로 둔다.
UPDATE `terms_document` SET `type` = 'ADVERTISING_CONSENT' WHERE `type` = 'MARKETING_CONSENT' AND `target` = 'USER';
UPDATE `terms_consent` SET `terms_type` = 'ADVERTISING_CONSENT' WHERE `terms_type` = 'MARKETING_CONSENT' AND `target` = 'USER';
