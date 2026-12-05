#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."

./scripts/load/reset.sh
coupon_id="$(./scripts/load/create_coupon.sh)"
k6 run -e COUPON_ID="$coupon_id" scripts/load/part-2/over_issuance.js
COUPON_ID="$coupon_id" ./scripts/load/part-2/verify.sh
