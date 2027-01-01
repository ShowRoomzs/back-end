-- 연락처를 남긴 브라우저에 남긴 번호를 가려 보여 준다(프론트 요청서 2027-01-01 1-3 ②) — 어느 연락처인지 잇는다.
-- 연락처를 지우면(보관 기한 · 제안서 삭제 · 브랜드 탈퇴) 이음도 사라진다. 이미 남긴 것은 잇지 않는다(번호 없이 결과만 보인다).
ALTER TABLE `proposal_link_visitor`
    ADD COLUMN `contact_id` BIGINT NULL COMMENT '이 브라우저에서 남긴 연락처 — 지워지면 NULL' AFTER `contact_left_at`,
    ADD CONSTRAINT `fk_proposal_link_visitor_contact` FOREIGN KEY (`contact_id`)
        REFERENCES `proposal_contact` (`contact_id`) ON DELETE SET NULL;
