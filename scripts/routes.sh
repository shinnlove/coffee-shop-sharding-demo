#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/lib.sh"
read_log() {
    if [[ $# -gt 0 ]]; then
        cat "$1"
    else
        compose logs --no-color --no-log-prefix app
    fi
}
# ShardingSphere 会把长 SQL 打成多行。把同一记录拼回一行，保留数据源、物理表名和绑定参数。
# 忽略后台过期扫描，这样可以直接对照顾客的 HTTP 请求。
read_log "$@" | awk '
function flush() { if (message != "") print message; message="" }
/^[0-9][0-9][0-9][0-9]-[0-9][0-9]-/ {
    flush()
    if ($0 ~ /ShardingSphere-SQL/ && $0 !~ /scheduling-/ && match($0, /(Logic|Actual) SQL: /)) {
        message=substr($0,RSTART)
    }
    next
}
message != "" {
    line=$0; sub(/^[[:space:]]+/, "", line)
    if (length(line)) message=message " " line
}
END { flush() }'
