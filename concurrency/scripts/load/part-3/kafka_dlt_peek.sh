#!/usr/bin/env bash
# DLT 토픽에 들어온 메시지 확인. 사용: ./scripts/load/part-3/kafka_dlt_peek.sh
# 처리에 계속 실패한 메시지(poison pill)가 격리됐는지 눈으로 확인할 때 쓴다.

set -euo pipefail
cd "$(dirname "$0")/../../.."

TOPIC="${TOPIC:-issuance.requested.DLT}"
# MSYS_NO_PATHCONV: Git Bash가 컨테이너 안 경로 /opt/... 를 Windows 경로로 바꾸지 않게 막는다.
MSYS_NO_PATHCONV=1 docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic "$TOPIC" \
  --from-beginning --max-messages 20 --timeout-ms 5000 \
  --property print.headers=true --property print.key=true
