-- 1) 인플루언서 입점 「기타」 반려 — 신청자에게 보낼 사유(요청서 AF-24). 내부 기록 reject_reason_detail 과 따로 둔다.
ALTER TABLE `creator_application`
    ADD COLUMN `applicant_notice` VARCHAR(100) NULL COMMENT '신청자에게 보낼 사유 — 「기타」 반려만' AFTER `reject_reason_type`;

-- 2) 브랜드 입점 결과 메일의 발송 성공 · 실패(AF-26 ⑤) — 인플루언서 신청(V220)과 같은 방식.
ALTER TABLE `seller_application`
    ADD COLUMN `notice_mail_sent_at`   DATETIME(6) NULL COMMENT '심사 결과 메일 발송 성공 시각' AFTER `reject_reason_detail`,
    ADD COLUMN `notice_mail_failed_at` DATETIME(6) NULL COMMENT '심사 결과 메일 발송 실패 시각' AFTER `notice_mail_sent_at`;

-- 3) 브랜드 요청 미진열을 한 값(HIDE_REQUEST)으로 모은다(AG-3). 삭제된 상품은 그대로 둔다.
--    HIDDEN 은 이제 「운영자가 내린 상품」이라 브랜드가 다시 진열할 수 없다(AG-1) — 옮기지 않으면 브랜드가 직접 내린 상품이 묶인다.
UPDATE `product`
SET `display_status` = 'HIDE_REQUEST'
WHERE `display_status` = 'HIDDEN' AND `hide_reason_type` = 'BRAND_REQUEST' AND `deleted_at` IS NULL;
