#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

# 실습용 MySQL에서만 실행한다. 매 회차 새 쿠폰을 생성해 Redis 재고를 초기화한다.
docker compose exec -T -e MYSQL_PWD=coupon mysql mysql -ucoupon -t coupon -e "
  TRUNCATE issuance;
  TRUNCATE coupon;
  SELECT (SELECT COUNT(*) FROM coupon) AS coupon_rows,
         (SELECT COUNT(*) FROM issuance) AS issuance_rows;
"
