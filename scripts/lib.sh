#!/usr/bin/env bash
# 供同目录的脚本加载。DB_MODE=native 使用本机 mysql 客户端；默认通过 Compose 容器直连物理库。
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DB_MODE=${DB_MODE:-compose}
BASE_URL=${BASE_URL:-http://127.0.0.1:${HTTP_PORT:-8088}}
DB_USER=${DB_USER:-coffee}
DB_PASSWORD=${DB_PASSWORD-coffee_local}

compose() {
    docker compose -f "$ROOT/compose.yaml" "$@"
}

physical_mysql() {
    local shard=$1
    shift
    if [[ "$DB_MODE" == compose ]]; then
        compose exec -T -e MYSQL_PWD="$DB_PASSWORD" "ds$shard" mysql --no-defaults \
            --protocol=TCP -h127.0.0.1 -u"$DB_USER" --default-character-set=utf8mb4 "$@"
    elif [[ "$DB_MODE" == native ]]; then
        local host port
        if [[ "$shard" == 0 ]]; then
            host=${DS0_HOST:-127.0.0.1}; port=${DS0_PORT:-33306}
        else
            host=${DS1_HOST:-127.0.0.1}; port=${DS1_PORT:-33307}
        fi
        MYSQL_PWD="$DB_PASSWORD" mysql --no-defaults --protocol=TCP -h"$host" -P"$port" \
            -u"$DB_USER" --default-character-set=utf8mb4 "$@"
    else
        echo "DB_MODE 仅支持 compose 或 native" >&2
        return 2
    fi
}

scalar() {
    physical_mysql "$1" --batch --skip-column-names "coffee_ds$1" -e "$2"
}

check_sale_id() {
    [[ "$1" =~ ^[1-9][0-9]{0,15}$ ]] || { echo "活动号须为 1 到 16 位正整数" >&2; return 2; }
}

fresh_sale_id() {
    python3 -c 'import time; print(int(time.time() * 1000000))'
}
