-- 예약과 좌석 사이의 정합성을 단일 원본으로 검증하기 위해 3종 불변식의 위반 건수를 조회합니다.
-- CLI 스크립트(scripts/check-invariants.sh)와 Java 통합 테스트(ReservationInvariantChecker)가 이 파일을 공유합니다.

-- 1. 동일한 좌석에 활성 예약(PENDING 또는 CONFIRMED)이 2건 이상 연결된 초과 판매를 탐지합니다.
SELECT 'duplicate_active_reservation_seat' AS invariant_name,
       COUNT(*) AS violation_count
FROM (
    SELECT rs.seat_id
    FROM reservation_seats rs
    JOIN reservations r ON r.id = rs.reservation_id
    WHERE r.status IN ('PENDING', 'CONFIRMED')
    GROUP BY rs.seat_id
    HAVING COUNT(*) > 1
) duplicated_seats

UNION ALL

-- 2. 대응하는 활성 예약 없이 HELD 또는 SOLD 상태로만 남아 있는 유령 좌석을 탐지합니다.
SELECT 'orphan_locked_seat' AS invariant_name,
       COUNT(*) AS violation_count
FROM seats s
WHERE s.status IN ('HELD', 'SOLD')
  AND NOT EXISTS (
      SELECT 1
      FROM reservation_seats rs
      JOIN reservations r ON r.id = rs.reservation_id
      WHERE rs.seat_id = s.id
        AND r.status IN ('PENDING', 'CONFIRMED')
  )

UNION ALL

-- 3. 활성 예약(PENDING 또는 CONFIRMED)에 연결된 좌석의 상태가 예약 상태와 어긋난 경우를 탐지합니다.
SELECT 'active_reservation_seat_status_mismatch' AS invariant_name,
       COUNT(*) AS violation_count
FROM reservation_seats rs
JOIN reservations r ON r.id = rs.reservation_id
LEFT JOIN seats s ON s.id = rs.seat_id
WHERE (r.status = 'PENDING' AND (s.id IS NULL OR s.status <> 'HELD'))
   OR (r.status = 'CONFIRMED' AND (s.id IS NULL OR s.status <> 'SOLD'));
