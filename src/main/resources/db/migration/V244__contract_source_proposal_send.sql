-- 61 설계서 9절(P5) — 계약 「제안서에서 가져오기」의 근거. 수락한 보낸 건(proposal_send) id.
-- 값은 사본에서 온 것이라 FK 는 걸지 않는다(제안서를 지워도 수락 건 · 계약은 남는다 · 2절 FK 약속).
ALTER TABLE contract
    ADD COLUMN source_proposal_send_id BIGINT NULL COMMENT '가져온 제안(수락한 proposal_send.id)';

CREATE INDEX idx_contract_source_proposal_send ON contract (source_proposal_send_id);
