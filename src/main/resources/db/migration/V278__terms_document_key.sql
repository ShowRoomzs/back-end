-- 68 수정계획 3-16(개발전달 1229 AJ-41) — 약관 · 정책 문서 8개를 고정하고 없는 문서를 본문 없이 만든다. 문서 등록 API 는 없앤다.

-- 같은 유형 · 대상 문서가 둘 이상이면 어느 것을 이어 쓸지 정할 수 없다. 테이블을 바꾸기 전에 여기서 멈추게 한다
-- (Duplicate entry '유형:대상' for key 'PRIMARY' → 겹친 문서 가운데 쓰지 않는 것을 is_superseded = 1 로 표시하고 다시 배포한다).
CREATE TEMPORARY TABLE `tmp_terms_document_key` (
    `type_target` VARCHAR(80) NOT NULL PRIMARY KEY
);
INSERT INTO `tmp_terms_document_key` (`type_target`)
SELECT CONCAT(`type`, ':', `target`)
  FROM `terms_document`
 WHERE `is_superseded` = b'0'
   AND CONCAT(`type`, ':', `target`) IN ('TERMS_OF_SERVICE:USER', 'MARKETING_CONSENT:USER', 'ADVERTISING_CONSENT:USER',
                                         'TERMS_OF_SERVICE:BRAND', 'TERMS_OF_SERVICE:INFLUENCER', 'MARKETING_CONSENT:INFLUENCER',
                                         'PRIVACY_POLICY:ALL', 'OPERATION_POLICY:ALL');
DROP TEMPORARY TABLE `tmp_terms_document_key`;

ALTER TABLE `terms_document`
    ADD COLUMN `document_key` VARCHAR(40) NULL COMMENT '고정 문서 구분값(TermsDocumentKey) — 8개 밖의 옛 문서는 NULL' AFTER `terms_document_id`;

UPDATE `terms_document`
   SET `document_key` = CASE CONCAT(`type`, ':', `target`)
        WHEN 'TERMS_OF_SERVICE:USER' THEN 'CONSUMER_TERMS'
        WHEN 'MARKETING_CONSENT:USER' THEN 'CONSUMER_MARKETING_CONSENT'
        WHEN 'ADVERTISING_CONSENT:USER' THEN 'CONSUMER_ADVERTISING_CONSENT'
        WHEN 'TERMS_OF_SERVICE:BRAND' THEN 'PARTNER_TERMS'
        WHEN 'TERMS_OF_SERVICE:INFLUENCER' THEN 'STUDIO_TERMS'
        WHEN 'MARKETING_CONSENT:INFLUENCER' THEN 'INFLUENCER_MARKETING_CONSENT'
        WHEN 'PRIVACY_POLICY:ALL' THEN 'PRIVACY_POLICY'
        WHEN 'OPERATION_POLICY:ALL' THEN 'OPERATION_POLICY'
       END
 WHERE `is_superseded` = b'0';

ALTER TABLE `terms_document`
    ADD CONSTRAINT `uk_terms_document_key` UNIQUE (`document_key`);

-- (문서명 · 대상) 유니크는 새로 만드는 이름이 옛 문서와 겹칠 때 이관을 막는다. 이제 구분은 document_key 가 한다.
ALTER TABLE `terms_document`
    DROP INDEX `uk_terms_document_name_target`;

-- 이미 있는 문서는 그대로 이어 쓰고 없는 것만 본문 없이 만든다.
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'CONSUMER_TERMS', '소비자 이용약관', 'TERMS_OF_SERVICE', 'USER', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'CONSUMER_TERMS');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'CONSUMER_MARKETING_CONSENT', '마케팅 목적의 개인정보 수집 및 이용 동의', 'MARKETING_CONSENT', 'USER', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'CONSUMER_MARKETING_CONSENT');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'CONSUMER_ADVERTISING_CONSENT', '광고성 정보 수신 동의', 'ADVERTISING_CONSENT', 'USER', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'CONSUMER_ADVERTISING_CONSENT');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'PARTNER_TERMS', '파트너센터 이용약관', 'TERMS_OF_SERVICE', 'BRAND', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'PARTNER_TERMS');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'STUDIO_TERMS', '쇼룸 스튜디오 이용약관', 'TERMS_OF_SERVICE', 'INFLUENCER', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'STUDIO_TERMS');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'INFLUENCER_MARKETING_CONSENT', '마케팅 목적의 개인정보 수집 및 이용 동의', 'MARKETING_CONSENT', 'INFLUENCER', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'INFLUENCER_MARKETING_CONSENT');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'PRIVACY_POLICY', '개인정보 처리방침', 'PRIVACY_POLICY', 'ALL', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'PRIVACY_POLICY');
INSERT INTO `terms_document` (`document_key`, `name`, `type`, `target`, `is_superseded`, `created_at`, `modified_at`)
SELECT 'OPERATION_POLICY', '서비스 운영정책', 'OPERATION_POLICY', 'ALL', b'0', NOW(6), NOW(6) FROM DUAL
 WHERE NOT EXISTS (SELECT 1 FROM `terms_document` WHERE `document_key` = 'OPERATION_POLICY');
