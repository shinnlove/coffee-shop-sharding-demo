#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
compose up --build -d
for ((i=0; i<120; i++)); do
    if curl -fsS --max-time 3 "$BASE_URL/api/v1/flash-sales/1001/summary" >/dev/null 2>&1; then
        echo "Coffee Shop 已就绪 $BASE_URL"
        exit 0
    fi
    sleep 1
done
compose logs --tail 80 app ds0 ds1 >&2
exit 1
