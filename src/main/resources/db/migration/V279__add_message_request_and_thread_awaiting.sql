-- 68 수정계획 3-17(개발전달 1229 AJ-50 · AJ-51) — 메시지에 요청 이름 · 대상 · 답한 글을, 운영팀 채널에 「답할 것」과 확인 완료를 둔다.
ALTER TABLE `message`
    ADD COLUMN `request_type`              VARCHAR(40)  NULL COMMENT '요청 이름(MessageRequestType)' AFTER `auto_notice`,
    ADD COLUMN `target_type`               VARCHAR(32)  NULL COMMENT '요청 대상(MessageTargetType)' AFTER `request_type`,
    ADD COLUMN `target_id`                 BIGINT       NULL COMMENT '요청 대상 id' AFTER `target_type`,
    ADD COLUMN `target_name`               VARCHAR(255) NULL COMMENT '요청 때의 대상 이름' AFTER `target_id`,
    ADD COLUMN `target_number`             VARCHAR(64)  NULL COMMENT '요청 때의 대상 번호' AFTER `target_name`,
    ADD COLUMN `reply_to_message_id`       BIGINT       NULL COMMENT '이 글이 답한 요청 · 카드' AFTER `target_number`,
    ADD COLUMN `request_completed_at`      DATETIME(6)  NULL COMMENT '요청이 완료된 시각' AFTER `reply_to_message_id`,
    ADD COLUMN `request_completed_by`      BIGINT       NULL COMMENT '완료한 운영자' AFTER `request_completed_at`,
    ADD COLUMN `request_completion`        VARCHAR(16)  NULL COMMENT 'REPLIED · HANDLED · CONFIRMED' AFTER `request_completed_by`,
    ADD COLUMN `request_result`            VARCHAR(100) NULL COMMENT '처리 결과 문구(「계약을 취소함」)' AFTER `request_completion`,
    ADD COLUMN `request_answer_message_id` BIGINT       NULL COMMENT '답변 메시지' AFTER `request_result`,
    ADD KEY `idx_message_open_request` (`thread_id`, `request_completed_at`, `request_type`),
    ADD KEY `idx_message_request_target` (`target_type`, `target_id`);

ALTER TABLE `message_thread`
    ADD COLUMN `awaiting_since`                DATETIME(6) NULL COMMENT '「답할 것」이 된 시각 — 답할 것이 없으면 NULL(운영팀 채널만)',
    ADD COLUMN `operator_confirmed_at`         DATETIME(6) NULL COMMENT '확인 완료 시각',
    ADD COLUMN `operator_confirmed_by`         BIGINT      NULL COMMENT '확인 완료한 운영자',
    ADD COLUMN `operator_confirmed_message_id` BIGINT      NULL COMMENT '확인 완료가 덮는 마지막 메시지',
    ADD KEY `idx_message_thread_awaiting` (`awaiting_since`);

-- 이미 있는 「서명 안내 다시 받기」 카드도 요청이다.
UPDATE `message` m
  JOIN `contract_resend_request` r ON r.`contract_resend_request_id` = m.`ref_id`
  JOIN `contract` c ON c.`contract_id` = r.`contract_id`
   SET m.`request_type`         = 'SIGN_RESEND',
       m.`target_type`          = 'CONTRACT',
       m.`target_id`            = c.`contract_id`,
       m.`target_name`          = LEFT(c.`title`, 255),
       m.`target_number`        = c.`contract_number`,
       m.`request_completed_at` = CASE WHEN r.`handled_at` IS NOT NULL THEN r.`handled_at`
                                       WHEN c.`status` <> 'SIGNING' THEN r.`requested_at` END,
       m.`request_completed_by` = r.`handled_by`,
       m.`request_completion`   = CASE WHEN r.`handled_at` IS NOT NULL OR c.`status` <> 'SIGNING' THEN 'HANDLED' END,
       m.`request_answer_message_id` = r.`notice_message_id`
 WHERE m.`card_type` = 'CONTRACT_RESEND_REQUEST';

-- 지금 답할 것 — MessageThreadRepository.refreshAwaiting 과 같은 식이다.
UPDATE `message_thread` t
  JOIN `connection` cn ON cn.`connection_id` = t.`connection_id`
   SET t.`awaiting_since` = (
        SELECT MIN(m.`created_at`)
          FROM `message` m
         WHERE m.`thread_id` = t.`thread_id`
           AND m.`sender_type` <> 'ADMIN'
           AND m.`request_completed_at` IS NULL
           AND (m.`request_type` IS NOT NULL
                OR (m.`message_type` = 'TEXT'
                    AND m.`message_id` > COALESCE((SELECT MAX(o.`message_id`)
                                                     FROM `message` o
                                                    WHERE o.`thread_id` = t.`thread_id`
                                                      AND o.`sender_type` = 'ADMIN'
                                                      AND o.`message_type` = 'TEXT'
                                                      AND o.`auto_notice` = FALSE
                                                      AND o.`sender_id` <> 0), 0))))
 WHERE cn.`type` IN ('OPERATOR_MARKET', 'OPERATOR_CREATOR')
   AND t.`thread_kind` = 'CONNECTION';
