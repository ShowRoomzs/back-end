-- 응답 대기 중인 공구 연장 요청의 종료 시각 맞춤(dev/61_개발전달_1220_수정계획.md 2-3 · 수정요청 K-2).
--
-- V245 가 끝나지 않은 공구의 종료 시각을 HH:59:00 → HH:59:59 로 옮겼다. 연장 수락은 「공구 종료 시각 = 요청 때 스냅샷(before_end_at)」일 때만
-- 되므로(GroupBuyRepository#extendEndAt), 스냅샷을 같이 옮기지 않으면 배포 전에 보낸 연장 요청을 수락할 수 없다.
-- 공구 종료 시각이 정확히 59초 뒤인 대기 요청만 옮긴다 — 이미 처리된 요청은 당시 기록 그대로 둔다.

UPDATE group_buy_extension_request r
    JOIN group_buy g ON g.group_buy_id = r.group_buy_id
SET r.before_end_at = DATE_ADD(r.before_end_at, INTERVAL 59 SECOND),
    r.after_end_at  = DATE_ADD(r.after_end_at, INTERVAL 59 SECOND)
WHERE r.status = 'PENDING'
  AND MINUTE(r.before_end_at) = 59
  AND SECOND(r.before_end_at) = 0
  AND g.end_at = DATE_ADD(r.before_end_at, INTERVAL 59 SECOND);
