#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
rush=$(fresh_sale_id)
replay=$(fresh_sale_id)
"$ROOT/scripts/new-sale.sh" "$rush" 2
"$ROOT/scripts/new-sale.sh" "$replay" 3
python3 "$ROOT/scripts/race_requests.py" "$BASE_URL" "$rush" "$replay"
"$ROOT/scripts/check-stock.sh" "$rush"
"$ROOT/scripts/check-stock.sh" "$replay"
