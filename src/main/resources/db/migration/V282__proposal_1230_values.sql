-- 제안서 값 바꾸기(69 계획 3-2 · 요청서 AK-66 · 68 · 70 · 74 · 75 · 79 · 81 · 88 · 91).
--
--   · 희망 공구 기간은 글 하나 · 판매 방식 · 샘플 비용 · 이 제안서만의 브랜드 소개 · 상품 소개가 생긴다.
--   · 진행 일정 · 콘텐츠 가이드 · 특장점은 더 받지 않는다. 열은 지우지 않고 NULL 만 허용한다(엔티티 매핑은 뺐다 — 열 삭제는 다음 배포).
--   · 보낸 때 사본(proposal_snapshot)은 고치지 않는다. 읽을 때 같은 규칙으로 옮긴다(ProposalSnapshotFactory#read).

ALTER TABLE `proposal`
    MODIFY COLUMN `reply_days`       INT         NULL COMMENT '7, 14, 30 · 링크를 닫을 때까지면 NULL',
    MODIFY COLUMN `period_type`      VARCHAR(10) NULL COMMENT '[안 씀] DATES, DAYS — period_text 로 옮김',
    MODIFY COLUMN `post_timing`      VARCHAR(20) NULL COMMENT '[안 씀]',
    MODIFY COLUMN `teaser_story`     VARCHAR(20) NULL COMMENT '[안 씀]',
    MODIFY COLUMN `price_disclosure` VARCHAR(20) NULL COMMENT '[안 씀]',
    ADD COLUMN `reply_until_closed`   BIT(1)        NOT NULL DEFAULT 0 COMMENT '회신 기한 「링크를 닫을 때까지」' AFTER `reply_days`,
    ADD COLUMN `brand_intro`          VARCHAR(1000) NULL COMMENT '이 제안서에만 쓰는 브랜드 소개 — 새로 저장할 때는 300자' AFTER `contact_phone_visible`,
    ADD COLUMN `period_text`          VARCHAR(30)   NULL COMMENT '희망 공구 기간(글)' AFTER `fixed_fee_amount`,
    ADD COLUMN `sale_method`          VARCHAR(20)   NOT NULL DEFAULT 'SHOWROOM' COMMENT 'SHOWROOM, EXTERNAL_LINK' AFTER `period_negotiable`,
    ADD COLUMN `sample_fee`           INT           NULL COMMENT '샘플 비용(원 · 배송비 포함) — 0 무료 · 샘플 없음이면 NULL' AFTER `sample_composition`,
    ADD COLUMN `purged_contact_count` INT           NOT NULL DEFAULT 0 COMMENT '보관 기한이 끝나 지운 연락처 수 — 수락 수에 더한다' AFTER `public_link_closed_at`;

ALTER TABLE `proposal_item`
    ADD COLUMN `introduction` VARCHAR(100) NULL COMMENT '상품 소개(줄바꿈 허용)' AFTER `reward_rate`;

-- 이미 있는 제안서 — 수정한 때(modified_at)는 건드리지 않는다(목록이 최근 고친 순이다).
UPDATE `proposal` p
    LEFT JOIN `market` m ON m.`market_id` = p.`market_id`
SET p.`period_text` = CASE
        WHEN p.`period_type` = 'DATES' AND p.`period_start_date` IS NOT NULL AND p.`period_end_date` IS NOT NULL THEN
            CONCAT(MONTH(p.`period_start_date`), '월 ', DAY(p.`period_start_date`), '일 ~ ',
                   MONTH(p.`period_end_date`), '월 ', DAY(p.`period_end_date`), '일 (',
                   DATEDIFF(p.`period_end_date`, p.`period_start_date`) + 1, '일)')
        WHEN p.`period_days` IS NOT NULL THEN CONCAT(p.`period_days`, '일')
    END,
    p.`brand_intro` = NULLIF(TRIM(m.`market_description`), ''),
    p.`sample_fee`  = CASE WHEN p.`sample_type` = 'NONE' THEN NULL ELSE 0 END;

-- 특장점(30자 × 3) → 상품 소개. 줄바꿈으로 이으면 많아야 92자다.
UPDATE `proposal_item`
SET `introduction` = NULLIF(CONCAT_WS('\n', NULLIF(TRIM(`feature1`), ''), NULLIF(TRIM(`feature2`), ''), NULLIF(TRIM(`feature3`), '')), '');
