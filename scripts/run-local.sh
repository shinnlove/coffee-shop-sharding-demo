#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi
if ! java -version 2>&1 | grep -Eq 'version "1\.8\.'; then
    echo "请将 JAVA_HOME 指向 JDK 8 后启动" >&2
    exit 1
fi
./mvnw -B -ntp package
exec java -Xms96m -Xmx512m -jar target/coffee-shop-sharding.jar
