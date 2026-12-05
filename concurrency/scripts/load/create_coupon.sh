#!/usr/bin/env bash
set -euo pipefail

curl -fsS -X POST http://localhost:8080/api/coupons \
  -H 'Content-Type: application/json' \
  -d '{"name":"load test","totalQuantity":5000,"validityDays":7}' \
  | jq -er '.id | select(type == "number" and . > 0)'
