-- 개발전달 1220 4단계 — 대화방 자동 안내의 「할 일」을 받는 쪽만 세고, 해지 요청을 반려할 수 있게 한다.

-- 자동 안내는 같은 행을 양쪽이 읽는다. 할 일이 한쪽에만 있으면(계약서 도착 = 인플루언서) 그쪽만 안 읽음에 센다. NULL 은 양쪽.
ALTER TABLE `message`
    ADD COLUMN `actionable_for` VARCHAR(20) NULL COMMENT '할 일이 있는 쪽 — SELLER, CREATOR. NULL 이면 양쪽' AFTER `actionable`;

-- 운영팀이 해지 요청을 반려(status = REJECTED)하면서 적은 설명 — 브랜드에게 보인다.
ALTER TABLE `contract_termination_request`
    ADD COLUMN `reject_note` VARCHAR(500) NULL COMMENT '반려 설명 — status REJECTED 만' AFTER `memo`;
