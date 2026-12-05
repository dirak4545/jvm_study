#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."

coupon_id="${COUPON_ID:-1}"
if [[ ! "$coupon_id" =~ ^[1-9][0-9]*$ ]]; then
  printf 'COUPON_ID는 양의 정수여야 합니다.\n' >&2
  exit 1
fi

result="$(docker compose exec -T -e MYSQL_PWD=coupon mysql mysql -ucoupon -BN coupon -e "
  SELECT c.issued_quantity, c.total_quantity, COUNT(i.id) AS issuance_rows,
         IF(COUNT(i.id) > c.total_quantity, 'FAIL', 'OK') AS over_issuance,
         IF(c.issued_quantity = COUNT(i.id), 'OK', 'FAIL') AS count_match
  FROM coupon c
  LEFT JOIN issuance i ON i.coupon_id = c.id
  WHERE c.id = $coupon_id
  GROUP BY c.id, c.issued_quantity, c.total_quantity;
")"

if [[ -z "$result" ]]; then
  printf '쿠폰 %s을 찾을 수 없습니다.\n' "$coupon_id" >&2
  exit 1
fi

read -r issued total rows over_issuance count_match <<< "$result"
printf 'issued_quantity\ttotal_quantity\tissuance_rows\tover_issuance\tcount_match\n'
printf '%s\t%s\t%s\t%s\t%s\n' "$issued" "$total" "$rows" "$over_issuance" "$count_match"

if [[ "$over_issuance" != OK || "$count_match" != OK || "$rows" == 0 ]]; then
  printf 'FAIL: 초과 발급, 카운터 불일치 또는 발급 0건입니다.\n' >&2
  exit 1
fi
printf 'PASS\n'
