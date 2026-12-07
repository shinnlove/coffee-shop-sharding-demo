#!/usr/bin/env bash
set -euo pipefail
export DB_MODE=native
source "$(dirname "$0")/lib.sh"
# 使用调用者已有的 MySQL 账号建演示库；不创建用户，也不改现有用户口令。
for d in 0 1; do
    version=$(physical_mysql "$d" -BN -e 'SELECT VERSION()')
    case "$version" in 5.6.30|5.6.30-*) ;; *) echo "期望 MySQL 5.6.30，ds$d 实际为 $version" >&2; exit 1 ;; esac
    physical_mysql "$d" -e "CREATE DATABASE IF NOT EXISTS coffee_ds$d CHARACTER SET utf8mb4 COLLATE utf8mb4_bin"
    physical_mysql "$d" "coffee_ds$d" < "$ROOT/db/schema.sql"
done
"$ROOT/scripts/new-sale.sh" 1001 3
